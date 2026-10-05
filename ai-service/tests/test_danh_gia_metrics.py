"""
Kiem chi so cua eval/danh_gia_nguong.py — thuan numpy, khong can model hay DB.

eval/ khong phai package nen nap file bang importlib. Module nap face_service o muc
module (chi import, khong khoi tao model) nen van chay duoc tren may thieu model.
"""
import importlib.util
import time
from pathlib import Path

import numpy as np
import pytest

_DUONG_DAN = Path(__file__).resolve().parent.parent / "eval" / "danh_gia_nguong.py"
_spec = importlib.util.spec_from_file_location("danh_gia_nguong", _DUONG_DAN)
dg = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(dg)


def _quet_nguong_cham(genuine, impostor):
    """Cach tinh goc (O(n*m)) lam chuan doi chieu cho ban vector hoa."""
    moc = np.unique(np.concatenate([genuine, impostor]))
    return [(float(t), float(np.mean(impostor >= t)), float(np.mean(genuine < t))) for t in moc]


def test_far_frr_tren_du_lieu_biet_truoc():
    genuine = np.array([0.9, 0.8, 0.5, 0.3])
    impostor = np.array([0.1, 0.2, 0.6, 0.05])
    far, frr = dg.far_frr(genuine, impostor, 0.5)
    assert far == pytest.approx(0.25)   # chi 0.6 >= 0.5
    assert frr == pytest.approx(0.25)   # chi 0.3 < 0.5


def test_quet_nguong_vector_hoa_giong_cach_tinh_goc():
    rng = np.random.default_rng(7)
    genuine = rng.normal(0.65, 0.1, 300)
    impostor = rng.normal(0.1, 0.08, 2000)
    # Co diem trung nhau giua hai mang de kiem bien >= / <.
    impostor[:5] = genuine[:5]
    nhanh = dg.quet_nguong(genuine, impostor)
    cham = _quet_nguong_cham(genuine, impostor)
    assert len(nhanh) == len(cham)
    for (t1, far1, frr1), (t2, far2, frr2) in zip(nhanh, cham):
        assert t1 == pytest.approx(t2)
        assert far1 == pytest.approx(far2)
        assert frr1 == pytest.approx(frr2)


def test_quet_nguong_chay_nhanh_o_quy_mo_lfw():
    rng = np.random.default_rng(1)
    genuine = rng.normal(0.65, 0.1, 2_000)
    impostor = rng.normal(0.1, 0.08, 200_000)
    bat_dau = time.perf_counter()
    bang = dg.quet_nguong(genuine, impostor)
    assert time.perf_counter() - bat_dau < 2.0
    assert len(bang) == np.unique(np.concatenate([genuine, impostor])).size


def test_eer_va_nguong_tai_far():
    genuine = np.array([0.9, 0.8, 0.7, 0.6, 0.4])
    impostor = np.array([0.1, 0.2, 0.3, 0.5, 0.65])
    bang = dg.quet_nguong(genuine, impostor)
    eer, t_eer = dg.tim_eer(bang)
    assert eer == pytest.approx(0.2)            # tai t=0.6 hoac 0.65: FAR=0.2, FRR=0.2
    t, far, frr = dg.nguong_tai_far(bang, 0.0)  # khong chap nhan mao danh nao
    assert t == pytest.approx(0.7) and far == 0.0 and frr == pytest.approx(0.4)


def test_phan_ra_bang_dung_nguong_access_service():
    kq = dg.phan_ra_bang([0.7, 0.5, 0.3, 0.55], auto_allow=0.55, ask_guard=0.40)
    assert kq == {"cho_qua": 0.5, "hoi_bao_ve": 0.25, "tu_choi": 0.25, "so_luong": 4}
