import io
import threading
import time
import uuid
from dataclasses import replace
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import cv2
import numpy as np
import pytest
from fastapi.testclient import TestClient

import face_repository as kho
from face_service import DetectedFace, FaceService


class EngineGia:
    """Thay model that trong test route: model that cham va can anh mau.

    Test o day kiem HOP DONG HTTP — hinh dang JSON, ma loi, ket noi cac manh —
    chu khong kiem chat luong nhan dang. Chat luong nhan dang da co test rieng
    o test_face_service.py va test_anti_spoof.py."""

    def __init__(self, ket_qua: list[DetectedFace]):
        self.ket_qua = ket_qua

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        return self.ket_qua


def vector(chieu: int) -> list[float]:
    v = [0.0] * 512
    v[chieu] = 1.0
    return v


def vector_cos(cos: float) -> list[float]:
    """Vector don vi co cosine voi vector(0) dung bang `cos`."""
    v = [0.0] * 512
    v[0], v[300] = cos, (1 - cos ** 2) ** 0.5
    return v


def mat(chieu: int, liveness: float = 0.95, quality: float = 0.9) -> DetectedFace:
    return DetectedFace(bbox=(10, 20, 100, 100), embedding=vector(chieu),
                        quality=quality, liveness=liveness)


class Ban:
    """Gop client va cach thay engine vao mot cho, de test khong phai gan
    thuoc tinh tuy tien len doi tuong app."""

    def __init__(self, client: TestClient, app):
        self._client = client
        self._app = app

    def dat_engine(self, ket_qua: list[DetectedFace]) -> None:
        import face_routes
        self._app.dependency_overrides[face_routes.get_engine] = lambda: EngineGia(ket_qua)

    def __getattr__(self, ten):
        return getattr(self._client, ten)      # post / get / delete chuyen thang cho client


@pytest.fixture
def client():
    from main import app

    with TestClient(app) as c:
        yield Ban(c, app)
    app.dependency_overrides.clear()


def anh_gia(ten: str = "a.jpg"):
    return (ten, io.BytesIO(b"khong-phai-anh-that"), "image/jpeg")


def test_enroll_luu_du_so_anh(client):
    ma = str(uuid.uuid4())
    client.dat_engine([mat(0)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", anh_gia("2.jpg")),
                           ("images", anh_gia("3.jpg"))])

    assert r.status_code == 200
    assert r.json()["enrolled"] == 3
    assert kho.count(ma)[0] == 3


def test_enroll_tu_choi_anh_khong_thay_mat(client):
    ma = str(uuid.uuid4())
    client.dat_engine([])            # khong phat hien mat nao

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia())])

    assert r.status_code == 422
    assert r.json()["rejected"] == [{"index": 0, "reason": "khong thay mat nguoi trong anh"}]


def test_enroll_spoofed_images_cannot_replace_existing_vectors(client):
    resident = str(uuid.uuid4())
    kho.save(resident, [(vector(1), 0.9)] * 3)
    client.dat_engine([mat(0, liveness=0.1)])
    response = client.post("/api/v1/ai/face/enroll", data={"resident_id": resident, "strict_registration": "true"},
                           files=[("images", anh_gia()) for _ in range(3)])
    assert response.status_code == 422
    assert response.json()["enrolled"] == 0
    assert all("chong gia mao" in item["reason"] for item in response.json()["rejected"])
    assert kho.count(resident)[0] == 3


def test_check_spoofed_face_is_rejected_even_when_bright_and_well_detected(client):
    client.dat_engine([replace(mat_co_kps(0.5), liveness=0.1)])
    result = client.post("/api/v1/ai/face/check", data={"strict_registration": "true"}, files={"image": anh_gia()}).json()
    assert result["ok"] is False
    assert "chong gia mao" in result["reason"]


def test_legacy_web_contract_does_not_enable_mobile_registration_policy(client):
    client.dat_engine([replace(mat_co_kps(0.5), liveness=0.1)])
    assert client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()["ok"] is True
    response = client.post("/api/v1/ai/face/enroll", data={"resident_id": str(uuid.uuid4())},
                           files=[("images", anh_gia()) for _ in range(3)])
    assert response.status_code == 200
    assert response.json()["enrolled"] == 3


def test_mobile_policy_rejects_dark_and_blurred_input(client):
    client.dat_engine([replace(mat_co_kps(0.5), brightness=0.1)])
    result = client.post("/api/v1/ai/face/check", data={"strict_registration": "true"}, files={"image": anh_gia()}).json()
    assert result["ok"] is False
    assert "qua toi" in result["reason"]
    client.dat_engine([mat_co_kps(0.5)])
    _, image = cv2.imencode('.png', np.full((240, 320, 3), 128, dtype=np.uint8))
    result = client.post("/api/v1/ai/face/check", data={"strict_registration": "true"},
                         files={"image": ('blur.png', image.tobytes(), 'image/png')}).json()
    assert result["ok"] is False
    assert "bi mo" in result["reason"]


def test_mobile_policy_does_not_mix_multiple_peoples_vectors(client):
    import face_routes
    class MixedEngine:
        index = 0
        def detect(self, _bytes):
            result = replace(mat_co_kps(0.5), embedding=vector(self.index % 2))
            self.index += 1
            return [result]
    client._app.dependency_overrides[face_routes.get_engine] = lambda: MixedEngine()
    _, image = cv2.imencode('.png', np.random.default_rng(42).integers(0, 256, (240, 320, 3), dtype=np.uint8))
    resident = str(uuid.uuid4())
    response = client.post('/api/v1/ai/face/enroll', data={'resident_id': resident, 'strict_registration': 'true'},
                           files=[('images', ('image.png', image.tobytes(), 'image/png')) for _ in range(3)])
    assert response.status_code == 422
    assert 'khong cung mot nguoi' in response.json()['detail']
    assert kho.count(resident)[0] == 0


def test_enroll_tu_choi_anh_co_nhieu_mat(client):
    ma = str(uuid.uuid4())
    client.dat_engine([mat(0), mat(1)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia())])

    assert r.status_code == 422
    assert len(r.json()["rejected"]) == 1
    assert "nhieu mat" in r.json()["rejected"][0]["reason"]


def test_identify_tra_ve_moi_khuon_mat_trong_khung(client):
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])
    client.dat_engine([mat(0), mat(300)])     # mot nguoi quen, mot nguoi la

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    assert r.status_code == 200
    faces = r.json()["faces"]
    assert len(faces) == 2
    assert faces[0]["resident_id"] == ma
    assert faces[0]["similarity"] == pytest.approx(1.0, abs=1e-4)
    assert faces[1]["resident_id"] is None
    assert faces[0]["bbox"] == [10, 20, 100, 100]


def test_identify_nguoi_la_tra_similarity_that_khong_ep_ve_0(client):
    """Nguoi la duoi nguong san: resident_id null, nhung similarity van la gia tri
    THAT. Ep ve 0.0 se don moi nguoi la thanh mot cot tai 0 tren bieu do FAR/FRR."""
    kho.save(str(uuid.uuid4()), [(vector(0), 0.9)])
    client.dat_engine([DetectedFace(bbox=(10, 20, 100, 100), embedding=vector_cos(0.1),
                                    quality=0.9, liveness=0.95)])

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    face = r.json()["faces"][0]
    assert face["resident_id"] is None
    assert face["similarity"] == pytest.approx(0.1, abs=1e-4)


def test_identify_tren_nguong_san_thi_dien_resident_id(client):
    """Nguong san chi quyet dinh co dien resident_id: 0.25 thap hon han nguong
    quyet dinh 0.40 nhung van phai tra ve ai la nguoi gan nhat — tu choi hay khong
    la viec cua access-service."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])
    client.dat_engine([DetectedFace(bbox=(10, 20, 100, 100), embedding=vector_cos(0.25),
                                    quality=0.9, liveness=0.95)])

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    face = r.json()["faces"][0]
    assert face["resident_id"] == ma
    assert face["similarity"] == pytest.approx(0.25, abs=1e-4)


def test_identify_khung_khong_co_mat_tra_danh_sach_rong(client):
    client.dat_engine([])
    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    assert r.status_code == 200
    assert r.json()["faces"] == []


def test_identify_van_tra_liveness_de_ben_goi_tu_quyet(client):
    """ai-service KHONG tu choi vi liveness thap — no chi bao diem."""
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])
    client.dat_engine([mat(0, liveness=0.1)])

    r = client.post("/api/v1/ai/face/identify", files={"image": anh_gia()})

    faces = r.json()["faces"]
    assert faces[0]["liveness"] == pytest.approx(0.1)
    assert faces[0]["resident_id"] == ma       # van nhan dang, khong tu chan


def test_enroll_resident_id_khong_phai_uuid_tra_422(client):
    client.dat_engine([mat(0)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": "khong-phai-uuid-abc"},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", anh_gia("2.jpg")),
                           ("images", anh_gia("3.jpg"))])

    assert r.status_code == 422


def test_xoa_resident_id_khong_phai_uuid_tra_422(client):
    r = client.delete("/api/v1/ai/face/khong-phai-uuid-abc")

    assert r.status_code == 422


def test_dem_resident_id_khong_phai_uuid_tra_422(client):
    r = client.get("/api/v1/ai/face/khong-phai-uuid-abc")

    assert r.status_code == 422


def test_enroll_duoi_nguong_so_anh_tra_422(client):
    ma = str(uuid.uuid4())
    client.dat_engine([mat(0)])

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", anh_gia("2.jpg"))])

    assert r.status_code == 422
    assert "2" in r.json()["detail"]


def test_enroll_vuot_nguong_so_anh_tra_422_va_khong_goi_detect(client):
    ma = str(uuid.uuid4())

    class EngineDemSoLanGoi(EngineGia):
        """Dem so lan detect() duoc goi, de xac nhan nhanh vuot nguong chan
        TRUOC vong lap thay vi chay model roi moi tu choi."""

        def __init__(self):
            super().__init__([mat(0)])
            self.so_lan_goi = 0

        def detect(self, image_bytes: bytes):
            self.so_lan_goi += 1
            return super().detect(image_bytes)

    engine_gia = EngineDemSoLanGoi()
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine_gia

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", anh_gia("2.jpg")),
                           ("images", anh_gia("3.jpg")),
                           ("images", anh_gia("4.jpg")),
                           ("images", anh_gia("5.jpg")),
                           ("images", anh_gia("6.jpg"))])

    assert r.status_code == 422
    assert engine_gia.so_lan_goi == 0


def test_delete_xoa_het_va_get_bao_so_khong(client):
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9), (vector(1), 0.9)])

    r = client.delete(f"/api/v1/ai/face/{ma}")
    assert r.status_code == 200
    assert r.json()["deleted"] == 2

    r = client.get(f"/api/v1/ai/face/{ma}")
    assert r.json() == {"count": 0, "enrolled_at": None}


# --- Anh hong: phai la 422 (loi dau vao), khong duoc la 500 (ai-service chet) ---
# Dung FaceService THAT qua object.__new__ (khong nap model): detect() nem ValueError
# ngay o buoc cv2.imdecode, truoc khi cham toi model — dung loi ma route phai bat.

BYTES_RAC = b"day khong phai anh, chi la chuoi byte rac"


class EngineTheoNoiDung:
    """Moi anh tra ket qua rieng theo NOI DUNG bytes, de mot lan enroll tron duoc anh
    tot, anh kem, anh hong. BYTES_RAC di qua detect() that (nem loi anh hong that)."""

    def __init__(self, bang: dict[bytes, list[DetectedFace]] | None = None):
        self._bang = bang or {}
        self._that = object.__new__(FaceService)

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        if image_bytes == BYTES_RAC:
            return self._that.detect(image_bytes)
        return self._bang.get(image_bytes, [mat(0)])


def test_identify_anh_hong_tra_422_khong_phai_500(client):
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: object.__new__(FaceService)

    r = client.post("/api/v1/ai/face/identify",
                    files={"image": ("rac.jpg", io.BytesIO(BYTES_RAC), "image/jpeg")})

    assert r.status_code == 422


def test_identify_bytes_rong_tra_422(client):
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: object.__new__(FaceService)

    r = client.post("/api/v1/ai/face/identify",
                    files={"image": ("rong.jpg", io.BytesIO(b""), "image/jpeg")})

    assert r.status_code == 422


def test_enroll_anh_hong_bi_loai_kem_vi_tri_anh(client):
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: EngineTheoNoiDung()
    ma = str(uuid.uuid4())

    r = client.post("/api/v1/ai/face/enroll",
                    data={"resident_id": ma},
                    files=[("images", anh_gia("1.jpg")),
                           ("images", ("2.jpg", io.BytesIO(BYTES_RAC), "image/jpeg")),
                           ("images", anh_gia("3.jpg"))])

    assert r.status_code == 422                  # con 2 anh dat < 3
    assert r.json()["rejected"] == [
        {"index": 1, "reason": "khong doc duoc anh (file hong hoac rong)"}]
    assert kho.count(ma)[0] == 0


def test_identify_loi_noi_bo_cua_model_van_la_5xx_khong_bi_nuot_thanh_422():
    """Chi ANH HONG moi la 422. Mot ValueError tu ben trong model la loi cua dich vu:
    doi no thanh 422 se khien ben goi tuong khung hinh hong va bo qua bao dong."""
    import face_routes
    from main import app

    class EngineLoiNoiBo:
        def detect(self, image_bytes: bytes):
            raise ValueError("loi ben trong model")

    app.dependency_overrides[face_routes.get_engine] = lambda: EngineLoiNoiBo()
    try:
        with TestClient(app, raise_server_exceptions=False) as c:
            r = c.post("/api/v1/ai/face/identify", files={"image": anh_gia()})
    finally:
        app.dependency_overrides.clear()

    assert r.status_code == 500


# --- Cong chat luong va danh sach rejected cua enroll (spec muc 7.1) ---

def mat_q(chieu: int, quality: float) -> list[DetectedFace]:
    return [mat(chieu, quality=quality)]


def gui_anh(*noi_dung: bytes) -> list:
    return [("images", (f"{i}.jpg", io.BytesIO(b), "image/jpeg")) for i, b in enumerate(noi_dung)]


def dat_engine_theo_noi_dung(client, bang: dict[bytes, list[DetectedFace]]) -> None:
    import face_routes
    engine = EngineTheoNoiDung(bang)
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine


def test_enroll_anh_chat_luong_thap_bi_loai_kem_diem(client):
    ma = str(uuid.uuid4())
    dat_engine_theo_noi_dung(client, {
        b"tot-1": mat_q(0, 0.9),
        b"tot-2": mat_q(0, 0.7),
        b"kem": mat_q(0, 0.3),
        b"vua-nguong": mat_q(0, 0.5),         # dung bang nguong -> duoc nhan
    })

    r = client.post("/api/v1/ai/face/enroll", data={"resident_id": ma},
                    files=gui_anh(b"tot-1", b"tot-2", b"kem", b"vua-nguong"))

    assert r.status_code == 200
    body = r.json()
    assert body["enrolled"] == 3
    assert len(body["rejected"]) == 1
    assert body["rejected"][0]["index"] == 2
    assert "0.3" in body["rejected"][0]["reason"]
    assert "0.5" in body["rejected"][0]["reason"]
    assert body["quality_avg"] == pytest.approx((0.9 + 0.7 + 0.5) / 3, abs=1e-4)
    assert kho.count(ma)[0] == 3


def test_enroll_du_3_anh_tot_trong_5_van_dang_ky_duoc(client):
    """KHONG dung o anh loi dau tien: anh loi o giua van de cac anh sau duoc cham."""
    ma = str(uuid.uuid4())
    dat_engine_theo_noi_dung(client, {
        b"tot-a": mat_q(0, 0.9),
        b"khong-mat": [],
        b"tot-b": mat_q(0, 0.8),
        b"tot-c": mat_q(0, 0.7),
    })

    r = client.post("/api/v1/ai/face/enroll", data={"resident_id": ma},
                    files=gui_anh(b"tot-a", b"khong-mat", b"tot-b", BYTES_RAC, b"tot-c"))

    assert r.status_code == 200
    body = r.json()
    assert body["enrolled"] == 3
    assert body["rejected"] == [
        {"index": 1, "reason": "khong thay mat nguoi trong anh"},
        {"index": 3, "reason": "khong doc duoc anh (file hong hoac rong)"},
    ]
    assert kho.count(ma)[0] == 3


def test_enroll_duoi_3_anh_tot_tra_422_va_giu_nguyen_dang_ky_cu(client):
    """Diem quan trong nhat cua cong chat luong: save() THAY THE toan bo, nen mot lan
    dang ky kem ma van goi save() se xoa mat lan dang ky tot truoc do."""
    ma = str(uuid.uuid4())
    dat_engine_theo_noi_dung(client, {b"tot": mat_q(0, 0.9)})
    r = client.post("/api/v1/ai/face/enroll", data={"resident_id": ma},
                    files=gui_anh(b"tot", b"tot", b"tot"))
    assert r.status_code == 200
    truoc = kho.count(ma)
    assert truoc[0] == 3

    # Lan dang ky kem: 2 anh tot cua mot khuon mat KHAC (truc 7), 3 anh chat luong thap.
    dat_engine_theo_noi_dung(client, {
        b"moi-tot": mat_q(7, 0.9),
        b"moi-kem": mat_q(7, 0.2),
    })
    r = client.post("/api/v1/ai/face/enroll", data={"resident_id": ma},
                    files=gui_anh(b"moi-tot", b"moi-kem", b"moi-tot", b"moi-kem", b"moi-kem"))

    assert r.status_code == 422
    body = r.json()
    assert body["enrolled"] == 0
    assert [muc["index"] for muc in body["rejected"]] == [1, 3, 4]
    assert all("chat luong" in muc["reason"] for muc in body["rejected"])

    assert kho.count(ma) == truoc                       # so vector va thoi diem khong doi
    khop = kho.identify(vector(0))
    assert khop.resident_id == ma
    assert khop.similarity == pytest.approx(1.0, abs=1e-4)
    assert kho.identify(vector(7)).similarity == pytest.approx(0.0, abs=1e-4)   # vector moi khong lot vao


# --- Dong thoi: nap model mot lan, khong chan event loop, khong chay detect() chong ---
# Cac engine gia duoi day thay THOI GIAN cua model that (nap cham, detect cham) de do
# hanh vi dong thoi ma khong phai nap model that.


class EngineNapCham:
    """Thay FaceService trong face_routes: __init__ cham nhu nap model that, dem so lan dung."""

    so_lan_dung = 0
    _khoa_dem = threading.Lock()

    def __init__(self):
        with EngineNapCham._khoa_dem:
            EngineNapCham.so_lan_dung += 1
        time.sleep(0.5)

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        return []


def test_nhieu_request_luc_model_dang_nap_chi_dung_dung_mot_face_service(monkeypatch):
    """Khong co khoa nap, moi request den trong 0.5 giay nap deu thay _engine is None va
    tu dung FaceService rieng (model that: +826 MB RSS moi cai)."""
    import face_routes
    from main import app

    monkeypatch.setattr(face_routes, "_engine", None)
    monkeypatch.setattr(face_routes, "FaceService", EngineNapCham)
    monkeypatch.setattr(EngineNapCham, "so_lan_dung", 0)
    app.dependency_overrides.clear()                    # dung get_engine THAT

    with TestClient(app) as c, ThreadPoolExecutor(max_workers=6) as pool:
        ket_qua = list(pool.map(
            lambda _: c.post("/api/v1/ai/face/identify", files={"image": anh_gia()}),
            range(6)))

    assert [r.status_code for r in ket_qua] == [200] * 6
    assert EngineNapCham.so_lan_dung == 1


class EngineDetectCham:
    """detect() cham 1 giay; bao hieu luc bat dau va dem so lenh detect() chay chong nhau."""

    def __init__(self, thoi_gian: float = 1.0):
        self.thoi_gian = thoi_gian
        self.da_bat_dau = threading.Event()
        self._khoa = threading.Lock()
        self.dang_chay = 0
        self.chong_nhau_toi_da = 0

    def detect(self, image_bytes: bytes) -> list[DetectedFace]:
        with self._khoa:
            self.dang_chay += 1
            self.chong_nhau_toi_da = max(self.chong_nhau_toi_da, self.dang_chay)
        self.da_bat_dau.set()
        time.sleep(self.thoi_gian)
        with self._khoa:
            self.dang_chay -= 1
        return []


def test_identify_dang_chay_khong_chan_health(client):
    """detect() goi thang trong async def se chan event loop: /health (va OCR) phai cho
    het khung hinh dang xu ly moi duoc tra loi."""
    engine = EngineDetectCham(thoi_gian=1.0)
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine

    with ThreadPoolExecutor(max_workers=1) as pool:
        identify = pool.submit(client.post, "/api/v1/ai/face/identify", files={"image": anh_gia()})
        assert engine.da_bat_dau.wait(timeout=5)

        bat_dau = time.monotonic()
        r = client.get("/health")
        thoi_gian_health = time.monotonic() - bat_dau
        identify_van_dang_chay = not identify.done()

        assert identify.result().status_code == 200

    assert r.status_code == 200
    assert identify_van_dang_chay, "identify phai con dang chay khi /health tra ve"
    assert thoi_gian_health < 0.5, f"/health mat {thoi_gian_health:.2f}s — event loop bi chan"


def test_enroll_dang_chay_khong_chan_health(client):
    """Cung khuon voi test_identify_dang_chay_khong_chan_health, nhung cho enroll:
    detect() trong enroll cung phai chay qua run_in_threadpool, khong duoc goi thang
    trong async def. enroll xu ly toi 5 anh (~123ms/anh voi model that) nen hoan
    nguyen mutation nay se chan event loop lau hon nhieu so voi identify (1 anh)."""
    engine = EngineDetectCham(thoi_gian=1.0)
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine

    with ThreadPoolExecutor(max_workers=1) as pool:
        enroll = pool.submit(
            client.post, "/api/v1/ai/face/enroll",
            data={"resident_id": str(uuid.uuid4())},
            files=[("images", anh_gia("1.jpg"))])
        assert engine.da_bat_dau.wait(timeout=5)

        bat_dau = time.monotonic()
        r = client.get("/health")
        thoi_gian_health = time.monotonic() - bat_dau
        enroll_van_dang_chay = not enroll.done()

        # 1 anh, khong tim thay mat (EngineDetectCham.detect() tra []) -> 422, nhung
        # ket qua HTTP khong quan trong o day: chi can cho request chay xong.
        assert enroll.result().status_code == 422

    assert r.status_code == 200
    assert enroll_van_dang_chay, "enroll phai con dang chay khi /health tra ve"
    assert thoi_gian_health < 0.5, f"/health mat {thoi_gian_health:.2f}s — event loop bi chan"


def test_enroll_luu_kho_save_khong_chan_health(client, monkeypatch):
    """kho.save() trong enroll cung chay qua run_in_threadpool (xem face_routes.py).
    Doi ve goi thang se chan event loop trong luc ghi Postgres — gia lap bang mot
    save() cham (threading.Event bao hieu luc bat dau) thay vi phu thuoc do tre
    thuc cua DB, giong cach EngineDetectCham gia lap detect() cham o tren."""
    da_bat_dau = threading.Event()

    def save_cham(resident_id, vectors):
        da_bat_dau.set()
        time.sleep(1.0)
        return len(vectors)

    import face_repository
    monkeypatch.setattr(face_repository, "save", save_cham)
    client.dat_engine([mat(0)])       # detect() nhanh, moi anh mot mat chat luong 0.9

    with ThreadPoolExecutor(max_workers=1) as pool:
        enroll = pool.submit(
            client.post, "/api/v1/ai/face/enroll",
            data={"resident_id": str(uuid.uuid4())},
            files=[("images", anh_gia("1.jpg")),
                   ("images", anh_gia("2.jpg")),
                   ("images", anh_gia("3.jpg"))])
        assert da_bat_dau.wait(timeout=5)

        bat_dau = time.monotonic()
        r = client.get("/health")
        thoi_gian_health = time.monotonic() - bat_dau
        enroll_van_dang_chay = not enroll.done()

        assert enroll.result().status_code == 200

    assert r.status_code == 200
    assert enroll_van_dang_chay, "enroll phai con dang chay khi /health tra ve"
    assert thoi_gian_health < 0.5, f"/health mat {thoi_gian_health:.2f}s — event loop bi chan"


def test_identify_kho_identify_khong_chan_health(client, monkeypatch):
    """kho.identify() trong identify() cung chay qua run_in_threadpool. Doi ve goi
    thang se chan event loop trong luc truy van Postgres — gia lap bang identify()
    cham thay vi phu thuoc do tre thuc cua DB."""
    da_bat_dau = threading.Event()

    def identify_cham(embedding):
        da_bat_dau.set()
        time.sleep(1.0)
        return None

    import face_repository
    monkeypatch.setattr(face_repository, "identify", identify_cham)
    client.dat_engine([mat(0)])

    with ThreadPoolExecutor(max_workers=1) as pool:
        identify = pool.submit(client.post, "/api/v1/ai/face/identify", files={"image": anh_gia()})
        assert da_bat_dau.wait(timeout=5)

        bat_dau = time.monotonic()
        r = client.get("/health")
        thoi_gian_health = time.monotonic() - bat_dau
        identify_van_dang_chay = not identify.done()

        assert identify.result().status_code == 200

    assert r.status_code == 200
    assert identify_van_dang_chay, "identify phai con dang chay khi /health tra ve"
    assert thoi_gian_health < 0.5, f"/health mat {thoi_gian_health:.2f}s — event loop bi chan"


def test_cac_lenh_detect_khong_chay_chong_nhau(client):
    """Khoa suy luan toan cuc: 4 khung hinh den cung luc van chi mot detect() chay mot luc."""
    engine = EngineDetectCham(thoi_gian=0.2)
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine

    with ThreadPoolExecutor(max_workers=4) as pool:
        ket_qua = list(pool.map(
            lambda _: client.post("/api/v1/ai/face/identify", files={"image": anh_gia()}),
            range(4)))

    assert [r.status_code for r in ket_qua] == [200] * 4
    assert engine.chong_nhau_toi_da == 1


@pytest.mark.parametrize("gia_tri, so_lan_dung", [("1", 1), (None, 0)])
def test_face_preload_quyet_dinh_nap_model_luc_khoi_dong(monkeypatch, gia_tri, so_lan_dung):
    """FACE_PRELOAD=1: lifespan nap model TRUOC request dau tien. Mac dinh: khong nap,
    de test route khong phai keo model that vao."""
    import face_routes
    from main import app

    if gia_tri is None:
        monkeypatch.delenv("FACE_PRELOAD", raising=False)
    else:
        monkeypatch.setenv("FACE_PRELOAD", gia_tri)
    monkeypatch.setattr(face_routes, "_engine", None)
    monkeypatch.setattr(face_routes, "FaceService", EngineNapCham)
    monkeypatch.setattr(EngineNapCham, "so_lan_dung", 0)

    with TestClient(app):
        # Chua gui request nao: chi lifespan co the da dung engine.
        assert EngineNapCham.so_lan_dung == so_lan_dung


# --- /check: cham chat luong MOT anh cho man hinh dang ky (spec muc 7.1) ---
# Endpoint nay LUON tra 200 va KHONG dung `angle` de quyet dinh `ok`: xem docstring
# cua face_routes.check.

FIXTURES = Path(__file__).parent / "fixtures"


def anh_that(ten: str) -> bytes:
    duong_dan = FIXTURES / ten
    if not duong_dan.exists():
        pytest.skip(f"Thieu anh mau {ten} — xem tests/fixtures/README.md")
    return duong_dan.read_bytes()


def mat_co_kps(t: float, quality: float = 0.9, brightness: float = 0.5) -> DetectedFace:
    """Mot khuon mat gia voi mui dat o vi tri `t` giua hai mat, theo TOA DO ANH.

    Hai mat cach nhau 100 px nen mui_x = 100 + 100*t: dat t vao la biet ngay yaw phai
    ra dung bang t. Nho vay test doc duoc chieu (t lon = quay TRAI) ma khong can model."""
    mat_trai_anh_x, mat_phai_anh_x = 100.0, 200.0
    mui_x = mat_trai_anh_x + t * (mat_phai_anh_x - mat_trai_anh_x)
    kps = ((mat_trai_anh_x, 50.0), (mat_phai_anh_x, 50.0), (mui_x, 90.0),
           (120.0, 130.0), (180.0, 130.0))
    return DetectedFace(bbox=(10, 20, 100, 100), embedding=vector(0),
                        quality=quality, liveness=0.95, kps=kps, brightness=brightness)


@pytest.mark.parametrize("noi_dung", [b"", BYTES_RAC])
def test_check_anh_hong_van_tra_200_chu_khong_phai_4xx(client, noi_dung):
    """Khac identify (422): /check la man hinh huong dan chup, moi loi DAU VAO deu
    phai ve mot hinh dang JSON de giao dien chi doc `reason`."""
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: object.__new__(FaceService)

    r = client.post("/api/v1/ai/face/check",
                    files={"image": ("x.jpg", io.BytesIO(noi_dung), "image/jpeg")})

    assert r.status_code == 200
    assert r.json() == {"ok": False, "reason": "khong doc duoc anh (file hong hoac rong)",
                        "faces": 0, "yaw": None, "angle": None,
                        "brightness": None, "quality": None}


def test_check_khong_thay_mat_tra_cac_so_do_null(client):
    client.dat_engine([])

    r = client.post("/api/v1/ai/face/check", files={"image": anh_gia()})

    assert r.status_code == 200
    assert r.json() == {"ok": False, "reason": "khong thay mat nguoi trong anh",
                        "faces": 0, "yaw": None, "angle": None,
                        "brightness": None, "quality": None}


def test_check_nhieu_mat_bi_tu_choi_nhung_van_tra_so_do(client):
    """Nhieu mat thi ok=false, nhung so do cua mat dau tien van phai ra: giao dien co
    cai de hien, va so lieu van vao duoc du lieu hieu chinh nguong."""
    client.dat_engine([mat_co_kps(0.7), mat_co_kps(0.5)])

    body = client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()

    assert body["ok"] is False
    assert body["reason"] == "co nhieu hon mot khuon mat trong anh"
    assert body["faces"] == 2
    assert body["yaw"] == pytest.approx(0.7, abs=1e-4)
    assert body["angle"] == "TRAI"


def test_check_chat_luong_thap_dung_NGUYEN_VAN_cau_cua_enroll(client):
    """Cung mot cong chat luong thi nguoi dung phai doc duoc cung mot cau — khong the
    enroll noi mot kieu con man hinh huong dan noi mot kieu khac."""
    import face_routes
    client.dat_engine([mat_co_kps(0.5, quality=0.3)])

    body = client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()

    assert body["ok"] is False
    assert body["reason"] == (f"chat luong 0.3 duoi nguong "
                              f"{face_routes.NGUONG_CHAT_LUONG_DANG_KY}, chup gan va du sang hon")
    assert body["quality"] == pytest.approx(0.3, abs=1e-4)


def test_check_anh_qua_toi_bi_tu_choi(client):
    client.dat_engine([mat_co_kps(0.5, quality=0.9, brightness=0.1)])

    body = client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()

    assert body["ok"] is False
    assert body["reason"] == "anh qua toi, can chup o cho du sang hon"
    assert body["brightness"] == pytest.approx(0.1, abs=1e-4)


@pytest.mark.parametrize("t, goc", [
    (0.50, "GIUA"),
    (0.45, "GIUA"),              # dung bang GIUA_MIN
    (0.55, "GIUA"),              # dung bang GIUA_MAX
    (0.62, "TRAI"),              # dung bang TRAI_MIN
    (0.80, "TRAI"),
    (0.38, "PHAI"),              # dung bang PHAI_MAX
    (0.20, "PHAI"),
    (0.58, "CHUA_DU"),           # da quay sang trai nhung chua du
    (0.41, "CHUA_DU"),           # da quay sang phai nhung chua du
])
def test_check_phan_loai_goc_va_chieu_trai_phai(client, t, goc):
    """KHOA CHIEU: t lon (mui lech ve phia mat ben PHAI trong anh) = nguoi dung quay
    sang TRAI cua ho. Dao cong thuc yaw se dao het bang nay."""
    client.dat_engine([mat_co_kps(t)])

    body = client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()

    assert body["yaw"] == pytest.approx(t, abs=1e-4)
    assert body["angle"] == goc


@pytest.mark.parametrize("t", [0.20, 0.50, 0.80])
def test_check_goc_khong_anh_huong_ok(client, t):
    """Nguyen tac muc 2: ai-service khong quyet dinh. Anh du sang, du ro thi ok=true
    du dang quay ve dau — giao dien tu doi chieu `angle` voi buoc dang huong dan."""
    client.dat_engine([mat_co_kps(t, quality=0.9, brightness=0.5)])

    body = client.post("/api/v1/ai/face/check", files={"image": anh_gia()}).json()

    assert body["ok"] is True
    assert body["reason"] is None
    assert body["angle"] in {"TRAI", "PHAI", "GIUA", "CHUA_DU"}


def test_check_hai_mat_trung_hoanh_do_tra_yaw_null_khong_no(client):
    """Mau cua cong thuc yaw = 0 (mat nhin nghieng gan 90 do, landmark hong): phai ra
    yaw/angle null, khong duoc ZeroDivisionError thanh 500."""
    kps = ((150.0, 50.0), (150.0, 50.0), (150.0, 90.0), (120.0, 130.0), (180.0, 130.0))
    client.dat_engine([DetectedFace(bbox=(10, 20, 100, 100), embedding=vector(0),
                                    quality=0.9, liveness=0.95, kps=kps, brightness=0.5)])

    r = client.post("/api/v1/ai/face/check", files={"image": anh_gia()})

    assert r.status_code == 200
    body = r.json()
    assert body["yaw"] is None
    assert body["angle"] is None
    assert body["ok"] is True                # yaw khong do duoc khong lam anh thanh kem


def test_check_dang_chay_khong_chan_health(client):
    """Giong identify/enroll: detect() cua /check cung phai chay qua run_in_threadpool."""
    engine = EngineDetectCham(thoi_gian=1.0)
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine

    with ThreadPoolExecutor(max_workers=1) as pool:
        check = pool.submit(client.post, "/api/v1/ai/face/check", files={"image": anh_gia()})
        assert engine.da_bat_dau.wait(timeout=5)

        bat_dau = time.monotonic()
        r = client.get("/health")
        thoi_gian_health = time.monotonic() - bat_dau
        check_van_dang_chay = not check.done()

        assert check.result().status_code == 200

    assert r.status_code == 200
    assert check_van_dang_chay, "check phai con dang chay khi /health tra ve"
    assert thoi_gian_health < 0.5, f"/health mat {thoi_gian_health:.2f}s — event loop bi chan"


# --- /check tren MODEL THAT va anh mau that ---


@pytest.fixture(scope="module")
def engine_that():
    # Nap model that mot lan cho ca module. Moi test dung fixture nay PHAI co
    # @pytest.mark.can_model, neu khong may thieu models/anti_spoof.onnx se ERROR.
    from face_service import FaceService as FaceServiceThat
    return FaceServiceThat()


def dat_engine_that(client, engine_that) -> None:
    import face_routes
    client._app.dependency_overrides[face_routes.get_engine] = lambda: engine_that


@pytest.mark.can_model
def test_check_anh_xam_dong_mau_khong_co_mat(client, engine_that):
    """Anh xam dong mau: du sang nhung khong co mat nao — model that phai tra faces=0."""
    dat_engine_that(client, engine_that)
    xam = np.full((480, 640, 3), 128, dtype=np.uint8)
    ok, buf = cv2.imencode(".jpg", xam)
    assert ok

    body = client.post("/api/v1/ai/face/check",
                       files={"image": ("xam.jpg", io.BytesIO(buf.tobytes()), "image/jpeg")}).json()

    assert body["faces"] == 0
    assert body["ok"] is False
    assert body["reason"] == "khong thay mat nguoi trong anh"
    assert body["yaw"] is None and body["brightness"] is None


@pytest.mark.can_model
@pytest.mark.parametrize("ten, yaw_mong_doi", [
    ("nguoi_a_1.jpg", 0.4901),        # nhin thang
    ("nguoi_a_2.jpg", 0.5636),        # nghieng sang TRAI cua nguoi chup
])
def test_check_anh_mau_that_tra_dung_yaw_va_do_sang(client, engine_that, ten, yaw_mong_doi):
    """So do THAT tren hai anh mau. Bien do 0.01 la co chu y: dao cong thuc yaw bien
    0.4901 thanh 0.5099 (lech 0.0198) — bien rong hon se nuot mat loi dao chieu."""
    dat_engine_that(client, engine_that)

    body = client.post("/api/v1/ai/face/check",
                       files={"image": (ten, io.BytesIO(anh_that(ten)), "image/jpeg")}).json()

    assert body["faces"] == 1
    assert body["yaw"] == pytest.approx(yaw_mong_doi, abs=0.01)
    assert body["brightness"] > 0
    assert body["quality"] > 0


@pytest.mark.can_model
def test_check_anh_nghieng_trai_co_yaw_lon_hon_anh_nhin_thang(client, engine_that):
    """KHOA CHIEU tren anh THAT, khong phu thuoc gia tri tuyet doi: nguoi_a_2 nghieng
    sang TRAI cua nguoi chup nen yaw phai LON HON nguoi_a_1 (nhin thang). Dao cong
    thuc yaw se lat bat dang thuc nay."""
    dat_engine_that(client, engine_that)

    def do_yaw(ten: str) -> float:
        return client.post("/api/v1/ai/face/check",
                           files={"image": (ten, io.BytesIO(anh_that(ten)), "image/jpeg")}
                           ).json()["yaw"]

    assert do_yaw("nguoi_a_2.jpg") > do_yaw("nguoi_a_1.jpg")


# --- nhan_dang_anh: ham nhan dang dung chung cho /identify va CameraWorker ---

def test_nhan_dang_anh_tra_dung_hinh_dang_cua_identify():
    import face_routes
    ma = str(uuid.uuid4())
    kho.save(ma, [(vector(0), 0.9)])

    faces = face_routes.nhan_dang_anh(EngineGia([mat(0), mat(7)]), b"x")

    assert faces[0] == {"bbox": [10, 20, 100, 100], "resident_id": ma, "similarity": 1.0,
                        "liveness": 0.95, "quality": 0.9}
    assert faces[1]["resident_id"] is None       # duoi NGUONG_SAN


def test_nhan_dang_anh_di_qua_khoa_suy_luan_dung_chung():
    """CameraWorker goi ham nay tu luong rieng: no PHAI cho chung khoa voi route HTTP,
    vi engine InsightFace khong an toan da luong."""
    import face_routes
    xong = threading.Event()

    def chay():
        face_routes.nhan_dang_anh(EngineGia([]), b"x")
        xong.set()

    with face_routes._khoa_suy_luan:
        threading.Thread(target=chay, daemon=True).start()
        assert not xong.wait(timeout=0.3), "nhan_dang_anh chay khi khoa dang bi giu"
    assert xong.wait(timeout=2)


def test_nhan_dang_anh_anh_hong_nem_anh_khong_doc_duoc():
    import face_routes
    from face_service import AnhKhongDocDuoc

    with pytest.raises(AnhKhongDocDuoc):
        face_routes.nhan_dang_anh(object.__new__(FaceService), b"")
