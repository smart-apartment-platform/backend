"""
Phat hien khuon mat va trich vector dac trung.

Dung InsightFace buffalo_l: SCRFD phat hien mat, ArcFace w600k_r50 tra vector 512
chieu. Goi mot lan tren mot khung hinh se tra ve MOI khuon mat thay duoc — do la
cach "quet mot luc nhieu mat" hoat dong, khong phai ghep them gi.

Nap model mot lan vao bien toan cuc luc khoi dong, cung khuon voi OcrService.
"""
import logging
from dataclasses import dataclass

import cv2
import numpy as np
from insightface.app import FaceAnalysis

logger = logging.getLogger(__name__)

CHIEU_VECTOR = 512

# Mat nho hon nguong nay thi anh qua xa hoac qua mo de nhan dang tin cay.
CANH_MAT_TOI_THIEU = 60


@dataclass(frozen=True)
class DetectedFace:
    bbox: tuple[int, int, int, int]      # x, y, rong, cao
    embedding: list[float]               # 512 chieu, DA chuan hoa L2
    quality: float                       # 0..1
    liveness: float                      # 0..1 — Task 3 dien that, truoc do luon 1.0


class FaceService:
    def __init__(self) -> None:
        # ctx_id=-1 nghia la CPU. det_size co dinh de ket qua on dinh giua cac lan chay.
        self._app = FaceAnalysis(name="buffalo_l", providers=["CPUExecutionProvider"])
        self._app.prepare(ctx_id=-1, det_size=(640, 640))
        logger.info("Da nap model nhan dien khuon mat buffalo_l")

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        anh = cv2.imdecode(np.frombuffer(image_bytes, np.uint8), cv2.IMREAD_COLOR)
        if anh is None:
            raise ValueError("Khong doc duoc anh")

        ket_qua: list[DetectedFace] = []
        for mat in self._app.get(anh):
            x1, y1, x2, y2 = (int(v) for v in mat.bbox)
            rong, cao = x2 - x1, y2 - y1
            if min(rong, cao) < CANH_MAT_TOI_THIEU:
                continue

            vector = np.asarray(mat.normed_embedding, dtype=np.float32)
            # InsightFace da chuan hoa san, nhung chot lai o day vi CA HE THONG
            # dua vao dieu nay: cosine similarity = tich vo huong.
            do_dai = float(np.linalg.norm(vector))
            if do_dai > 0:
                vector = vector / do_dai

            ket_qua.append(DetectedFace(
                bbox=(x1, y1, rong, cao),
                embedding=[float(v) for v in vector],
                quality=self._cham_chat_luong(mat, rong, cao),
                liveness=1.0,
            ))
        return ket_qua

    @staticmethod
    def _cham_chat_luong(mat, rong: int, cao: int) -> float:
        """Diem chat luong tho: do tin cay phat hien nhan voi do lon khuon mat.

        Dung de TU CHOI anh dang ky kem, khong dung de quyet dinh ra vao."""
        tin_cay = float(getattr(mat, "det_score", 1.0))
        do_lon = min(1.0, min(rong, cao) / 160.0)
        return round(tin_cay * do_lon, 4)
