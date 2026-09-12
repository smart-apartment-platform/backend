import logging
import re
import unicodedata
from typing import Dict, Any, Optional

from paddleocr import PaddleOCR

logger = logging.getLogger(__name__)


def normalize(text: str) -> str:
    """Remove diacritics and uppercase for robust comparison."""
    nfkd = unicodedata.normalize('NFKD', text)
    return ''.join(c for c in nfkd if not unicodedata.combining(c)).upper()


class OcrService:
    def __init__(self):
        logger.info("Initializing PaddleOCR...")
        self.ocr = PaddleOCR(use_angle_cls=True, lang='vi', use_gpu=False, show_log=False)
        logger.info("PaddleOCR initialized successfully.")

    def extract_cccd_info(self, image_bytes: bytes) -> Dict[str, Any]:
        import cv2
        import numpy as np

        nparr = np.frombuffer(image_bytes, np.uint8)
        img = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        if img is None:
            raise ValueError("Invalid image data")

        results = self.ocr.ocr(img, cls=True)

        raw_text = []
        if results and results[0]:
            for line in results[0]:
                text = line[1][0]
                raw_text.append(text)

        # Log raw text (IMPORTANT for debugging - not sensitive since no real key)
        logger.info(f"Raw OCR lines ({len(raw_text)}): {raw_text}")

        return self._parse_text(raw_text)

    def _parse_text(self, lines: list) -> Dict[str, Any]:
        data = {
            "id": None,
            "name": None,
            "dob": None,
            "sex": None,
            "nationality": None,
            "address": None,
            "issue_date": None,
            "doe": None
        }

        # Normalized (no diacritics, uppercase) versions for matching
        norm_lines = [normalize(l) for l in lines]
        full_text = " ".join(lines)
        full_norm = normalize(full_text)

        # ------------------------------------------------------------------
        # 1. ID: 12-digit number, possibly with spaces between groups
        #    e.g. "060204002819" or "060 204 002 819" or "060.204.002.819"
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
        date_pattern = r'(\d{1,2}[/.\-]\d{1,2}[/.\-]\d{4})'
        dates_raw = re.findall(date_pattern, full_text)
        dates = []
        for d in dates_raw:
            # Normalize separators to /
            normalized_date = re.sub(r'[.\-]', '/', d)
            # Ensure dd/MM/yyyy format
            parts = normalized_date.split('/')
            if len(parts) == 3:
                dates.append(f"{parts[0].zfill(2)}/{parts[1].zfill(2)}/{parts[2]}")
        if dates:
            data["dob"] = dates[0]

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

            # Gender
            if data["sex"] is None:
                if "GIOI TINH" in norm or "SEX" in norm or "PHAI" in norm:
                    # Check same line or next
                    for check_line in [line, lines[i + 1] if i + 1 < len(lines) else ""]:
                        norm_check = normalize(check_line)
                        if "NAM" in norm_check and "VIET NAM" not in norm_check:
                            data["sex"] = "NAM"
                            break
                        if "NU" in norm_check or "NU" in norm_check:
                            data["sex"] = "NU"
                            break
                # Standalone line with just "Nam" or "Nữ"
                stripped = line.strip()
                if stripped.upper() in ("NAM", "NU", "NỮ", "NÃO"):
                    data["sex"] = normalize(stripped)

            # Nationality
            if "QUOC TICH" in norm or "NATIONALITY" in norm:
                colon_idx = line.find(':')
                if colon_idx != -1:
                    data["nationality"] = line[colon_idx + 1:].strip() or None
                if data["nationality"] is None and i + 1 < len(lines):
                    data["nationality"] = lines[i + 1].strip() or None

            if data["nationality"] is None and ("VIET NAM" in norm or "VIETNAM" in norm):
                data["nationality"] = "VIỆT NAM"

            # Address
            if ("THUONG TRU" in norm or "NOI THUONG TRU" in norm or "PLACE OF RESIDENCE" in norm):
                addr_parts = []
                colon_idx = line.find(':')
                if colon_idx != -1 and colon_idx < len(line) - 2:
                    addr_parts.append(line[colon_idx + 1:].strip())
                for j in range(1, 4):
                    if i + j < len(lines):
                        nl = lines[i + j]
                        nl_norm = normalize(nl)
                        if any(stop in nl_norm for stop in ["CO GIA TRI", "NGAY THANG", "DATE", "SIGNATURE"]):
                            break
                        addr_parts.append(nl)
                if addr_parts:
                    data["address"] = ", ".join(p for p in addr_parts if p)

            # Date of expiry
            if "GIA TRI DEN" in norm or "CO GIA TRI DEN" in norm or "DATE OF EXPIRY" in norm:
                doe_match = re.search(date_pattern, line)
                if doe_match:
                    raw = re.sub(r'[.\-]', '/', doe_match.group(1))
                    parts = raw.split('/')
                    data["doe"] = f"{parts[0].zfill(2)}/{parts[1].zfill(2)}/{parts[2]}"
                elif i + 1 < len(lines):
                    doe_match = re.search(date_pattern, lines[i + 1])
                    if doe_match:
                        raw = re.sub(r'[.\-]', '/', doe_match.group(1))
                        parts = raw.split('/')
                        data["doe"] = f"{parts[0].zfill(2)}/{parts[1].zfill(2)}/{parts[2]}"

        # ------------------------------------------------------------------
        # 4. Fill remaining dates from ordered list
        # ------------------------------------------------------------------
        if dates:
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
                if (stripped.isupper() or norm == stripped.upper()) and len(stripped) > 5:
                    if not any(sw in norm for sw in skip_words):
                        data["name"] = stripped
                        break

        # Standardize empty strings to None
        for k, v in data.items():
            if v == "":
                data[k] = None

        logger.info(f"Parsed CCCD data: id={data['id']}, name={data['name']}, dob={data['dob']}")
        return data
