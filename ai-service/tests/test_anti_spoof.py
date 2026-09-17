from pathlib import Path

import cv2
import numpy as np
import pytest

from anti_spoof import CANH_VAO, AntiSpoof
from face_service import FaceService

FIXTURES = Path(__file__).parent / "fixtures"

# Test nao nap model that thi gan @pytest.mark.can_model (xem tests/conftest.py):
# thieu models/anti_spoof.onnx thi CHI cac test do skip, con cac test tinh
# (_softmax, _tinh_bien_cat) van chay tren may vua clone.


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


@pytest.mark.can_model
def test_mat_that_duoc_diem_cao(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > 0.6


@pytest.mark.can_model
def test_anh_in_bi_diem_thap(cham, engine):
    """Day dung la kieu tan cong hoi dong hay thu tai cho: gio anh dien thoai len."""
    assert diem(cham, engine, "anh_in_a.jpg") < 0.6


@pytest.mark.can_model
def test_mat_that_luon_cao_hon_anh_in(cham, engine):
    assert diem(cham, engine, "nguoi_a_1.jpg") > diem(cham, engine, "anh_in_a.jpg")


def liveness_duy_nhat(engine, du_lieu: bytes) -> float:
    mat = engine.detect(du_lieu)
    assert len(mat) == 1, f"Anh mau phai co dung mot khuon mat, thay {len(mat)}"
    return mat[0].liveness


@pytest.mark.can_model
def test_anh_mau_chinh_chu_mat_that_cao_hon_han_anh_gia(engine, anh_mau_chinh_chu):
    """Luoi an toan cho loi nguy hiem nhat cua tinh nang: DAO LOP. Doi xac_suat[1]
    thanh xac_suat[0] se chan nguoi that va cho anh in qua — truoc test nay ca bo
    test van xanh.

    Chay TOAN BO pipeline that FaceService.detect() (SCRFD -> cat vung -> MiniFASNet)
    tren anh mau chinh chu cua kho model (tai luc test, xem tests/conftest.py).
    Day la anh ben thu ba cho test tu dong, KHONG thay the anh nhom tu chup cho
    chuong thuc nghiem (cac test nguoi_a_1.jpg / anh_in_a.jpg o tren)."""
    that = liveness_duy_nhat(engine, anh_mau_chinh_chu("image_T1.jpg"))
    gia = liveness_duy_nhat(engine, anh_mau_chinh_chu("image_F1.jpg"))

    assert that > 0.6 > gia
    assert that - gia > 0.5


# --- Test cau truc: khong can anh khuon mat nguoi, chi can model tren dia. ---
# Muc dich: dam bao anti_spoof.py co it nhat mot vai test THUC SU CHAY duoc
# tren may khong co fixture anh nguoi (moi CI/clone moi deu roi vao truong hop
# nay, vi cac anh nguoi trong tests/fixtures/ khong duoc commit).


@pytest.mark.can_model
def test_model_nap_duoc_va_dung_hinh_dang_input_output():
    cham = AntiSpoof()
    dau_vao = cham._session.get_inputs()[0]
    dau_ra = cham._session.get_outputs()[0]

    assert list(dau_vao.shape[-3:]) == [3, CANH_VAO, CANH_VAO]
    assert dau_ra.shape[-1] == 3


@pytest.mark.can_model
def test_score_tren_anh_tong_hop_tra_ve_float_trong_0_1():
    cham = AntiSpoof()
    rng = np.random.default_rng(0)
    anh = rng.integers(0, 256, size=(200, 200, 3), dtype=np.uint8)

    diem = cham.score(anh, (50, 50, 80, 80))

    assert isinstance(diem, float)
    assert 0.0 <= diem <= 1.0


@pytest.mark.can_model
def test_score_bbox_ngoai_anh_tra_ve_0_khong_crash():
    # Tam bbox nam qua xa ngoai anh (100x100) khien vung cat rong. Phai fail-closed
    # tra 0.0 thay vi de cv2.resize crash tren vung rong.
    cham = AntiSpoof()
    anh = np.zeros((100, 100, 3), dtype=np.uint8)

    diem = cham.score(anh, (5000, 5000, 10, 10))

    assert diem == 0.0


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


def test_cat_vung_noi_rong_bbox_goc_phai_duoi_kep_dung_bien_anh():
    # Kiem toa do bien da tinh (khong chi kich thuoc vung cat): numpy tu kep chi so
    # slicing vuot chieu dai mang, nen kiem qua vung.shape se khong phat hien duoc
    # neu thieu phep kep min(...) o phia phai/duoi. Tam bbox = (95, 95), canh noi
    # rong = 10 * 2.7 = 27 -> khong kep thi phai/duoi = 95 + 13.5 = 108, vuot qua
    # bien anh (100) — phai bi kep dung ve 100.
    trai, tren, phai, duoi = AntiSpoof._tinh_bien_cat((100, 100), (90, 90, 10, 10))

    assert (trai, tren, phai, duoi) == (81, 81, 100, 100)


def test_cat_vung_noi_rong_bbox_lon_hon_anh_kep_dung_bien_anh():
    # Tam bbox = (130, 130) tren anh 50x50, canh noi rong rat lon (810). Khong kep
    # thi trai/tren am rat sau (-275) va phai/duoi vuot rat xa (535) — phai bi kep
    # dung ve dung bien anh (0, 0, 50, 50).
    trai, tren, phai, duoi = AntiSpoof._tinh_bien_cat((50, 50), (-20, -20, 300, 300))

    assert (trai, tren, phai, duoi) == (0, 0, 50, 50)
