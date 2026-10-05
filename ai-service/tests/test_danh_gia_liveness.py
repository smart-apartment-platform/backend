"""Test danh_gia_liveness.py khong can model that (engine gia)."""
import importlib.util
from pathlib import Path
from types import SimpleNamespace

import cv2
import numpy as np
import pytest

_DUONG_DAN = Path(__file__).parent.parent / "eval" / "danh_gia_liveness.py"
_spec = importlib.util.spec_from_file_location("danh_gia_liveness", _DUONG_DAN)
dg = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(dg)


# --- ham thuan ----------------------------------------------------------------

THAT = np.array([0.9, 0.8, 0.7, 0.4])
GIA = {"in": np.array([0.5, 0.65, 0.2, 0.1]), "man_hinh": np.array([0.85, 0.3])}


def test_apcer_bpcer_tay():
    r = dg.apcer_bpcer(THAT, GIA, 0.6)
    assert r["apcer"]["in"] == pytest.approx(0.25)       # chi 0.65 >= 0.6
    assert r["apcer"]["man_hinh"] == pytest.approx(0.5)  # 0.85
    assert r["apcer_max"] == pytest.approx(0.5)
    assert r["bpcer"] == pytest.approx(0.25)             # chi 0.4 < 0.6


def test_apcer_bpcer_bien_la_chap_nhan():
    r = dg.apcer_bpcer(np.array([0.6]), {"x": np.array([0.6])}, 0.6)
    assert r["apcer_max"] == 1.0 and r["bpcer"] == 0.0


def _tham_chieu(that, gia, t):
    return (t, max(float(np.mean(v >= t)) for v in gia.values()), float(np.mean(that < t)),
            {k: float(np.mean(v >= t)) for k, v in gia.items()})


def test_quet_bang_cach_ngay_tho():
    rng = np.random.default_rng(0)
    that = rng.random(300)
    gia = {"a": rng.random(200), "b": rng.random(50) * 0.7, "c": np.round(rng.random(80), 1)}
    bang = dg.quet_nguong_liveness(that, gia)
    moc = np.unique(np.concatenate([that, *gia.values()]))
    assert len(bang) == len(moc)
    for (t, am, bp, theo), t0 in zip(bang, moc):
        e = _tham_chieu(that, gia, float(t0))
        assert t == pytest.approx(e[0])
        assert am == pytest.approx(e[1])
        assert bp == pytest.approx(e[2])
        assert theo == pytest.approx(e[3])


def test_nguong_tai_apcer_va_can_bang():
    bang = dg.quet_nguong_liveness(THAT, GIA)
    kq = dg.nguong_tai_apcer(bang, 0.0)
    assert kq is not None
    t, ap, bp = kq
    assert t == pytest.approx(0.9) and ap == 0.0 and bp == pytest.approx(0.75)
    kq = dg.nguong_tai_apcer(bang, 0.5)
    assert kq[0] == pytest.approx(0.1) or kq[1] <= 0.5
    assert kq[0] == min(b[0] for b in bang if b[1] <= 0.5)
    # khong dat duoc: gia lot het o moi nguong co trong bang
    bang2 = dg.quet_nguong_liveness(np.array([0.1]), {"x": np.array([0.1])})
    assert dg.nguong_tai_apcer(bang2, 0.0) is None


def test_diem_can_bang():
    bang = dg.quet_nguong_liveness(THAT, GIA)
    v, t = dg.diem_can_bang(bang)
    best = min(abs(b[1] - b[2]) for b in bang)
    ung = [b for b in bang if abs(abs(b[1] - b[2]) - best) < 1e-12 and b[0] == t]
    assert ung and v == pytest.approx((ung[0][1] + ung[0][2]) / 2)
    assert dg.diem_can_bang([]) == (None, None)


# --- gom_mau voi engine gia ---------------------------------------------------

class EngineGia:
    """Chieu cao anh quyet dinh so mat (40 -> 0 mat, 50 -> 2 mat), liveness = mean/255."""

    def __init__(self):
        self.goi = 0

    def detect(self, b):
        self.goi += 1
        img = cv2.imdecode(np.frombuffer(b, np.uint8), cv2.IMREAD_COLOR)
        h = img.shape[0]
        n = 0 if h == 40 else 2 if h == 50 else 1
        live = float(img.mean()) / 255.0
        return [SimpleNamespace(liveness=live) for _ in range(n)]


def _anh(duong_dan, gia_tri, h=60):
    duong_dan.parent.mkdir(parents=True, exist_ok=True)
    cv2.imwrite(str(duong_dan), np.full((h, 80, 3), gia_tri, np.uint8))


def _video(duong_dan, so_giay=2, fps=10):
    duong_dan.parent.mkdir(parents=True, exist_ok=True)
    w = cv2.VideoWriter(str(duong_dan), cv2.VideoWriter_fourcc(*"mp4v"), fps, (80, 60))
    for i in range(so_giay * fps):
        w.write(np.full((60, 80, 3), 100, np.uint8))
    w.release()


def test_gom_mau_tach_loai_va_bo_qua(tmp_path):
    _anh(tmp_path / "A" / "probe" / "1.png", 230)
    _anh(tmp_path / "A" / "probe" / "2.png", 200)
    _anh(tmp_path / "A" / "probe" / "khong_mat.png", 200, h=40)
    _anh(tmp_path / "A" / "spoof" / "in" / "1.png", 100)
    _anh(tmp_path / "A" / "spoof" / "in" / "hai_mat.png", 100, h=50)
    _anh(tmp_path / "B" / "spoof" / "man_hinh" / "1.png", 150)
    (tmp_path / "A" / "probe" / "ghi_chu.txt").write_text("x")
    _video(tmp_path / "B" / "spoof" / "video" / "v.mp4")

    rows, that, gia, bo_qua = dg.gom_mau(tmp_path, EngineGia(), fps=2)

    assert sorted(gia) == ["in", "man_hinh", "video"]
    assert that.size == 2
    assert gia["in"].size == 1 and gia["man_hinh"].size == 1
    assert gia["video"].size == 4                      # 2 s * 2 khung/giay
    assert gia["man_hinh"][0] == pytest.approx(150 / 255, abs=0.01)
    assert bo_qua["that"] == 1 and bo_qua["in"] == 1
    assert sum(1 for r in rows if r["loai"] == "that") == 2
    khung = [r["khung"] for r in rows if r["loai"] == "video"]
    assert khung == [0, 5, 10, 15]
    assert all(r["khung"] == "" for r in rows if r["loai"] != "video")
    assert {"nguoi", "loai", "tep", "khung", "liveness"} <= set(rows[0])


def test_gom_mau_thieu_du_lieu(tmp_path):
    _anh(tmp_path / "A" / "probe" / "1.png", 200)
    rows, that, gia, bo_qua = dg.gom_mau(tmp_path, EngineGia(), fps=2)
    assert that.size == 1 and gia == {}
