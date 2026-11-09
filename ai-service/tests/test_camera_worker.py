"""Test CameraWorker / CameraManager: KHONG mo RTSP that, KHONG mang that.

VideoCapture, dong ho, ham cho, Kafka va HTTP deu la ban gia; ham nhan dang la ham
gia nhan bytes JPEG. Test kiem LUONG DIEU KHIEN (lay khung moi nhat, loc chuyen
dong, backoff, bao ket noi, hinh dang payload C3) chu khong kiem chat luong nhan dang.
"""
import json
import re
import threading

import cv2
import httpx
import numpy as np
from fastapi.testclient import TestClient

import camera_worker as cw


class DongHo:
    def __init__(self):
        self.t = 0.0

    def __call__(self):
        return self.t


def khung(gia_tri: int) -> np.ndarray:
    """Khung 120x160 mot mau — mau khac nhau = co chuyen dong."""
    return np.full((120, 160, 3), gia_tri, dtype=np.uint8)


def gia_tri_khung(jpeg: bytes) -> int:
    anh = cv2.imdecode(np.frombuffer(jpeg, np.uint8), cv2.IMREAD_GRAYSCALE)
    return int(round(float(anh.mean())))


class CaptureGia:
    """grab() lay khung ke tiep va day dong ho len `buoc` giay; het khung = mat luong."""

    def __init__(self, cac_khung, dong_ho, buoc=0.125, mo_duoc=True):
        self.cac_khung = cac_khung
        self.dong_ho = dong_ho
        self.buoc = buoc
        self.mo_duoc = mo_duoc
        self.i = 0
        self.da_tha = False
        self.thuoc_tinh = {}

    def isOpened(self):
        return self.mo_duoc

    def set(self, prop, val):
        self.thuoc_tinh[prop] = val
        return True

    def grab(self):
        if self.i >= len(self.cac_khung):
            return False
        self.dong_ho.t += self.buoc
        self.i += 1
        return True

    def retrieve(self):
        return True, self.cac_khung[self.i - 1]

    def release(self):
        self.da_tha = True


class Ban:
    """Gom cac ban gia quanh mot CameraWorker. Worker chay DONG BO (goi run()) va
    dung lai sau `so_lan_cho_toi_da` lan cho backoff."""

    def __init__(self, cac_capture, faces=None, so_lan_cho_toi_da=1, **kw):
        self.dong_ho = DongHo()
        self.cac_capture = list(cac_capture)
        self.faces = faces if faces is not None else []
        self.anh_da_nhan_dang: list[int] = []
        self.da_phat: list[tuple[str, dict]] = []
        self.bao_cao: list[tuple[str, bool, str | None]] = []
        self.lan_cho: list[float] = []
        self.so_lan_cho_toi_da = so_lan_cho_toi_da
        self.worker = cw.CameraWorker(
            "cam-1", "rtsp://u:p@cam/stream2",
            nhan_dang=self._nhan_dang, phat=self._phat, bao_ket_noi=self._bao,
            mo_capture=self._mo, dong_ho=self.dong_ho, cho=self._cho, **kw)

    def _mo(self, url):
        self.url_da_mo = url
        if not self.cac_capture:
            return CaptureGia([], self.dong_ho, mo_duoc=False)
        cap = self.cac_capture.pop(0)
        cap.dong_ho = self.dong_ho
        return cap

    def _nhan_dang(self, jpeg: bytes):
        self.anh_da_nhan_dang.append(gia_tri_khung(jpeg))
        return self.faces

    def _phat(self, key, payload):
        self.da_phat.append((key, payload))

    def _bao(self, camera_id, online, last_frame_at):
        self.bao_cao.append((camera_id, online, last_frame_at))

    def _cho(self, giay):
        self.lan_cho.append(giay)
        if len(self.lan_cho) >= self.so_lan_cho_toi_da:
            self.worker.dung()

    def chay(self):
        self.worker.run()
        return self


MAT = {"bbox": [1.0, 2.0, 3.0, 4.0], "resident_id": "r-1", "similarity": 0.82,
       "liveness": 0.91, "quality": 0.7}


def test_worker_doc_qua_go2rtc_khi_co_doc_tu_nhung_giu_url_camera_de_so_sanh():
    ban = Ban([], doc_tu="rtsp://go2rtc:8554/cam-1").chay()

    assert ban.url_da_mo == "rtsp://go2rtc:8554/cam-1"
    assert ban.worker.rtsp_url == "rtsp://u:p@cam/stream2"


def test_worker_khong_co_doc_tu_thi_noi_thang_camera():
    ban = Ban([]).chay()

    assert ban.url_da_mo == "rtsp://u:p@cam/stream2"


def test_worker_chi_xu_ly_khung_moi_nhat_theo_fps():
    # Khung moi 0.125s, fps=2 -> chi retrieve moi 0.5s: khung so 0, 4, 8 (dem tu 0).
    cac_khung = [khung(10 * i) for i in range(12)]
    ban = Ban([CaptureGia(cac_khung, None)]).chay()

    assert ban.anh_da_nhan_dang == [0, 40, 80]


def test_worker_dat_bo_dem_capture_bang_1():
    cap = CaptureGia([khung(0)], None)
    Ban([cap]).chay()

    assert cap.thuoc_tinh.get(cv2.CAP_PROP_BUFFERSIZE) == 1
    assert cap.da_tha


def test_worker_khong_phat_khi_khong_co_mat():
    ban = Ban([CaptureGia([khung(10 * i) for i in range(8)], None)], faces=[]).chay()

    assert ban.anh_da_nhan_dang          # co nhan dang
    assert ban.da_phat == []             # nhung khong publish


def test_payload_dung_khoa_c3_khong_co_vector_hay_anh():
    ban = Ban([CaptureGia([khung(50)], None)], faces=[MAT]).chay()

    assert len(ban.da_phat) == 1
    key, payload = ban.da_phat[0]
    assert key == "cam-1"
    assert set(payload) == {"cameraId", "frameTs", "faces"}
    assert payload["cameraId"] == "cam-1"
    assert re.fullmatch(r"\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z", payload["frameTs"])
    assert payload["faces"] == [{"bbox": [1.0, 2.0, 3.0, 4.0], "residentId": "r-1",
                                 "similarity": 0.82, "liveness": 0.91}]
    # Phai tuan tu hoa duoc thanh JSON (gui len Kafka).
    json.dumps(payload)


def test_loc_chuyen_dong_bo_khung_dung_yen_nhung_van_xu_ly_moi_2_giay():
    # 32 khung giong het, 0.125s/khung = 4 giay: retrieve 8 lan, nhung chi xu ly
    # khung dau tien va khung sau 2 giay.
    ban = Ban([CaptureGia([khung(100)] * 32, None)]).chay()

    assert ban.anh_da_nhan_dang == [100, 100]


def test_loc_chuyen_dong_cho_qua_khung_khac_biet():
    cac_khung = [khung(100)] * 4 + [khung(200)] * 4
    ban = Ban([CaptureGia(cac_khung, None)]).chay()

    assert ban.anh_da_nhan_dang == [100, 200]


def test_backoff_khi_capture_hong_va_bao_offline_mot_lan():
    ban = Ban([], so_lan_cho_toi_da=6).chay()       # moi lan mo deu hong

    assert ban.lan_cho == [1, 2, 5, 10, 10, 10]
    assert ban.bao_cao == [("cam-1", False, None)]


def test_co_khung_lai_thi_bao_online_va_dat_lai_backoff():
    ban = Ban([CaptureGia([], None, mo_duoc=False),
               CaptureGia([khung(10), khung(20)], None)],
              so_lan_cho_toi_da=2).chay()

    assert ban.lan_cho == [1, 1]
    assert [b[1] for b in ban.bao_cao] == [False, True, False]
    assert ban.bao_cao[1][2] is not None             # online kem lastFrameAt


def test_dang_online_bao_lai_toi_da_moi_60_giay():
    # 15 khung, 10s/khung: online o t=10, bao lai o t=70, t=130; het khung -> offline.
    ban = Ban([CaptureGia([khung(i) for i in range(15)], None, buoc=10.0)]).chay()

    assert [b[1] for b in ban.bao_cao] == [True, True, True, False]


def test_nhan_dang_loi_khong_giet_worker():
    ban = Ban([CaptureGia([khung(0), khung(0), khung(0), khung(0), khung(90)], None)])

    def hong(_):
        raise RuntimeError("model hong")

    ban.worker._nhan_dang = hong
    ban.chay()                                        # khong nem

    assert ban.lan_cho == [1]                         # di tiep toi het luong roi backoff


# --- CameraManager ---

class WorkerGia:
    def __init__(self, cam):
        self.cam = cam
        self.rtsp_url = cam["rtspUrl"]
        self.da_chay = False
        self.da_dung = False

    def start(self):
        self.da_chay = True

    def dung(self):
        self.da_dung = True

    def join(self, timeout=None):
        pass


class Go2rtcGia:
    def __init__(self, hong=False):
        self.goi: list[tuple] = []
        self.hong = hong

    def dang_ky(self, ten, src):
        self.goi.append(("dang_ky", ten, src))
        if self.hong:
            raise httpx.ConnectError("go2rtc tat")

    def xoa(self, ten):
        self.goi.append(("xoa", ten))


def cam(id_, url="rtsp://a/1"):
    return {"id": id_, "rtspUrl": url, "gate": "SANH_A", "direction": "IN"}


def tao_manager(danh_sach, go2rtc=None):
    tao = []

    def tao_worker(c):
        w = WorkerGia(c)
        tao.append(w)
        return w

    def lay():
        gia_tri = danh_sach[0]
        if isinstance(gia_tri, Exception):
            raise gia_tri
        return gia_tri

    m = cw.CameraManager(lay_danh_sach=lay, tao_worker=tao_worker, go2rtc=go2rtc)
    return m, tao


def test_manager_them_doi_xoa_worker_theo_danh_sach():
    ds = [[cam("a"), cam("b")]]
    g = Go2rtcGia()
    m, tao = tao_manager(ds, g)

    m.dong_bo()
    assert set(m.workers) == {"a", "b"} and all(w.da_chay for w in tao)
    assert ("dang_ky", "a", "rtsp://a/1") in g.goi

    # Doi URL camera a, xoa camera b.
    ds[0] = [cam("a", "rtsp://a/2")]
    m.dong_bo()
    cu_a, cu_b, moi_a = tao[0], tao[1], tao[2]
    assert cu_a.da_dung and cu_b.da_dung
    assert moi_a.rtsp_url == "rtsp://a/2" and moi_a.da_chay
    assert set(m.workers) == {"a"} and m.workers["a"] is moi_a
    assert ("dang_ky", "a", "rtsp://a/2") in g.goi
    assert ("xoa", "b") in g.goi


def test_manager_khong_tao_lai_worker_khi_danh_sach_khong_doi():
    ds = [[cam("a")]]
    m, tao = tao_manager(ds, Go2rtcGia())
    m.dong_bo()
    m.dong_bo()

    assert len(tao) == 1


def test_manager_loi_mang_giu_nguyen_worker():
    ds = [[cam("a")]]
    m, tao = tao_manager(ds)
    m.dong_bo()

    ds[0] = httpx.ConnectError("access-service tat")
    m.dong_bo()                                         # khong nem

    assert set(m.workers) == {"a"} and not tao[0].da_dung


def test_manager_dang_ky_lai_go2rtc_khi_lan_truoc_loi():
    ds = [[cam("a")]]
    g = Go2rtcGia(hong=True)
    m, _ = tao_manager(ds, g)
    m.dong_bo()
    g.hong = False
    m.dong_bo()
    m.dong_bo()

    assert [x for x in g.goi if x[0] == "dang_ky"] == [("dang_ky", "a", "rtsp://a/1")] * 2


def test_manager_dung_het_worker():
    ds = [[cam("a"), cam("b")]]
    m, tao = tao_manager(ds)
    m.dong_bo()
    m.stop()

    assert all(w.da_dung for w in tao)


def test_manager_chay_nen_va_dung_sach():
    ds = [[cam("a")]]
    m, tao = tao_manager(ds)
    m.chu_ky_giay = 0.05
    m.start()
    try:
        for _ in range(100):
            if tao:
                break
            threading.Event().wait(0.01)
    finally:
        m.stop()

    assert tao and tao[0].da_dung
    assert not m._luong.is_alive()


# --- Ket noi HTTP / Kafka ---

def client_gia(xu_ly):
    return httpx.Client(transport=httpx.MockTransport(xu_ly))


def test_lay_camera_goi_c1_loc_rtsp():
    yeu_cau = []

    def xu_ly(req):
        yeu_cau.append(req)
        return httpx.Response(200, json=[cam("a")])

    ds = cw.lay_camera("http://access:8083", client_gia(xu_ly))

    assert ds == [cam("a")]
    assert yeu_cau[0].method == "GET"
    assert str(yeu_cau[0].url) == "http://access:8083/internal/cameras?type=RTSP"


def test_lay_camera_ma_hoa_mat_khau_co_ky_tu_dac_biet():
    goc = {"id": "a", "rtspUrl": "rtsp://cam:ab?c@d#e@192.168.1.5:554/stream2", "gate": "G", "direction": "IN"}

    ds = cw.lay_camera("http://access:8083", client_gia(lambda req: httpx.Response(200, json=[goc])))

    assert ds[0]["rtspUrl"] == "rtsp://cam:ab%3Fc%40d%23e@192.168.1.5:554/stream2"


def test_ma_hoa_tai_khoan_rtsp_khong_ma_hoa_hai_lan_va_bo_qua_url_khong_tai_khoan():
    da_ma_hoa = "rtsp://cam:ab%3Fc@192.168.1.5:554/stream2"
    assert cw.ma_hoa_tai_khoan_rtsp(da_ma_hoa) == da_ma_hoa
    assert cw.ma_hoa_tai_khoan_rtsp("rtsp://mediamtx:8554/ham-xe") == "rtsp://mediamtx:8554/ham-xe"
    assert cw.ma_hoa_tai_khoan_rtsp(None) is None


def test_bao_ket_noi_gui_c2():
    yeu_cau = []

    def xu_ly(req):
        yeu_cau.append(req)
        return httpx.Response(204)

    cw.bao_ket_noi("http://access:8083", client_gia(xu_ly), "cam-1", True, "2026-10-19T09:12:03Z")

    assert yeu_cau[0].method == "PATCH"
    assert str(yeu_cau[0].url) == "http://access:8083/internal/cameras/cam-1/ket-noi"
    assert json.loads(yeu_cau[0].content) == {"online": True, "lastFrameAt": "2026-10-19T09:12:03Z"}


def test_bao_ket_noi_loi_mang_khong_nem():
    def xu_ly(req):
        raise httpx.ConnectError("tat")

    cw.bao_ket_noi("http://access:8083", client_gia(xu_ly), "cam-1", False, None)


def test_go2rtc_dang_ky_va_xoa_dung_c7():
    yeu_cau = []

    def xu_ly(req):
        yeu_cau.append(req)
        return httpx.Response(200)

    g = cw.Go2rtc("http://go2rtc:1984", client_gia(xu_ly))
    g.dang_ky("cam-1", "rtsp://u:p@10.0.0.5:554/stream2")
    g.xoa("cam-1")

    assert yeu_cau[0].method == "PUT"
    assert yeu_cau[0].url.path == "/api/streams"
    assert dict(yeu_cau[0].url.params) == {"name": "cam-1", "src": "rtsp://u:p@10.0.0.5:554/stream2"}
    assert yeu_cau[1].method == "DELETE"
    assert dict(yeu_cau[1].url.params) == {"src": "cam-1"}


def test_phat_kafka_dung_topic_va_key():
    class ProducerGia:
        def __init__(self):
            self.tin = []

        def produce(self, topic, key=None, value=None, on_delivery=None):
            self.tin.append((topic, key, value))

        def poll(self, t):
            return 0

    p = ProducerGia()
    cw.PhatKafka(p).phat("cam-1", {"cameraId": "cam-1", "faces": []})

    assert p.tin == [("ai.recognition", b"cam-1", b'{"cameraId": "cam-1", "faces": []}')]


# --- main.py lifespan ---

def test_lifespan_mac_dinh_khong_bat_camera(monkeypatch):
    monkeypatch.delenv("CAMERA_WORKERS", raising=False)
    goi = []
    monkeypatch.setattr(cw, "tao_quan_ly_tu_env", lambda: goi.append(1))
    from main import app

    with TestClient(app):
        pass

    assert goi == []


def test_lifespan_camera_workers_1_bat_va_dung_manager(monkeypatch):
    monkeypatch.setenv("CAMERA_WORKERS", "1")

    class QuanLyGia:
        da_chay = da_dung = False

        def start(self):
            QuanLyGia.da_chay = True

        def stop(self):
            QuanLyGia.da_dung = True

    monkeypatch.setattr(cw, "tao_quan_ly_tu_env", QuanLyGia)
    from main import app

    with TestClient(app):
        assert QuanLyGia.da_chay and not QuanLyGia.da_dung

    assert QuanLyGia.da_dung
