import logging
import os
import re
import unicodedata
import threading
from typing import Dict, Any, Optional

# Load NumPy before PaddleOCR's native extensions. This avoids an intermittent
# zlib import error in fresh worker processes on the slim Docker image.
import httpx
import numpy as np
from paddleocr import PaddleOCR
from vietnamese_reader import VietnameseReader

logger = logging.getLogger(__name__)
_local_ocr_lock = threading.Lock()


def normalize(text: str) -> str:
    """Remove diacritics and uppercase for robust comparison."""
    nfkd = unicodedata.normalize('NFKD', text)
    # NFKD does not decompose Vietnamese "đ", so normalize it explicitly.
    # Otherwise "Có giá trị đến" is not matched as an expiry label.
    return ''.join(c for c in nfkd if not unicodedata.combining(c)).replace('đ', 'd').replace('Đ', 'D').upper()


class OcrService:
    def __init__(self):
        logger.info("Initializing PaddleOCR...")
        self.ocr = PaddleOCR(use_angle_cls=True, lang='vi', use_gpu=False, show_log=False)
        self.vietnamese_reader = VietnameseReader()
        # FPT.AI is an optional primary provider. The local PaddleOCR pipeline remains
        # the deterministic fallback so a missing key or a temporary FPT outage does
        # not turn the whole OCR feature into a hard dependency.
        self.fpt_api_key = os.getenv("FPT_AI_API_KEY", "").strip()
        self.fpt_api_url = os.getenv(
            "FPT_AI_URL", "https://api.fpt.ai/vision/idr/vnm/"
        ).strip()
        try:
            self.fpt_timeout_seconds = float(os.getenv("FPT_AI_TIMEOUT_SECONDS", "8"))
        except ValueError:
            self.fpt_timeout_seconds = 8.0
        logger.info("PaddleOCR initialized successfully.")

    def extract_cccd_info(self, image_bytes: bytes, side: str = "front") -> Dict[str, Any]:
        if getattr(self, "fpt_api_key", ""):
            fpt_result = self._extract_fpt(image_bytes)
            if fpt_result is not None:
                if (side or "front").strip().lower() == "front" and not fpt_result.get("sex"):
                    # Provider may return a successful card result with sex
                    # missing. Retry the image locally for this field only.
                    try:
                        with _local_ocr_lock:
                            fpt_result["sex"] = self._extract_local(image_bytes, side=side).get("sex")
                    except Exception:
                        logger.warning("Local gender OCR fallback failed")
                return fpt_result
            logger.warning("FPT.AI OCR failed; falling back to local PaddleOCR")
        # Paddle's shared predictor must not be executed concurrently by worker threads.
        with _local_ocr_lock:
            return self._extract_local(image_bytes, side=side)

    def _extract_fpt(self, image_bytes: bytes) -> Optional[Dict[str, Any]]:
        """Gọi FPT.AI Reader và chuyển response về contract nội bộ.

        FPT trả ``home`` cho quê quán, trong khi contract SmartRes dùng
        ``hometown``. Giá trị ``N/A`` được coi là thiếu dữ liệu để không ghi
        chuỗi giả vào hồ sơ. Mọi lỗi mạng/HTTP/JSON đều trả None để caller
        chuyển sang PaddleOCR local.
        """
        if not image_bytes or not getattr(self, "fpt_api_url", ""):
            return None
        try:
            response = httpx.post(
                self.fpt_api_url,
                headers={"api_key": self.fpt_api_key},
                files={"image": ("cccd.jpg", image_bytes, "image/jpeg")},
                timeout=getattr(self, "fpt_timeout_seconds", 8.0),
            )
            if response.status_code != 200:
                logger.warning("FPT.AI OCR returned HTTP %s", response.status_code)
                return None
            payload = response.json()
        except (httpx.HTTPError, ValueError, TypeError) as exc:
            logger.warning("FPT.AI OCR request failed: %s", type(exc).__name__)
            return None

        if not isinstance(payload, dict):
            logger.warning("FPT.AI OCR returned a non-object JSON payload")
            return None
        if payload.get("errorCode") != 0:
            logger.warning(
                "FPT.AI OCR returned errorCode=%s",
                payload.get("errorCode"),
            )
            return None
        rows = payload.get("data")
        if not isinstance(rows, list) or not rows or not isinstance(rows[0], dict):
            return None
        row = rows[0]

        def value(*keys: str) -> Optional[str]:
            for key in keys:
                raw = row.get(key)
                if raw is None:
                    continue
                text = str(raw).strip()
                if text and text.upper() not in ("N/A", "NULL", "NONE", "-", "—"):
                    return text
            return None

        return {
            "id": value("id"),
            "name": value("name"),
            "dob": value("dob"),
            "sex": value("sex", "gender"),
            "nationality": value("nationality"),
            "hometown": value("home", "hometown"),
            "address": value("address"),
            "issue_date": value("issue_date"),
            "doe": value("doe"),
        }

    def _extract_local(self, image_bytes: bytes, side: str = "front") -> Dict[str, Any]:
        import cv2

        side = (side or "front").strip().lower()

        nparr = np.frombuffer(image_bytes, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        if img is None:
            raise ValueError("Invalid image data")

        results = self.ocr.ocr(img, cls=True)

        raw_text = []
        raw_boxes = []
        if results and results[0]:
            for line in results[0]:
                raw_boxes.append(line[0])
                text = line[1][0]
                raw_text.append(text)

        # Identity document text is personal data, including the addresses.
        logger.info("Detected %d OCR text regions", len(raw_text))

        # PaddleOCR đôi khi nhận đúng chữ cái nhưng bỏ dấu ở họ tên viết hoa.
        # Đọc lại riêng dòng tên bằng bộ tiếng Việt nếu môi trường có Tesseract.
        raw_text = self.vietnamese_reader.refine_name(img, raw_text, raw_boxes)
        # Địa chỉ trên CCCD thường nằm ở nhiều box nhỏ và có chữ in rất sát nhau.
        # VietnameseReader đã có bước đọc lại bằng tesseract-ocr-vie để giữ dấu
        # và khoảng trắng, nhưng trước đây pipeline chỉ gọi refine_name nên kết
        # quả vẫn bị dính chữ như "Dich VongCau Giay".
        raw_text = self.vietnamese_reader.refine_addresses(img, raw_text, raw_boxes)

        parsed = self._parse_text(raw_text, side=side, boxes=raw_boxes)
        if side == "front" and parsed["sex"] is None:
            parsed["sex"] = self._recover_gender(img, raw_text, raw_boxes)
        return parsed

    def _recover_gender(self, image, texts: list[str], boxes: list) -> Optional[str]:
        """Đọc lại riêng hàng giới tính khi OCR toàn ảnh bỏ sót chữ nhỏ."""
        import cv2

        def bounds(box):
            try:
                points = np.asarray(box, dtype=np.float32)
                if points.shape != (4, 2) or not np.isfinite(points).all():
                    return None
                return (float(points[:, 0].min()), float(points[:, 1].min()),
                        float(points[:, 0].max()), float(points[:, 1].max()))
            except (TypeError, ValueError):
                return None

        height, width = image.shape[:2]
        if height < 20 or width < 20:
            return None
        anchors = [(normalize(text), bounds(box)) for text, box in zip(texts, boxes)]
        gender = next((box for text, box in anchors if box and
                       any(label in text for label in ("GIOI TINH", "SEX", "GENDER"))), None)
        nationality = next((box for text, box in anchors if box and
                            any(label in text for label in ("QUOC TICH", "NATIONALITY"))), None)
        dob = next((box for text, box in anchors if box and
                    any(label in text for label in ("NGAY SINH", "DATE OF BIRTH"))), None)
        if gender:
            x1, y1, x2, y2 = gender
            row_height = max(y2 - y1, 8)
            left = max(0, int(x1 - row_height))
            top = max(0, int(y1 - row_height * .5))
            right = min(width, int(max(x2 + row_height * 5, width * .65)))
            bottom = min(height, int(y2 + row_height * .5))
        elif dob and nationality:
            # Trên CCCD, hàng giới tính nằm giữa ngày sinh và quê quán,
            # cùng hàng với quốc tịch. Chỉ dùng các nhãn đã nhận được để
            # xác định vùng; không suy giới tính từ số CCCD hay ảnh chân dung.
            row_height = max(nationality[3] - nationality[1], 8)
            left = max(0, int(dob[0] - row_height))
            top = max(0, int(dob[3] - row_height * .3))
            right = min(width, int(nationality[0]))
            bottom = min(height, int(nationality[3] + row_height * .3))
        else:
            return None
        if right - left < 10 or bottom - top < 5:
            return None
        crop = cv2.resize(image[top:bottom, left:right], None,
                          fx=3, fy=3, interpolation=cv2.INTER_CUBIC)
        try:
            result = self.ocr.ocr(crop, cls=True)
        except Exception:
            logger.warning("Gender crop OCR failed; keeping gender unset")
            return None
        if not result or not result[0]:
            return None
        lines = [entry[1][0] for entry in result[0] if entry[1][1] >= .55]
        recovered = self._parse_text(lines, side="front")["sex"]
        return recovered

    def _parse_text(self, lines: list, side: str = "front", boxes: Optional[list] = None) -> Dict[str, Any]:
        # Giữ invariant ở tầng parser, không chỉ ở extract_cccd_info(): test/consumer
        # nội bộ có thể gọi trực tiếp với "BACK" hoặc có khoảng trắng quanh giá trị.
        side = (side or "front").strip().lower()
        data = {
            "id": None,
            "name": None,
            "dob": None,
            "sex": None,
            "nationality": None,
            "hometown": None,
            "address": None,
            "issue_date": None,
            "doe": None
        }

        # Keep only meaningful OCR lines. Labels and values can be split into
        # separate lines, so labelled fields must take priority over the
        # previous "first date / last date" heuristic.
        clean_lines = []
        clean_boxes = []
        for index, line in enumerate(lines):
            text = str(line).strip()
            if not text:
                continue
            clean_lines.append(text)
            clean_boxes.append(boxes[index] if boxes and index < len(boxes) else None)

        lines = clean_lines
        line_boxes = clean_boxes
        norm_lines = [normalize(line) for line in lines]
        full_text = " ".join(lines)

        date_pattern = r'(\d{1,2}\s*[/\.\-]\s*\d{1,2}\s*[/\.\-]\s*\d{4})'
        dob_labels = ["NGAY SINH", "DATE OF BIRTH", "DOB"]
        issue_labels = ["NGAY CAP", "DATE OF ISSUE", "ISSUE DATE"]
        expiry_labels = [
            "CO GIA TRI DEN", "GIA TRI DEN", "DATE OF EXPIRY", "EXPIRY DATE",
            "VALID UNTIL", "VALID TO", "VALIDITY"
        ]
        address_labels = [
            "NOI THUONG TRU", "THUONG TRU", "NOI THU TRU", "NOI CU TRU",
            "NOI DANG KY THUONG TRU", "NOI DANG KY TT", "NOI DKTT",
            "DIA CHI", "DIA CHI THUONG TRU", "NOI O",
            "PLACE OF RESIDENCE", "CURRENT ADDRESS", "RESIDENTIAL ADDRESS", "RESIDENCE"
        ]
        hometown_labels = [
            "QUE QUAN", "QUEGUAN", "PLACE OF ORIGIN", "HOMETOWN", "BIRTHPLACE"
        ]
        gender_labels = ["GIOI TINH", "GENDER", "SEX", "PHAI"]
        address_prefix_pattern = re.compile(
            r'\s*(?:nơi\s+(?:thường\s+trú|cư\s+trú|đăng\s+ký\s+thường\s+trú|ở)|'
            r'nơi\s+(?:đktt|dang\s+ky\s+thuong\s+tru|thuong\s+tru|cu\s+tru)|'
            r'noi\s+(?:thuong\s+tru|thu\s+tru|cu\s+tru|dktt)|'
            r'địa\s+chỉ(?:\s+thường\s+trú)?|dia\s+chi(?:\s+thuong\s+tru)?|'
            r'place\s+of\s+residence|current\s+address|residential\s+address)'
            r'\s*[:\-]?\s*',
            re.IGNORECASE,
        )
        hometown_prefix_pattern = re.compile(
            r'\s*(?:quê\s+quán|que\s+quan|que\s*guan|place\s+of\s+origin|hometown|birthplace)'
            r'\s*[:\-]?\s*',
            re.IGNORECASE,
        )
        metadata_labels = (
            dob_labels + issue_labels + expiry_labels + address_labels
            + ["HO VA TEN", "FULL NAME", "HO TEN", *gender_labels,
               "QUOC TICH", "NATIONALITY", *hometown_labels]
        )

        def has_any(norm: str, keywords: list[str]) -> bool:
            return any(keyword in norm for keyword in keywords)

        def compact(norm: str) -> str:
            """Collapse spaces/punctuation for OCR labels with merged words."""
            return re.sub(r'[^A-Z0-9]', '', normalize(norm))

        def box_bounds(box):
            if not box:
                return None
            try:
                xs = [float(point[0]) for point in box]
                ys = [float(point[1]) for point in box]
                return min(xs), min(ys), max(xs), max(ys)
            except (TypeError, ValueError, IndexError):
                return None

        def is_left_column_line(index: int, anchor_index: int) -> bool:
            """Ignore the expiry block on the left when reading wrapped address lines."""
            anchor = box_bounds(line_boxes[anchor_index])
            candidate = box_bounds(line_boxes[index])
            if not anchor or not candidate:
                return False
            candidate_left, candidate_top, candidate_right, _ = candidate
            anchor_left, anchor_top, _, _ = anchor
            return (
                candidate_right <= anchor_left + 12
                and candidate_top >= anchor_top - 12
            )

        def strip_secondary_label(value: str, labels: list[str]) -> str:
            """Remove the English label left by OCR after the Vietnamese label."""
            if not value:
                return ''
            label_pattern = '|'.join(
                label.replace(' ', r'\s+') for label in labels
            )
            return re.sub(
                rf'^\s*/?\s*(?:{label_pattern})\s*[:\-]?\s*',
                '',
                value,
                flags=re.IGNORECASE,
            ).strip()

        # PaddleOCR can return a printed label in multiple boxes/lines, for
        # example ["Nơi", "thường trú", "12 Đường..."] or ["Quê", "quán", ...].
        # Detect the complete label before parsing the value so one field does
        # not accidentally consume the next field.
        def find_label(index: int, labels: list[str], max_span: int = 3):
            ordered_labels = sorted(set(labels), key=len, reverse=True)
            # A label may share a line with a small OCR prefix, so inspect
            # that line independently.  Do not search ahead in this case.
            current_line = normalize(lines[index])
            for label in ordered_labels:
                if label in current_line:
                    return 1, label

            # PaddleOCR often merges words ("Quéguan", "Date of.expiry")
            # or drops spaces, so retry with a compact comparison.
            current_compact = compact(current_line)
            for label in ordered_labels:
                if compact(label) and compact(label) in current_compact:
                    return 1, label

            # For a label split across OCR boxes, require the joined boxes to
            # start with that label.  This prevents a value line from seeing a
            # metadata label that happens to be on a later line.
            for span in range(2, min(max_span, len(lines) - index) + 1):
                candidate = normalize(" ".join(lines[index:index + span]))
                for label in ordered_labels:
                    if candidate.startswith(label):
                        return span, label
                candidate_compact = compact(candidate)
                for label in ordered_labels:
                    if candidate_compact.startswith(compact(label)):
                        return span, label
            return None

        def parse_gender_value(text: str) -> Optional[str]:
            """Đọc Nam/Nữ ở vùng có nhãn giới tính, kể cả OCR tách chữ.

            Không tìm ``NAM`` trên toàn bộ mặt trước vì cụm ``Việt Nam`` là
            quốc tịch và không được phép bị hiểu nhầm thành giới tính.
            """
            if not text:
                return None
            value_norm = normalize(text)
            for label in gender_labels:
                value_norm = value_norm.replace(label, ' ')
            # Xóa quốc tịch trước khi nhận dạng để tránh bắt nhầm "Nam".
            value_norm = re.sub(r'\bVIET\s*N\s*AM\b', ' ', value_norm)
            # PaddleOCR đôi khi tách một từ thành nhiều token: "N am", "N ữ".
            value_norm = re.sub(r'\bN\s*A\s*M\b', ' NAM ', value_norm)
            value_norm = re.sub(r'\bN\s*U\b', ' NU ', value_norm)
            value_norm = re.sub(r'\s+', ' ', value_norm).strip()
            if re.search(r'(?<![A-Z])(?:NU|FEMALE)(?![A-Z])', value_norm):
                return "NU"
            if re.search(r'(?<![A-Z])(?:NAM|MALE)(?![A-Z])', value_norm):
                return "NAM"
            # M/F chỉ được chấp nhận khi giá trị còn lại là đúng một token;
            # tránh bắt chữ cái rời trong các nhãn OCR lỗi.
            if value_norm in ("F", "FEMALE"):
                return "NU"
            if value_norm in ("M", "MALE"):
                return "NAM"
            return None

        def is_metadata_at(index: int) -> bool:
            return find_label(index, metadata_labels) is not None

        def dates_in(text: str) -> list[str]:
            values = []
            for raw in re.findall(date_pattern, text):
                parts = [part.strip() for part in re.split(r'[/\.\-]', raw)]
                values.append(f"{parts[0].zfill(2)}/{parts[1].zfill(2)}/{parts[2]}")
            return values

        def is_date_only(text: str) -> bool:
            match = re.search(date_pattern, text)
            if not match:
                return False
            remainder = re.sub(date_pattern, '', text)
            return not re.sub(r'[\s:,.\-/]', '', remainder)

        def labelled_date(labels: list[str]) -> Optional[str]:
            """Read a date next to its label, including a value on the next line."""
            for i in range(len(lines)):
                label_match = find_label(i, labels)
                if label_match is None:
                    continue
                label_span = label_match[0]
                for candidate in lines[i:min(i + label_span + 2, len(lines))]:
                    found = dates_in(candidate)
                    if found:
                        return found[0]
            return None

        # ------------------------------------------------------------------
        # 1. ID: 12-digit number, possibly with spaces between groups
        #    Supports a continuous number or groups separated by spaces/dots.
        # ------------------------------------------------------------------
        # First try: clean 12-digit run
        id_match = re.search(r'\b(\d{12})\b', full_text)
        if id_match:
            data["id"] = id_match.group(1)
        else:
            # Try: digits possibly separated by spaces/dots, totalling 12 digits
            segmented = re.search(r'\b(\d{3}[\s.\-]?\d{3}[\s.\-]?\d{3}[\s.\-]?\d{3})\b', full_text)
            if segmented:
                data["id"] = re.sub(r'[\s.\-]', '', segmented.group(1))

        # Also try looking for a line that contains "So" or "No" followed by digits
        if data["id"] is None:
            for line in lines:
                norm = normalize(line)
                if "SO" in norm or "NO" in norm or ":" in norm:
                    candidate = re.search(r'(\d[\d\s.\-]{10,14}\d)', line)
                    if candidate:
                        digits = re.sub(r'\D', '', candidate.group(1))
                        if len(digits) == 12:
                            data["id"] = digits
                            break

        # ------------------------------------------------------------------
        # 2. Dates (dd/MM/yyyy or dd-MM-yyyy or dd.MM.yyyy)
        # ------------------------------------------------------------------
        dates = [date for line in lines for date in dates_in(line)]

        # Explicit labels are more reliable than OCR line order.
        data["dob"] = labelled_date(dob_labels)
        data["issue_date"] = labelled_date(issue_labels)
        data["doe"] = labelled_date(expiry_labels)

        # ------------------------------------------------------------------
        # 3. Parse line by line for named fields
        # ------------------------------------------------------------------
        for i, (line, norm) in enumerate(zip(lines, norm_lines)):

            # Name: line after "Ho va ten" / "Full name"
            if any(kw in norm for kw in ["HO VA TEN", "FULL NAME", "HO TEN"]):
                # Name may be on same line (after colon) or next line
                colon_idx = line.find(':')
                if colon_idx != -1 and colon_idx < len(line) - 2:
                    candidate = line[colon_idx + 1:].strip()
                    if candidate:
                        data["name"] = candidate
                elif i + 1 < len(lines):
                    data["name"] = lines[i + 1].strip()

            # Gender. Read the value after the gender label instead of
            # searching the whole neighboring line; otherwise \"Việt Nam\"
            # can be mistaken for the value \"Nam\".
            if data["sex"] is None:
                gender_label = find_label(i, gender_labels)
                if gender_label:
                    label_span = gender_label[0]
                    label_line = " ".join(lines[i:i + label_span])
                    check_lines = [label_line, *lines[i + label_span:min(i + label_span + 2, len(lines))]]
                    for check_line in check_lines:
                        if ':' in check_line:
                            value = check_line.split(':', 1)[1]
                        else:
                            value = check_line
                        gender = parse_gender_value(value)
                        if gender:
                            data["sex"] = gender
                            break

                # Also support a standalone OCR line containing only Nam/Nữ/M/F.
                standalone_gender = parse_gender_value(line.strip())
                if standalone_gender and normalize(line.strip()) in ("NAM", "NU", "MALE", "FEMALE", "M", "F"):
                    data["sex"] = standalone_gender

            # Nationality
            if "QUOC TICH" in norm or "NATIONALITY" in norm:
                colon_idx = line.find(':')
                if colon_idx != -1:
                    data["nationality"] = line[colon_idx + 1:].strip() or None
                if data["nationality"] is None and i + 1 < len(lines):
                    data["nationality"] = lines[i + 1].strip() or None

            if data["nationality"] is None and ("VIET NAM" in norm or "VIETNAM" in norm):
                data["nationality"] = "VIỆT NAM"

            # Hometown/origin is a separate CCCD field from permanent address.
            # Keep collecting wrapped lines until the next known CCCD label.
            hometown_label = find_label(i, hometown_labels)
            if data["hometown"] is None and hometown_label:
                origin_parts = []
                label_span = hometown_label[0]
                label_line = " ".join(lines[i:i + label_span])
                prefix_match = hometown_prefix_pattern.search(label_line)
                if prefix_match:
                    same_line = label_line[prefix_match.end():].strip()
                else:
                    same_line = ''
                same_line = strip_secondary_label(
                    same_line,
                    [
                        "place of origin", "place of ongin", "place of orign",
                        "hometown", "birthplace",
                    ],
                )
                if same_line and not is_date_only(same_line):
                    origin_parts.append(same_line)

                for j in range(i + label_span, min(i + label_span + 5, len(lines))):
                    nl = lines[j]
                    nl_norm = norm_lines[j]
                    if is_left_column_line(j, i):
                        continue
                    if is_metadata_at(j) or is_date_only(nl) or re.search(date_pattern, nl):
                        break
                    origin_parts.append(nl)

                if origin_parts:
                    data["hometown"] = ", ".join(p for p in origin_parts if p)

            # Address. Stop before any metadata label or date so that
            # "Có giá trị đến" can never be returned as the current address.
            address_label = find_label(i, address_labels)
            if address_label:
                addr_parts = []
                label_span = address_label[0]
                label_line = " ".join(lines[i:i + label_span])
                prefix_match = address_prefix_pattern.search(label_line)
                if prefix_match:
                    same_line = label_line[prefix_match.end():].strip()
                    same_line = strip_secondary_label(
                        same_line,
                        [
                            "place of residence", "current address",
                            "residential address", "residence",
                        ],
                    )
                    if same_line and not is_date_only(same_line) and not any(label in normalize(same_line) for label in expiry_labels):
                        addr_parts.append(same_line)
                else:
                    same_line = ''

                for j in range(i + label_span, min(i + label_span + 5, len(lines))):
                    nl = lines[j]
                    nl_norm = norm_lines[j]
                    if is_left_column_line(j, i):
                        continue
                    if is_metadata_at(j) or is_date_only(nl) or re.search(date_pattern, nl):
                        break
                    addr_parts.append(nl)

                if addr_parts:
                    data["address"] = ", ".join(p for p in addr_parts if p)

            # Date of expiry. Keep this as a labelled fallback and normalize
            # separators/spaces through dates_in().
            if has_any(norm, expiry_labels):
                nearby_dates = dates_in(line)
                if not nearby_dates and i + 1 < len(lines):
                    nearby_dates = dates_in(lines[i + 1])
                if nearby_dates:
                    data["doe"] = nearby_dates[0]

        # ------------------------------------------------------------------
        # 4. Fill remaining dates from ordered list
        # ------------------------------------------------------------------
        if dates:
            if side == "back":
                # Mặt sau thường chỉ có ngày cấp và ngày hết hạn, không được
                # gán ngày đầu tiên vào ngày sinh như luồng mặt trước.
                if data["issue_date"] is None:
                    data["issue_date"] = dates[0]
                if len(dates) >= 2 and data["doe"] is None:
                    data["doe"] = dates[-1]
            else:
                if data["dob"] is None:
                    data["dob"] = dates[0]
                if len(dates) >= 2 and data["doe"] is None:
                    data["doe"] = dates[-1]

        # ------------------------------------------------------------------
        # 5. Fallback: find name as UPPERCASE line
        # ------------------------------------------------------------------
        if data["name"] is None:
            for line in lines:
                stripped = line.strip()
                norm = normalize(stripped)
                skip_words = ["CONG HOA", "DOC LAP", "CAN CUOC", "CCCD", "VIET NAM", "NATIONALITY", "SEX"]
                if is_date_only(stripped) or re.search(date_pattern, stripped):
                    continue
                if (stripped.isupper() or norm == stripped.upper()) and len(stripped) > 5:
                    if not any(sw in norm for sw in skip_words):
                        data["name"] = stripped
                        break

        # Standardize empty strings to None
        for k, v in data.items():
            if v == "":
                data[k] = None

        logger.info("Parsed CCCD fields: %s", [key for key, value in data.items() if value])
        return data
