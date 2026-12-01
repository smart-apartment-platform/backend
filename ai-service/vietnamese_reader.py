"""Read Vietnamese text from selected CCCD lines without guessing spelling."""

from difflib import SequenceMatcher
import re
import shutil
import subprocess
import unicodedata

import numpy as np


def comparison_text(value: str) -> str:
    value = unicodedata.normalize('NFKD', value).replace('đ', 'd').replace('Đ', 'D')
    return ''.join(char for char in value.upper() if char.isascii() and char.isalnum())


def choose_reading(original: str, candidate: str, probability: float = 1.0) -> str:
    """Reject empty/uncertain/unrelated readings and changes to source digits."""
    candidate = unicodedata.normalize('NFC', candidate).strip()
    if not candidate or not np.isfinite(probability) or probability < .80:
        return original
    if re.findall(r'\d+', candidate) != re.findall(r'\d+', original):
        return original
    old_text, new_text = comparison_text(original), comparison_text(candidate)
    if not old_text or not new_text:
        return original
    if not .65 <= len(new_text) / len(old_text) <= 1.5:
        return original
    if SequenceMatcher(None, old_text, new_text).ratio() < .65:
        return original
    return candidate


class VietnameseReader:
    """Optional Tesseract pass using the installed Vietnamese trained data.

    PaddleOCR remains the detector and parser. Tesseract is only used on the
    already detected name line because the Paddle model can recognize the
    letters but omit Vietnamese tone marks in uppercase names.
    """

    def __init__(self):
        self.available = shutil.which('tesseract') is not None

    @staticmethod
    def crop_line(image, box):
        import cv2

        points = np.asarray(box, dtype=np.float32)
        if points.shape != (4, 2) or not np.isfinite(points).all():
            return None
        width = int(max(np.linalg.norm(points[1]-points[0]), np.linalg.norm(points[2]-points[3])))
        height = int(max(np.linalg.norm(points[3]-points[0]), np.linalg.norm(points[2]-points[1])))
        if width < 2 or height < 2:
            return None
        target = np.array([[0, 0], [width-1, 0], [width-1, height-1], [0, height-1]], dtype=np.float32)
        transform = cv2.getPerspectiveTransform(points, target)
        return cv2.warpPerspective(image, transform, (width, height), borderMode=cv2.BORDER_REPLICATE)

    @staticmethod
    def _clean_output(value: str) -> str:
        return re.sub(r'\s+', ' ', value.replace('\f', ' ')).strip()

    def _read_crop(self, crop) -> str | None:
        if not self.available or crop is None:
            return None

        import cv2

        gray = cv2.cvtColor(crop, cv2.COLOR_BGR2GRAY)
        enlarged = cv2.resize(gray, None, fx=3, fy=3, interpolation=cv2.INTER_CUBIC)
        variants = [enlarged]
        _, threshold = cv2.threshold(enlarged, 0, 255, cv2.THRESH_BINARY + cv2.THRESH_OTSU)
        variants.append(threshold)

        readings = []
        for variant in variants:
            ok, encoded = cv2.imencode('.png', variant)
            if not ok:
                continue
            try:
                result = subprocess.run(
                    [
                        'tesseract', 'stdin', 'stdout', '-l', 'vie',
                        '--oem', '1', '--psm', '7',
                        '-c', 'preserve_interword_spaces=1',
                    ],
                    input=encoded.tobytes(),
                    stdout=subprocess.PIPE,
                    stderr=subprocess.DEVNULL,
                    timeout=8,
                    check=False,
                )
            except (FileNotFoundError, subprocess.TimeoutExpired, OSError):
                return None
            text = self._clean_output(result.stdout.decode('utf-8', errors='replace'))
            if text:
                readings.append(text)
        return readings[0] if readings else None

    def refine_name(self, image, texts: list[str], boxes: list) -> list[str]:
        """Re-read the value immediately after the ``Họ và tên`` label."""
        if not self.available:
            return texts

        refined = list(texts)
        labels = ('HOVATEN', 'HOTEN', 'FULLNAME')
        for index, text in enumerate(texts):
            if not any(label in comparison_text(text) for label in labels):
                continue
            value_index = index + 1
            if value_index >= len(texts) or value_index >= len(boxes):
                continue
            crop = self.crop_line(image, boxes[value_index])
            candidate = self._read_crop(crop)
            if candidate:
                refined[value_index] = choose_reading(texts[value_index], candidate)
            break
        return refined

    def refine_addresses(self, image, texts: list[str], boxes: list) -> list[str]:
        """Re-read address lines when this optional reader is enabled."""
        labels = (
            'QUEQUAN', 'QUEGUAN', 'PLACEOFORIGIN', 'PLACEOFONGIN',
            'PLACEOFORIGN', 'NOITHUONGTRU', 'PLACEOFRESIDENCE', 'NOICUTRU',
        )
        anchors = [index for index, text in enumerate(texts)
                   if any(label in comparison_text(text) for label in labels)]
        if not self.available or not anchors:
            return texts

        first = min(anchors)
        anchor_left = min(point[0] for index in anchors for point in boxes[index])
        anchor_top = min(point[1] for index in anchors for point in boxes[index])
        refined = list(texts)
        for index in range(first, min(first + 12, len(texts))):
            box = boxes[index]
            if max(point[0] for point in box) <= anchor_left + 12:
                continue
            if min(point[1] for point in box) < anchor_top - 12:
                continue
            if len(re.findall(r'[^\W\d_]', texts[index], re.UNICODE)) < 3:
                continue
            candidate = self._read_crop(self.crop_line(image, box))
            if candidate:
                refined[index] = choose_reading(texts[index], candidate)
        return refined
