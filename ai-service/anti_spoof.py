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
# 2.7 la he so cua chinh model nay (ten goc 2.7_80x80_MiniFASNetV2). Day la he so
# TOI DA: mat qua lon so voi anh thi _tinh_bien_cat giam he so cho vua anh.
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
        x, y, rong, cao = bbox
        cao_anh, rong_anh = anh_bgr.shape[:2]
        if rong <= 0 or cao <= 0 or x >= rong_anh or y >= cao_anh or x + rong <= 0 or y + cao <= 0:
            # bbox suy bien (thuat toan cat chia cho rong/cao) hoac nam HOAN TOAN ngoai
            # anh (thuat toan cat se DICH vung cat vao goc anh va cham diem mot vung
            # khong co mat). Fail-closed nhu duoi: tra 0.0.
            logger.warning("bbox=%s khong hop le voi anh %sx%s, tra diem 0.0", bbox, rong_anh, cao_anh)
            return 0.0
        vung = self._cat_vung_noi_rong(anh_bgr, bbox)
        if vung.size == 0:
            # Phong thu: bbox da qua kiem tra o tren thi thuat toan goc luon cho vung
            # khong rong, nhung vung rong se lam cv2.resize crash. Fail-closed:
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
        """Tinh (trai, tren, phai, duoi) cua vung noi rong quanh bbox (x, y, rong, cao).

        CHEP DUNG thuat toan CropImage._get_new_box cua tac gia model — ham minivision
        dung de cat patch khi HUAN LUYEN va khi suy luan (test.py). Khong tu nghi lai:
        nguong liveness 0.60 se duoc hieu chinh tren chinh cach cat nay.
          Kho:    https://github.com/minivision-ai/Silent-Face-Anti-Spoofing
          Commit: b6d5f04ad78778917853b25c778acef6d5626d15
          File:   src/generate_patches.py, dong 17-51
          https://github.com/minivision-ai/Silent-Face-Anti-Spoofing/blob/b6d5f04ad78778917853b25c778acef6d5626d15/src/generate_patches.py#L17-L51

        Ba diem khac cach cat vuong cu, deu theo ban goc:
          1. Vung cat CHU NHAT rong*he_so x cao*he_so (giu ti le bbox), khong vuong.
          2. Mat qua lon so voi anh thi GIAM he_so cho vung cat vua anh.
          3. Vung cat tran bien thi DICH vao trong anh (giu nguyen kich thuoc), khong
             chi kep — nen mat sat mep khung van vao model dung ti le.

        Ban ONNX cua yakhyo/face-anti-spoofing (onnx_inference.py, commit
        aea85c1fa14e4d52a7910af75d59ef51e62a2267) giu 1 va 2 nhung o buoc 3 chi KEP,
        khong dich. Chon ban minivision vi day la cach tao du lieu luc huan luyen.

        phai/duoi la chi so BAO GOM (inclusive) nhu ban goc: cat bang
        anh[tren:duoi + 1, trai:phai + 1]. Ban goc chia cho rong/cao — score() da
        chan bbox suy bien truoc khi goi toi day.
        """
        cao_anh, rong_anh = kich_thuoc_anh
        x, y, rong, cao = bbox

        he_so = min((cao_anh - 1) / cao, min((rong_anh - 1) / rong, HE_SO_NOI_RONG))

        rong_moi = rong * he_so
        cao_moi = cao * he_so
        tam_x, tam_y = rong / 2 + x, cao / 2 + y

        trai = tam_x - rong_moi / 2
        tren = tam_y - cao_moi / 2
        phai = tam_x + rong_moi / 2
        duoi = tam_y + cao_moi / 2

        if trai < 0:
            phai -= trai
            trai = 0

        if tren < 0:
            duoi -= tren
            tren = 0

        if phai > rong_anh - 1:
            trai -= phai - rong_anh + 1
            phai = rong_anh - 1

        if duoi > cao_anh - 1:
            tren -= duoi - cao_anh + 1
            duoi = cao_anh - 1

        return int(trai), int(tren), int(phai), int(duoi)

    @staticmethod
    def _cat_vung_noi_rong(anh: np.ndarray, bbox: tuple[int, int, int, int]) -> np.ndarray:
        trai, tren, phai, duoi = AntiSpoof._tinh_bien_cat(anh.shape[:2], bbox)
        return anh[tren:duoi + 1, trai:phai + 1]       # phai/duoi inclusive, nhu ban goc

    @staticmethod
    def _softmax(x: np.ndarray) -> np.ndarray:
        e = np.exp(x - np.max(x))
        return e / e.sum()
