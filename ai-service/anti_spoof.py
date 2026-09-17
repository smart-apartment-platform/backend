"""
Cham diem lieu khuon mat truoc camera la nguoi that hay mot tam anh phang.

Dung MiniFASNet (Silent-Face-Anti-Spoofing) chay ONNX tren CPU. Thu dong: khong
bat nguoi dung nhay mat hay quay dau, nen van quet lien tuc duoc.

GIOI HAN: chi chan duoc ANH PHANG (anh in, man hinh dien thoai). Mat na 3D hay
deepfake thoi gian thuc deu vuot qua duoc — xem spec muc 10.
"""
import logging
from pathlib import Path

import cv2
import numpy as np
import onnxruntime as ort

logger = logging.getLogger(__name__)

CANH_VAO = 80

# MiniFASNet can vung anh RONG HON khuon mat: ket cau vien, bong do va van moire
# cua man hinh nam o ria chu khong nam tren mat. Cat sat mat la vut di tin hieu.
HE_SO_NOI_RONG = 2.7


class AntiSpoof:
    def __init__(self, duong_dan_model: str | None = None) -> None:
        mac_dinh = Path(__file__).parent / "models" / "anti_spoof.onnx"
        duong_dan = Path(duong_dan_model) if duong_dan_model else mac_dinh
        self._session = ort.InferenceSession(
            str(duong_dan), providers=["CPUExecutionProvider"]
        )
        self._ten_input = self._session.get_inputs()[0].name
        logger.info("Da nap model chong gia mao tu %s", duong_dan)

    def score(self, anh_bgr: np.ndarray, bbox: tuple[int, int, int, int]) -> float:
        vung = self._cat_vung_noi_rong(anh_bgr, bbox)
        if vung.size == 0:
            # Vung cat rong (bbox nam ngoai anh) se lam cv2.resize crash. Fail-closed:
            # tra 0.0 (khong phai mat that) de tang quyet dinh phia sau tu choi vao —
            # TUYET DOI khong tra 1.0 hay gia tri trung tinh, se mo cua cho gia mao.
            logger.warning("Vung cat noi rong bi rong voi bbox=%s, tra diem 0.0", bbox)
            return 0.0
        vung = cv2.resize(vung, (CANH_VAO, CANH_VAO))

        dau_vao = vung.transpose(2, 0, 1).astype(np.float32)[np.newaxis, ...]
        dau_ra = self._session.run(None, {self._ten_input: dau_vao})[0][0]

        xac_suat = self._softmax(dau_ra)
        # Lop 1 la "mat that"; lop 0 va 2 la hai kieu gia mao.
        return float(xac_suat[1])

    @staticmethod
    def _tinh_bien_cat(
        kich_thuoc_anh: tuple[int, int], bbox: tuple[int, int, int, int]
    ) -> tuple[int, int, int, int]:
        """Tinh (trai, tren, phai, duoi) cua vung noi rong quanh bbox, da kep vao bien anh."""
        x, y, rong, cao = bbox
        tam_x, tam_y = x + rong / 2, y + cao / 2
        canh = max(rong, cao) * HE_SO_NOI_RONG

        cao_anh, rong_anh = kich_thuoc_anh
        trai = max(0, int(tam_x - canh / 2))
        tren = max(0, int(tam_y - canh / 2))
        phai = min(rong_anh, int(tam_x + canh / 2))
        duoi = min(cao_anh, int(tam_y + canh / 2))
        return trai, tren, phai, duoi

    @staticmethod
    def _cat_vung_noi_rong(anh: np.ndarray, bbox: tuple[int, int, int, int]) -> np.ndarray:
        trai, tren, phai, duoi = AntiSpoof._tinh_bien_cat(anh.shape[:2], bbox)
        return anh[tren:duoi, trai:phai]

    @staticmethod
    def _softmax(x: np.ndarray) -> np.ndarray:
        e = np.exp(x - np.max(x))
        return e / e.sum()
