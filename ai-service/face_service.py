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
    # Hai truong duoi co GIA TRI MAC DINH co chu y: chung them sau cho endpoint
    # /face/check (huong dan nguoi dung luc dang ky), con identify/enroll khong doc
    # toi — de mac dinh thi cac cho dang dung DetectedFace khong phai sua.
    # 5 landmark cua InsightFace theo TOA DO ANH, thu tu
    # [mat_trai_anh, mat_phai_anh, mui, mep_trai, mep_phai]. None khi model khong tra
    # landmark hoac tra sai hinh dang.
    kps: tuple[tuple[float, float], ...] | None = None
    brightness: float = 0.0              # do sang trung binh vung mat (crop theo bbox), 0..1


class FaceService:
    def __init__(self, model_name: str = "buffalo_l") -> None:
        # model_name chi doi o bo danh gia (eval/danh_gia_nguong.py --so-sanh); production
        # luon dung mac dinh buffalo_l. Vector cua model khac KHONG so duoc voi vector da
        # luu trong face_embedding, nen doi model o production = phai dang ky lai tat ca.
        # ctx_id=-1 nghia la CPU. det_size co dinh de ket qua on dinh giua cac lan chay.
        # allowed_modules gioi han chi nap detection + recognition — buffalo_l con co
        # 1k3d68, 2d106det, genderage nhung detect() khong dung ket qua cua chung,
        # nap thua vua ton RAM vua ton thoi gian tren moi khung hinh (kiosk gui 2 khung/giay tren CPU).
        self._app = FaceAnalysis(
            name=model_name,
            providers=["CPUExecutionProvider"],
            allowed_modules=["detection", "recognition"],
        )
        self._app.prepare(ctx_id=-1, det_size=(640, 640))
        logger.info("Da nap model nhan dien khuon mat %s", model_name)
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
                kps=self._doc_kps(mat),
                brightness=self._do_sang_vung_mat(anh, (x1, y1, rong, cao)),
            ))
        return ket_qua

    @staticmethod
    def _doc_kps(mat) -> tuple[tuple[float, float], ...] | None:
        """Lay 5 landmark cua InsightFace ra dang tuple thuan Python.

        Tra None khi model khong co landmark (hoac tra sai hinh dang) thay vi nem loi:
        landmark chi phuc vu uoc luong goc quay dau o /face/check, khong duoc keo do
        nhan dang xuong."""
        kps = getattr(mat, "kps", None)
        if kps is None:
            return None
        diem = np.asarray(kps, dtype=np.float32)
        if diem.shape != (5, 2):
            logger.warning("Bo qua landmark: sai hinh dang (%s thay vi (5, 2))", diem.shape)
            return None
        return tuple((float(x), float(y)) for x, y in diem)

    @staticmethod
    def _do_sang_vung_mat(anh: np.ndarray, bbox: tuple[int, int, int, int]) -> float:
        """Do sang trung binh cua RIENG vung mat, thang 0..1 (xam trung binh / 255).

        Do tren vung mat chu khong tren ca khung hinh: nguoi dung dung nguoc sang thi
        nen anh rat sang nhung mat van toi den muc khong dung duoc.

        bbox cua SCRFD co the vuot mep anh, nen phai kep vao bien truoc khi cat —
        cat bang chi so am trong numpy la lay nguoc tu cuoi mang, se do nham mot vung
        khac han thay vi bao loi."""
        x, y, rong, cao = bbox
        cao_anh, rong_anh = anh.shape[:2]
        x1, y1 = max(0, x), max(0, y)
        x2, y2 = min(rong_anh, x + rong), min(cao_anh, y + cao)
        if x2 <= x1 or y2 <= y1:
            # bbox nam hoan toan ngoai anh: khong co gi de do. Tra 0.0 (coi nhu toi)
            # de cong chat luong tu choi, thay vi tra gia tri trung tinh.
            logger.warning("bbox=%s nam ngoai anh %sx%s, tra do sang 0.0", bbox, rong_anh, cao_anh)
            return 0.0
        xam = cv2.cvtColor(anh[y1:y2, x1:x2], cv2.COLOR_BGR2GRAY)
        return round(float(xam.mean()) / 255.0, 4)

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
