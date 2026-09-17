import math
from pathlib import Path

import pytest

from face_service import FaceService

FIXTURES = Path(__file__).parent / "fixtures"


def anh(ten: str) -> bytes:
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return duong_dan.read_bytes()


@pytest.fixture(scope="module")
def engine() -> FaceService:
    return FaceService()


def test_anh_mot_nguoi_tra_ve_dung_mot_khuon_mat(engine):
    ket_qua = engine.detect(anh("nguoi_a_1.jpg"))
    assert len(ket_qua) == 1


def test_vector_co_512_chieu_va_da_chuan_hoa(engine):
    mat = engine.detect(anh("nguoi_a_1.jpg"))[0]

    assert len(mat.embedding) == 512
    do_dai = math.sqrt(sum(x * x for x in mat.embedding))
    assert do_dai == pytest.approx(1.0, abs=1e-4)


def test_anh_hai_nguoi_tra_ve_hai_khuon_mat(engine):
    """Day la ca 'quet mot luc nhieu mat' — phai ra danh sach, khong phai mot ket qua."""
    ket_qua = engine.detect(anh("hai_mat.jpg"))
    assert len(ket_qua) == 2


def test_anh_khong_co_mat_tra_ve_danh_sach_rong(engine):
    # Anh den 100x100, khong co khuon mat nao.
    import cv2
    import numpy as np

    den = np.zeros((100, 100, 3), dtype=np.uint8)
    ok, buf = cv2.imencode(".jpg", den)
    assert ok
    assert engine.detect(buf.tobytes()) == []


def test_cung_mot_nguoi_thi_giong_nhau_hon_hai_nguoi_khac(engine):
    a1 = engine.detect(anh("nguoi_a_1.jpg"))[0].embedding
    a2 = engine.detect(anh("nguoi_a_2.jpg"))[0].embedding
    b1 = engine.detect(anh("nguoi_b_1.jpg"))[0].embedding

    def giong(x, y):
        return sum(p * q for p, q in zip(x, y))   # vector da chuan hoa -> tich vo huong

    assert giong(a1, a2) > giong(a1, b1)
    assert giong(a1, a2) > 0.4
