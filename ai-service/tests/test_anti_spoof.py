from pathlib import Path

import cv2
import numpy as np
import pytest

from anti_spoof import CANH_VAO, AntiSpoof
from face_service import FaceService

FIXTURES = Path(__file__).parent / "fixtures"
DUONG_DAN_MODEL = Path(__file__).parent.parent / "models" / "anti_spoof.onnx"

# Model khong nam trong git (file nhi phan lon, xem models/README.md). Ca file
# test nay can model tren dia de nap AntiSpoof — thieu thi bo qua tat ca, khong
# de loi nap model che mat loi test thuc su.
pytestmark = pytest.mark.skipif(
    not DUONG_DAN_MODEL.exists(),
    reason="Thieu model models/anti_spoof.onnx — xem ai-service/models/README.md de tai",
)


def anh_bgr(ten: str):
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return cv2.imread(str(duong_dan))


@pytest.fixture(scope="module")
def cham():
    return AntiSpoof()


@pytest.fixture(scope="module")
def engine():
    return FaceService()


def diem(cham, engine, ten: str) -> float:
    goc = anh_bgr(ten)
    ok, buf = cv2.imencode(".jpg", goc)
    assert ok
    mat = engine.detect(buf.tobytes())
    assert mat, f"Khong tim thay khuon mat nao trong {ten}"
    return cham.score(goc, mat[0].bbox)


def test_mat_that_duoc_diem_cao(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > 0.6


def test_anh_in_bi_diem_thap(cham, engine):
    """Day dung la kieu tan cong hoi dong hay thu tai cho: gio anh dien thoai len."""
    assert diem(cham, engine, "anh_in_a.jpg") < 0.6


def test_mat_that_luon_cao_hon_anh_in(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > diem(cham, engine, "anh_in_a.jpg")


# --- Test cau truc: khong can anh khuon mat nguoi, chi can model tren dia. ---
# Muc dich: dam bao anti_spoof.py co it nhat mot vai test THUC SU CHAY duoc
# tren may khong co fixture anh nguoi (moi CI/clone moi deu roi vao truong hop
# nay, vi cac anh nguoi trong tests/fixtures/ khong duoc commit).


def test_model_nap_duoc_va_dung_hinh_dang_input_output():
    cham = AntiSpoof()
    dau_vao = cham._session.get_inputs()[0]
    dau_ra = cham._session.get_outputs()[0]

    assert list(dau_vao.shape[-3:]) == [3, CANH_VAO, CANH_VAO]
    assert dau_ra.shape[-1] == 3


def test_score_tren_anh_tong_hop_tra_ve_float_trong_0_1():
    cham = AntiSpoof()
    rng = np.random.default_rng(0)
    anh = rng.integers(0, 256, size=(200, 200, 3), dtype=np.uint8)

    diem = cham.score(anh, (50, 50, 80, 80))

    assert isinstance(diem, float)
    assert 0.0 <= diem <= 1.0


def test_softmax_tong_xac_suat_bang_1():
    xac_suat = AntiSpoof._softmax(np.array([0.5, -1.2, 3.3]))
    assert xac_suat.sum() == pytest.approx(1.0)


def test_softmax_khong_tran_so_voi_logit_lon():
    xac_suat = AntiSpoof._softmax(np.array([1000.0, 1000.0, 1000.0]))
    assert np.all(np.isfinite(xac_suat))
    assert xac_suat.sum() == pytest.approx(1.0)


def test_cat_vung_noi_rong_bbox_goc_trai_tren_khong_rong_khong_tran():
    anh = np.zeros((100, 100, 3), dtype=np.uint8)
    vung = AntiSpoof._cat_vung_noi_rong(anh, (0, 0, 10, 10))

    assert vung.size > 0
    assert vung.shape[0] <= 100 and vung.shape[1] <= 100


def test_cat_vung_noi_rong_bbox_goc_phai_duoi_khong_rong_khong_tran():
    anh = np.zeros((100, 100, 3), dtype=np.uint8)
    vung = AntiSpoof._cat_vung_noi_rong(anh, (90, 90, 10, 10))

    assert vung.size > 0
    assert vung.shape[0] <= 100 and vung.shape[1] <= 100


def test_cat_vung_noi_rong_bbox_lon_hon_anh_khong_rong_khong_tran():
    anh = np.zeros((50, 50, 3), dtype=np.uint8)
    vung = AntiSpoof._cat_vung_noi_rong(anh, (-20, -20, 300, 300))

    assert vung.size > 0
    assert vung.shape[0] <= 50 and vung.shape[1] <= 50
