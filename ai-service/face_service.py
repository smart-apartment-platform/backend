"""
Phat hien khuon mat va trich vector dac trung.

Dung InsightFace buffalo_l: SCRFD phat hien mat, ArcFace w600k_r50 tra vector 512
chieu. Goi mot lan tren mot khung hinh se tra ve MOI khuon mat thay duoc — do la
cach "quet mot luc nhieu mat" hoat dong, khong phai ghep them gi.

Dung FaceService() la NAP MODEL: cham va ton khoang 800 MB RSS moi lan.
Vi vay ca tien trinh chi co MOT instance, lay qua face_routes.get_engine() (co khoa
chong nap trung). Instance do duoc nap san luc khoi dong khi FACE_PRELOAD=1
(main.py, lifespan — docker-compose dat san), con khong thi nap o request dau tien.
detect() khong tu khoa: face_routes chay no trong threadpool va tuan tu hoa cac lenh.
"""
import logging
import math
from dataclasses import dataclass

import cv2
import numpy as np
from insightface.app import FaceAnalysis

from anti_spoof import AntiSpoof

logger = logging.getLogger(__name__)

CHIEU_VECTOR = 512


class AnhKhongDocDuoc(ValueError):
    """Bytes khong giai ma duoc thanh anh (file hong, rong, sai dinh dang).

    Tach lop rieng thay vi nem ValueError tran: route bat DUNG loi nay de tra 422,
    con mot ValueError tu ben trong model (loi that cua dich vu) van ra 5xx — ben
    goi dua vao su phan biet do de fail-closed va bao dong."""

# Mat nho hon nguong nay thi anh qua xa hoac qua mo de nhan dang tin cay.
CANH_MAT_TOI_THIEU = 60


@dataclass(frozen=True)
class DetectedFace:
    bbox: tuple[int, int, int, int]      # x, y, rong, cao
    embedding: list[float]               # 512 chieu, DA chuan hoa L2
    quality: float                       # 0..1
    liveness: float                      # 0..1 — xac suat "mat that" (lop 1) cua MiniFASNet


class FaceService:
    def __init__(self) -> None:
        # ctx_id=-1 nghia la CPU. det_size co dinh de ket qua on dinh giua cac lan chay.
        # allowed_modules gioi han chi nap detection + recognition — buffalo_l con co
        # 1k3d68, 2d106det, genderage nhung detect() khong dung ket qua cua chung,
        # nap thua vua ton RAM vua ton thoi gian tren moi khung hinh (kiosk gui 2 khung/giay tren CPU).
        self._app = FaceAnalysis(
            name="buffalo_l",
            providers=["CPUExecutionProvider"],
            allowed_modules=["detection", "recognition"],
        )
        self._app.prepare(ctx_id=-1, det_size=(640, 640))
        logger.info("Da nap model nhan dien khuon mat buffalo_l")
        self._chong_gia = AntiSpoof()

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        try:
            anh = cv2.imdecode(np.frombuffer(image_bytes, np.uint8), cv2.IMREAD_COLOR)
        except cv2.error:
            # bytes rong lam cv2.imdecode nem cv2.error (!buf.empty()) thay vi tra None
            anh = None
        if anh is None:
            raise AnhKhongDocDuoc("Khong doc duoc anh")

        ket_qua: list[DetectedFace] = []
        for mat in self._app.get(anh):
            x1, y1, x2, y2 = (int(v) for v in mat.bbox)
            rong, cao = x2 - x1, y2 - y1
            if min(rong, cao) < CANH_MAT_TOI_THIEU:
                continue

            vector = np.asarray(mat.normed_embedding, dtype=np.float32)
            if vector.shape != (CHIEU_VECTOR,):
                logger.warning(
                    "Bo qua mat: vector sai chieu (%s thay vi %s)",
                    vector.shape, CHIEU_VECTOR,
                )
                continue

            # InsightFace da chuan hoa san, nhung chot lai o day vi CA HE THONG
            # dua vao dieu nay: cosine similarity = tich vo huong.
            do_dai = float(np.linalg.norm(vector))
            if not (math.isfinite(do_dai) and do_dai > 0):
                # do_dai la nan/inf hoac 0 nghia la vector hong — tra ra se lam sai
                # moi ket qua nhan dang ve sau, nen bo qua mat nay thay vi chuan hoa gia.
                logger.warning("Bo qua mat: do dai vector khong hop le (%s)", do_dai)
                continue
            vector = vector / do_dai

            ket_qua.append(DetectedFace(
                bbox=(x1, y1, rong, cao),
                embedding=[float(v) for v in vector],
                quality=self._cham_chat_luong(mat, rong, cao),
                liveness=self._chong_gia.score(anh, (x1, y1, rong, cao)),
            ))
        return ket_qua

    @staticmethod
    def _cham_chat_luong(mat, rong: int, cao: int) -> float:
        """Diem chat luong tho: do tin cay phat hien nhan voi do lon khuon mat.

        Dung de TU CHOI anh dang ky kem (NGUONG_CHAT_LUONG_DANG_KY trong face_routes.py),
        khong dung de quyet dinh ra vao."""
        tin_cay = float(getattr(mat, "det_score", 1.0))
        # 160px canh ngan la moc "mat du lon de tin cay hoan toan" (uoc luong thu cong,
        # cao hon CANH_MAT_TOI_THIEU=60 mot khoang an toan) — tu do tro len khong cong them diem.
        do_lon = min(1.0, min(rong, cao) / 160.0)
        return round(tin_cay * do_lon, 4)
