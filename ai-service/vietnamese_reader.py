"""Read Vietnamese address text from detected image regions, without spelling guesses."""

from difflib import SequenceMatcher
from pathlib import Path
import re
import unicodedata

import numpy as np


def comparison_text(value: str) -> str:
    value = unicodedata.normalize('NFKD', value).replace('đ', 'd').replace('Đ', 'D')
    return ''.join(char for char in value.upper() if char.isascii() and char.isalnum())


def choose_reading(original: str, candidate: str, probability: float) -> str:
    """Reject empty/uncertain/unrelated readings and changes to house numbers."""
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
    def __init__(self):
        import torch
        from vietocr.tool.config import Cfg
        from vietocr.tool.predictor import Predictor

        torch.set_num_threads(2)
        config_path = Path(__file__).with_name('vietocr.yml')
        config = Cfg.load_config_from_file(str(config_path))
        config['weights'] = str(Path(__file__).with_name('models') / 'vgg_seq2seq.pth')
        config['device'] = 'cpu'
        config['cnn']['pretrained'] = False
        config['predictor']['beamsearch'] = False
        self.predictor = Predictor(config)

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

    def refine_addresses(self, image, texts: list[str], boxes: list) -> list[str]:
        import cv2
        from PIL import Image

        labels = ('QUEQUAN', 'QUEGUAN', 'PLACEOFORIGIN', 'NOITHUONGTRU', 'PLACEOFRESIDENCE', 'NOICUTRU')
        anchors = [index for index, text in enumerate(texts)
                   if any(label in comparison_text(text) for label in labels)]
        if not anchors:
            return texts

        first = min(anchors)
        anchor_left = min(point[0] for index in anchors for point in boxes[index])
        anchor_top = min(point[1] for index in anchors for point in boxes[index])
        refined = list(texts)
        # A CCCD address section contains only a handful of lines. Bound CPU work
        # even if the uploaded image contains a dense page of unrelated text.
        for index in range(first, min(first + 12, len(texts))):
            box = boxes[index]
            if max(point[0] for point in box) <= anchor_left + 12:
                continue  # Expiry text in the left column is a different field.
            if min(point[1] for point in box) < anchor_top - 12:
                continue
            if len(re.findall(r'[^\W\d_]', texts[index], re.UNICODE)) < 3:
                continue
            crop = self.crop_line(image, box)
            if crop is None:
                continue
            candidate, probability = self.predictor.predict(
                Image.fromarray(cv2.cvtColor(crop, cv2.COLOR_BGR2RGB)), return_prob=True,
            )
            refined[index] = choose_reading(texts[index], candidate, float(probability))
        return refined
