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


@pytest.mark.can_model
def test_score_khoa_chi_so_lop_mat_that_la_1_khong_can_mang():
    """Luoi an toan OFFLINE cho cung loi DAO LOP nhu test o tren, nhung KHONG tai anh
    tu mang: test_anh_mau_chinh_chu_mat_that_cao_hon_han_anh_gia tu SKIP khi offline
    hoac chua co cache, nen tren CI khong mang loi doi xac_suat[1] -> [0]/[2] khong
    con luoi nao bat. Test nay chi can models/anti_spoof.onnx tren dia (marker
    can_model), khong dong mang.

    Cach lam: goi score() (dung xac_suat[1] neu code dung), roi TU CHAY LAI model o
    tang thap voi dung tien xu ly (cat vung noi rong -> resize -> transpose) de tinh
    doc lap ca ba xac suat softmax, roi khang dinh score() khop CHINH XAC xac_suat[1],
    khong khop [0] hay [2].

    Anh: nhieu ngau nhien seed=5 (numpy, tat dinh, KHAC seed=0 ma
    test_score_tren_anh_tong_hop_tra_ve_float_trong_0_1 dang dung). Da do thu qua
    model that: cho ba xac suat tach biet rat ro (~0.003 / ~0.990 / ~0.006) — doi
    chi so se lam gia tri tra ve lech han so voi tinh doc lap ben duoi, chu khong
    phai lech mot chut kho nhan ra. Neu ai do doi lai ma ba gia tri tro nen gan
    nhau, assert khac_biet ben duoi se bao ngay thay vi de test vo tinh vo dung."""
    cham = AntiSpoof()
    rng = np.random.default_rng(5)
    anh = rng.integers(0, 256, size=(200, 200, 3), dtype=np.uint8)
    bbox = (50, 50, 80, 80)

    diem = cham.score(anh, bbox)

    # Tu chay lai, CHINH XAC cung tien xu ly voi score(), de co ca ba xac suat
    # doc lap voi gia tri diem tra ve o tren.
    vung = cham._cat_vung_noi_rong(anh, bbox)
    vung = cv2.resize(vung, (CANH_VAO, CANH_VAO))
    dau_vao = vung.transpose(2, 0, 1).astype(np.float32)[np.newaxis, ...]
    dau_ra = cham._session.run(None, {cham._ten_input: dau_vao})[0][0]
    xac_suat = AntiSpoof._softmax(dau_ra)

    khac_biet = min(abs(xac_suat[1] - xac_suat[0]), abs(xac_suat[1] - xac_suat[2]))
    assert khac_biet > 0.3, (
        f"Anh tong hop khong tach biet du ro de bat loi dao lop: xac_suat={xac_suat}")

    assert diem == pytest.approx(float(xac_suat[1]))
    # Khang dinh RO chinh la lop 1, khong phai 0 hay 2 — phong khi so sanh approx
    # tren khong bat duoc vi ly do nao khac.
    assert diem != pytest.approx(float(xac_suat[0]), abs=1e-3)
    assert diem != pytest.approx(float(xac_suat[2]), abs=1e-3)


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
    # bbox nam hoan toan ngoai anh (100x100). Thuat toan cat goc se DICH vung cat vao
    # goc anh (72, 72, 99, 99) va cham diem mot vung khong co mat — phai fail-closed
    # tra 0.0 chu khong cham diem vung do (va khong crash).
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


# --- Bien vung cat: thuat toan _get_new_box cua minivision (xem anti_spoof.py). ---
# Moi so mong doi duoi day duoc tinh bang CHINH ham _get_new_box goc (chep nguyen van
# tu kho minivision, commit b6d5f04) chu khong tinh tay. Kiem TOA DO chu khong kiem
# vung.shape: numpy tu kep chi so slicing vuot mang, nen kiem shape se khong lo ra
# khi thieu mot phep dich/kep. Ghi chu: kich_thuoc_anh = (cao, rong).


def test_tinh_bien_cat_chu_nhat_theo_ti_le_bbox_khong_vuong():
    # bbox 100x140 giua anh 400x400, khong cham bien: vung cat 270x378 (= bbox * 2.7),
    # KHONG phai vuong 378x378 nhu cach cat cu max(rong, cao) * 2.7.
    assert AntiSpoof._tinh_bien_cat((400, 400), (150, 130, 100, 140)) == (65, 11, 335, 389)


def test_tinh_bien_cat_bbox_sat_trai_tren_dich_vao_giu_nguyen_kich_thuoc():
    # Vung 54x81 tran ra ben trai (-17) va ben tren (-25.5): phai DICH sang phai/xuong
    # duoi, giu du 54x81. Chi kep (khong dich) se ra (0, 0, 37, 55); khong kep ra so am.
    assert AntiSpoof._tinh_bien_cat((200, 200), (0, 0, 20, 30)) == (0, 0, 54, 81)


def test_tinh_bien_cat_bbox_sat_phai_duoi_dich_vao_giu_nguyen_kich_thuoc():
    # Vung 54x81 tran qua bien phai/duoi (chi so cuoi 199): phai DICH sang trai/len
    # tren, giu du 54x81 (199 - 145 = 54, 199 - 118 = 81).
    assert AntiSpoof._tinh_bien_cat((200, 200), (190, 180, 20, 30)) == (145, 118, 199, 199)


def test_tinh_bien_cat_mat_qua_lon_giam_he_so_cho_vua_anh():
    # Mat cao 200 tren anh cao 300: 200 * 2.7 = 540 khong vua, he so phai giam con
    # 299/200 = 1.495. Khong giam thi dich xong van tran, tren = -241.
    assert AntiSpoof._tinh_bien_cat((300, 300), (100, 50, 100, 200)) == (75, 0, 224, 299)
    # Doi xung theo chieu rong: he so bi gioi han boi (rong_anh - 1) / rong.
    assert AntiSpoof._tinh_bien_cat((300, 300), (50, 100, 200, 100)) == (0, 75, 299, 224)


def test_tinh_bien_cat_bbox_lon_hon_anh_nam_gon_trong_anh():
    # bbox 300x300 tren anh 50x50: he so giam con 49/300, dich xong phu dung ca anh.
    assert AntiSpoof._tinh_bien_cat((50, 50), (-20, -20, 300, 300)) == (0, 0, 49, 49)


def test_cat_vung_noi_rong_lay_ca_hang_cot_bien_vi_phai_duoi_inclusive():
    # Ban goc cat anh[tren:duoi + 1, trai:phai + 1]: (0, 0, 54, 81) -> 82 hang x 55 cot.
    anh = np.zeros((200, 200, 3), dtype=np.uint8)
    vung = AntiSpoof._cat_vung_noi_rong(anh, (0, 0, 20, 30))

    assert vung.shape == (82, 55, 3)


@pytest.mark.parametrize("bbox", [(10, 10, 0, 30), (10, 10, 30, 0), (10, 10, -5, 30)])
def test_score_bbox_suy_bien_tra_ve_0_khong_chia_cho_0(bbox):
    # Thuat toan goc chia cho rong/cao. Khong can model: score() phai chan TRUOC khi
    # cham toi session ONNX, nen object.__new__ (bo qua __init__) la du.
    cham = object.__new__(AntiSpoof)
    anh = np.zeros((100, 100, 3), dtype=np.uint8)

    assert cham.score(anh, bbox) == 0.0
