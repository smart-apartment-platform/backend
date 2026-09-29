import uuid

import pytest

import face_repository as kho


def vector(chieu_chinh: int, do_lech: float = 0.0) -> list[float]:
    """Vector don vi tren mot truc, lech nhe de tao cac muc do giong nhau khac nhau."""
    v = [0.0] * 512
    v[chieu_chinh] = 1.0
    if do_lech:
        v[(chieu_chinh + 1) % 512] = do_lech
    do_dai = sum(x * x for x in v) ** 0.5
    return [x / do_dai for x in v]


def test_luu_nhieu_vector_cho_mot_nguoi():
    ma = str(uuid.uuid4())
    assert kho.save(ma, [(vector(0), 0.9), (vector(0, 0.1), 0.8)]) == 2
    assert kho.count(ma)[0] == 2


def test_dang_ky_lai_thay_the_toan_bo_khong_tich_luy():
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(0, 0.1), 0.8)])
    kho.save(ma, [(vector(5), 0.95)])

    assert kho.count(ma)[0] == 1


def test_tim_ra_dung_nguoi_da_dang_ky():
    ma_a, ma_b = str(uuid.uuid4()), str(uuid.uuid4())
    kho.save(ma_a, [(vector(0), 0.9)])
    kho.save(ma_b, [(vector(100), 0.9)])

    khop = kho.identify(vector(0, 0.05))

    assert khop is not None
    assert khop.resident_id == ma_a
    assert khop.similarity > 0.9


def test_bang_rong_thi_tra_ve_none():
    assert kho.identify(vector(0)) is None


def test_nguoi_la_van_tra_similarity_that_du_rat_thap():
    """Kho la ham thuan: KHONG nuot nguoi la thanh None. similarity cua nguoi la
    phai ra nguyen ven de ve phan phoi diem FAR/FRR (spec muc 6.2, match_score).

    Dung vector KHONG vuong goc (cos = 0.1) chu khong phai vuong goc hoan toan:
    vuong goc cho similarity 0.0, khong phan biet duoc "tra dung 0.0" voi "ep ve 0"."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])

    la = [0.0] * 512
    la[0], la[300] = 0.1, (1 - 0.1 ** 2) ** 0.5    # vector don vi, cos voi vector(0) = 0.1

    khop = kho.identify(la)

    assert khop is not None
    assert khop.resident_id == ma
    assert khop.similarity == pytest.approx(0.1, abs=1e-4)


def test_xoa_thi_khong_tim_thay_nua():
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])

    assert kho.delete(ma) == 1
    assert kho.identify(vector(0)) is None
    assert kho.count(ma) == (0, None)


def test_gop_theo_nguoi_lay_diem_cao_nhat():
    """Mot nguoi co nhieu vector — ket qua phai la MOT dong voi diem tot nhat."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(50), 0.9)])

    khop = kho.identify(vector(50))

    assert khop.resident_id == ma
    assert khop.similarity == pytest.approx(1.0, abs=1e-4)


def test_save_loi_giua_vong_lap_khong_lam_mat_vector_cu():
    """save() phai nguyen tu: mot vector sai chieu lam INSERT thu hai nem loi thi
    toan bo (ca DELETE) phai rollback, khong duoc mat vector da dang ky truoc do."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])

    with pytest.raises(Exception):
        kho.save(ma, [(vector(1), 0.9), ([0.0, 0.0, 0.0], 0.8)])

    assert kho.count(ma)[0] == 1
    khop = kho.identify(vector(0))
    assert khop is not None
    assert khop.resident_id == ma
