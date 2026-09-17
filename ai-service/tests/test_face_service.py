import math
from pathlib import Path

import cv2
import numpy as np
import pytest

from face_service import CHIEU_VECTOR, FaceService

FIXTURES = Path(__file__).parent / "fixtures"


def anh(ten: str) -> bytes:
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return duong_dan.read_bytes()


@pytest.fixture(scope="module")
def engine() -> FaceService:
    # Nap model that. Moi test dung fixture nay PHAI co @pytest.mark.can_model,
    # neu khong may thieu models/anti_spoof.onnx se ERROR thay vi skip.
    return FaceService()


@pytest.mark.can_model
def test_anh_mot_nguoi_tra_ve_dung_mot_khuon_mat(engine):
    ket_qua = engine.detect(anh("nguoi_a_1.jpg"))
    assert len(ket_qua) == 1


@pytest.mark.can_model
def test_vector_co_512_chieu_va_da_chuan_hoa(engine):
    mat = engine.detect(anh("nguoi_a_1.jpg"))[0]

    assert len(mat.embedding) == 512
    do_dai = math.sqrt(sum(x * x for x in mat.embedding))
    assert do_dai == pytest.approx(1.0, abs=1e-4)


@pytest.mark.can_model
def test_anh_hai_nguoi_tra_ve_hai_khuon_mat(engine):
    """Day la ca 'quet mot luc nhieu mat' — phai ra danh sach, khong phai mot ket qua."""
    ket_qua = engine.detect(anh("hai_mat.jpg"))
    assert len(ket_qua) == 2


@pytest.mark.can_model
def test_anh_khong_co_mat_tra_ve_danh_sach_rong(engine):
    # Anh den 100x100, khong co khuon mat nao.
    import cv2
    import numpy as np

    den = np.zeros((100, 100, 3), dtype=np.uint8)
    ok, buf = cv2.imencode(".jpg", den)
    assert ok
    assert engine.detect(buf.tobytes()) == []


@pytest.mark.can_model
def test_cung_mot_nguoi_thi_giong_nhau_hon_hai_nguoi_khac(engine):
    a1 = engine.detect(anh("nguoi_a_1.jpg"))[0].embedding
    a2 = engine.detect(anh("nguoi_a_2.jpg"))[0].embedding
    b1 = engine.detect(anh("nguoi_b_1.jpg"))[0].embedding

    def giong(x, y):
        return sum(p * q for p, q in zip(x, y))   # vector da chuan hoa -> tich vo huong

    assert giong(a1, a2) > giong(a1, b1)
    assert giong(a1, a2) > 0.4


# --- Cac test duoi day khong dung model that: dung FaceService gia bang
# object.__new__ de bo qua __init__ (khong nap model), sau do gan _app gia. ---


class MatGia:
    """Gia lap doi tuong insightface.app.common.Face — chi can cac thuoc tinh detect() doc."""

    def __init__(self, bbox, normed_embedding, det_score=1.0):
        self.bbox = bbox
        self.normed_embedding = normed_embedding
        self.det_score = det_score


class AppGia:
    def __init__(self, mats):
        self._mats = mats

    def get(self, anh):
        return self._mats


class ChongGiaGia:
    """Gia lap AntiSpoof — khong dung model that, luon tra diem co dinh."""

    def score(self, anh_bgr, bbox) -> float:
        return 1.0


def engine_gia(mats) -> FaceService:
    engine = object.__new__(FaceService)
    engine._app = AppGia(mats)
    engine._chong_gia = ChongGiaGia()
    return engine


def anh_den_gia() -> bytes:
    """Anh hop le bat ky de qua duoc buoc cv2.imdecode — noi dung khong quan trong
    vi AppGia.get() bo qua tham so anh, luon tra ve danh sach mat da dat san."""
    den = np.zeros((100, 100, 3), dtype=np.uint8)
    ok, buf = cv2.imencode(".jpg", den)
    assert ok
    return buf.tobytes()


def vector_hop_le() -> list[float]:
    v = np.zeros(CHIEU_VECTOR, dtype=np.float32)
    v[0] = 1.0
    return v.tolist()


def test_detect_bytes_rong_nem_value_error():
    engine = object.__new__(FaceService)
    with pytest.raises(ValueError):
        engine.detect(b"")


def test_detect_bytes_rac_nem_value_error():
    engine = object.__new__(FaceService)
    with pytest.raises(ValueError):
        engine.detect(b"day khong phai anh, chi la chuoi byte rac")


def test_cham_chat_luong_mat_lon_diem_cao_hon_mat_nho():
    mat = MatGia(bbox=(0, 0, 0, 0), normed_embedding=None, det_score=0.9)
    diem_nho = FaceService._cham_chat_luong(mat, 60, 60)
    diem_lon = FaceService._cham_chat_luong(mat, 200, 200)
    assert diem_lon > diem_nho


def test_cham_chat_luong_luon_trong_khoang_0_1():
    truong_hop = [(10, 10, 0.5), (60, 60, 1.0), (160, 160, 0.95), (500, 500, 0.8)]
    for rong, cao, det_score in truong_hop:
        mat = MatGia(bbox=(0, 0, 0, 0), normed_embedding=None, det_score=det_score)
        diem = FaceService._cham_chat_luong(mat, rong, cao)
        assert 0.0 <= diem <= 1.0


def test_cham_chat_luong_mat_rat_lon_bi_chan_tran_o_det_score():
    mat = MatGia(bbox=(0, 0, 0, 0), normed_embedding=None, det_score=0.87)
    diem = FaceService._cham_chat_luong(mat, 1000, 1000)
    assert diem == pytest.approx(0.87, abs=1e-4)


def test_bo_loc_canh_mat_toi_thieu_chi_giu_mat_du_lon():
    vector = vector_hop_le()
    mat_nho = MatGia(bbox=(0, 0, 50, 50), normed_embedding=vector)      # canh 50 < 60
    mat_du_lon = MatGia(bbox=(0, 0, 100, 100), normed_embedding=vector)  # canh 100 >= 60

    engine = engine_gia([mat_nho, mat_du_lon])
    ket_qua = engine.detect(anh_den_gia())

    assert len(ket_qua) == 1
    assert ket_qua[0].bbox == (0, 0, 100, 100)
    assert len(ket_qua[0].embedding) == CHIEU_VECTOR


def test_bo_qua_mat_co_vector_khong_hop_le():
    """Mat co normed_embedding toan so 0 (do dai = 0) hoac chua NaN (do dai = nan)
    deu phai bi bo qua — khong duoc lot ra ngoai nhu the da chuan hoa."""
    vector_toan_khong = np.zeros(CHIEU_VECTOR, dtype=np.float32).tolist()
    vector_co_nan = np.full(CHIEU_VECTOR, np.nan, dtype=np.float32).tolist()

    mat_khong = MatGia(bbox=(0, 0, 100, 100), normed_embedding=vector_toan_khong)
    mat_nan = MatGia(bbox=(0, 0, 100, 100), normed_embedding=vector_co_nan)

    engine = engine_gia([mat_khong, mat_nan])
    ket_qua = engine.detect(anh_den_gia())

    assert ket_qua == []
