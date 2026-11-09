"""
Doc camera RTSP, nhan dang khuon mat, day ket qua len Kafka (spec cua tu dong muc 6).

- CameraWorker: mot camera mot luong. grab() lien tuc de xa bo dem, chi retrieve()
  moi 1/CAMERA_FPS giay -> luon xu ly KHUNG MOI NHAT (OpenCV doc RTSP mac dinh don
  bo dem, tre 2-5 giay). Loc chuyen dong re truoc khi nhan dang. Nhan dang goi lai
  dung face_routes.nhan_dang_anh — cung khoa suy luan voi route HTTP.
- CameraManager: hoi GET /internal/cameras (C1) moi CAMERA_SYNC_GIAY, bat/dung worker
  va dang ky luong vao go2rtc (C7) de giao dien xem duoc.

Day van la HAM NHAN DANG THUAN: ket qua (C3) di qua Kafka toi access-service, noi
quyet dinh mo cua. Khong ghi anh ra dia, khong gui anh hay vector len Kafka.
"""
import json
import logging
import os
import re
import threading
import time
from datetime import datetime, timezone
from urllib.parse import quote, unquote

import cv2
import httpx
import numpy as np

logger = logging.getLogger(__name__)

TOPIC = "ai.recognition"

# Mat luong thi cho lan luot 1, 2, 5, 10 giay roi giu 10 giay.
BACKOFF_GIAY = (1, 2, 5, 10)

# Du khung dung yen van xu ly it nhat moi chung nay giay: nguoi dung yen truoc
# camera van phai duoc nhan.
XU_LY_TOI_THIEU_GIAY = 2.0

# Dang online thi bao lai C2 toi da moi chung nay giay (cap nhat khung_cuoi_luc).
BAO_ONLINE_LAI_GIAY = 60.0

# Anh xam thu nho de so chuyen dong: rong 160 px la du thay nguoi buoc vao.
RONG_ANH_XAM = 160

# Ep RTSP qua TCP: UDP de rot goi qua NAT/Docker, khung vo thanh mang xam. Chi la
# mac dinh — dat bien moi truong nay tu ngoai thi giu nguyen.
os.environ.setdefault("OPENCV_FFMPEG_CAPTURE_OPTIONS", "rtsp_transport;tcp")


def _gio_utc(timespec: str) -> str:
    return datetime.now(timezone.utc).isoformat(timespec=timespec).replace("+00:00", "Z")


def mo_capture_rtsp(url: str):
    """Mo RTSP voi han cho 5 giay: khong co han thi camera chet lam grab() treo lau."""
    return cv2.VideoCapture(url, cv2.CAP_FFMPEG, [
        cv2.CAP_PROP_OPEN_TIMEOUT_MSEC, 5000,
        cv2.CAP_PROP_READ_TIMEOUT_MSEC, 5000,
    ])


def _anh_xam_nho(khung: np.ndarray) -> np.ndarray:
    cao, rong = khung.shape[:2]
    cao_moi = max(1, round(cao * RONG_ANH_XAM / rong))
    xam = cv2.cvtColor(khung, cv2.COLOR_BGR2GRAY)
    return cv2.resize(xam, (RONG_ANH_XAM, cao_moi), interpolation=cv2.INTER_AREA)


class CameraWorker(threading.Thread):
    """Mot luong cho mot camera. Moi phu thuoc (mo capture, nhan dang, Kafka, bao ket
    noi, dong ho, ham cho) deu truyen vao de test khong can RTSP that."""

    def __init__(self, camera_id: str, rtsp_url: str, *, nhan_dang, phat, bao_ket_noi,
                 fps: float = 2.0, nguong_chuyen_dong: float = 2.0, doc_tu: str | None = None,
                 mo_capture=mo_capture_rtsp, dong_ho=time.monotonic, cho=None):
        super().__init__(name=f"camera-{camera_id}", daemon=True)
        self.camera_id = camera_id
        self.rtsp_url = rtsp_url             # URL camera — CameraManager so sanh de biet camera doi URL
        # Doc khung tu day thay vi tu camera (luong phat lai cua go2rtc): camera re nhu Tapo chi
        # cho vai ket noi RTSP, ai-service + go2rtc + app dien thoai cung noi thang thi camera
        # tu choi (DESCRIBE 404 / Connection refused), hinh tren web va nhan dang chap chon.
        self._doc_tu = doc_tu
        self._nhan_dang = nhan_dang          # bytes JPEG -> list[dict] (face_routes.nhan_dang_anh)
        self._phat = phat                    # (key, payload) -> gui Kafka
        self._bao_ket_noi = bao_ket_noi      # (camera_id, online, lastFrameAt) -> C2
        self._chu_ky = 1.0 / fps
        self._nguong = nguong_chuyen_dong
        self._mo_capture = mo_capture
        self._dong_ho = dong_ho
        self._dung = threading.Event()
        self._cho = cho or self._dung.wait

        self._online: bool | None = None     # None = chua biet (vua khoi dong)
        self._lan_bao_cuoi = 0.0
        self._khung_cuoi_luc: str | None = None
        self._lan_thu = 0                    # so lan mat luong lien tiep -> chon backoff

    def dung(self) -> None:
        self._dung.set()

    def run(self) -> None:
        while not self._dung.is_set():
            cap = self._mo_capture(self._doc_tu or self.rtsp_url)
            try:
                if cap is not None and cap.isOpened():
                    cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)
                    self._doc(cap)
            except Exception:
                logger.exception("Camera %s: loi khi doc luong", self.camera_id)
            finally:
                if cap is not None:
                    cap.release()
            if self._dung.is_set():
                break
            self._mat_luong()

    def _doc(self, cap) -> None:
        """Doc den khi mat luong hoac bi dung. grab() moi khung, retrieve() theo fps."""
        lan_lay_cuoi = None
        lan_xu_ly_cuoi = None
        xam_truoc = None
        while not self._dung.is_set():
            if not cap.grab():
                return
            bay_gio = self._dong_ho()
            if lan_lay_cuoi is not None and bay_gio - lan_lay_cuoi < self._chu_ky:
                continue
            lan_lay_cuoi = bay_gio
            ok, khung = cap.retrieve()
            if not ok or khung is None:
                return
            self._co_khung(bay_gio)

            xam = _anh_xam_nho(khung)
            co_chuyen_dong = (xam_truoc is None
                              or float(cv2.absdiff(xam, xam_truoc).mean()) > self._nguong)
            xam_truoc = xam
            if not co_chuyen_dong and lan_xu_ly_cuoi is not None \
                    and bay_gio - lan_xu_ly_cuoi < XU_LY_TOI_THIEU_GIAY:
                continue
            lan_xu_ly_cuoi = bay_gio
            self._xu_ly(khung)

    def _xu_ly(self, khung: np.ndarray) -> None:
        khung_ts = _gio_utc("milliseconds")
        try:
            ok, jpeg = cv2.imencode(".jpg", khung)
            if not ok:
                return
            faces = self._nhan_dang(jpeg.tobytes())
        except Exception as e:
            # Model loi / chua nap duoc: bo khung nay, worker van song de thu khung sau.
            logger.warning("Camera %s: nhan dang loi: %s", self.camera_id, e)
            return
        if not faces:
            return
        # Dung C3: camelCase, KHONG co quality, vector hay anh. bbox giu NGUYEN dang cua
        # /identify (x, y, rong, cao — face_service.DetectedFace) de access-service nhan
        # cung mot dang du mat den tu kiosk hay tu camera.
        self._phat(self.camera_id, {
            "cameraId": self.camera_id,
            "frameTs": khung_ts,
            "faces": [{"bbox": f["bbox"], "residentId": f["resident_id"],
                       "similarity": f["similarity"], "liveness": f["liveness"]}
                      for f in faces],
        })

    def _co_khung(self, bay_gio: float) -> None:
        self._lan_thu = 0
        self._khung_cuoi_luc = _gio_utc("seconds")
        if self._online is not True or bay_gio - self._lan_bao_cuoi >= BAO_ONLINE_LAI_GIAY:
            if self._online is not True:
                logger.info("Camera %s: co tin hieu", self.camera_id)
            self._online = True
            self._lan_bao_cuoi = bay_gio
            self._bao_ket_noi(self.camera_id, True, self._khung_cuoi_luc)

    def _mat_luong(self) -> None:
        if self._online is not False:
            logger.warning("Camera %s: mat tin hieu, se thu lai", self.camera_id)
            self._online = False
            self._bao_ket_noi(self.camera_id, False, self._khung_cuoi_luc)
        giay = BACKOFF_GIAY[min(self._lan_thu, len(BACKOFF_GIAY) - 1)]
        self._lan_thu += 1
        self._cho(giay)


class CameraManager:
    """Dong bo danh sach worker voi C1. Loi mang toi access-service: log va giu
    nguyen worker dang chay — camera dang chay khong nen tat vi access-service khoi
    dong lai."""

    def __init__(self, lay_danh_sach, tao_worker, go2rtc=None, chu_ky_giay: float = 15.0,
                 don_dep=None):
        self._lay_danh_sach = lay_danh_sach
        self._tao_worker = tao_worker
        self._go2rtc = go2rtc
        self.chu_ky_giay = chu_ky_giay
        self._don_dep = don_dep
        self.workers: dict[str, object] = {}
        self._da_dang_ky_go2rtc: set[str] = set()
        self._dung = threading.Event()
        self._luong: threading.Thread | None = None

    def dong_bo(self) -> None:
        try:
            danh_sach = self._lay_danh_sach()
        except Exception as e:
            logger.warning("Khong lay duoc danh sach camera, giu nguyen %d worker: %s",
                           len(self.workers), e)
            return
        moi = {c["id"]: c for c in danh_sach}

        for cam_id in list(self.workers):
            if cam_id not in moi:
                logger.info("Camera %s bi go khoi danh sach, dung worker", cam_id)
                self._dung_worker(cam_id)
                self._xoa_go2rtc(cam_id)

        for cam_id, cam in moi.items():
            cu = self.workers.get(cam_id)
            if cu is not None and cu.rtsp_url == cam["rtspUrl"]:
                if cam_id not in self._da_dang_ky_go2rtc:
                    self._dang_ky_go2rtc(cam_id, cam["rtspUrl"])
                continue
            if cu is not None:
                logger.info("Camera %s doi URL, tao lai worker", cam_id)
                self._dung_worker(cam_id)
                self._da_dang_ky_go2rtc.discard(cam_id)
            worker = self._tao_worker(cam)
            worker.start()
            self.workers[cam_id] = worker
            self._dang_ky_go2rtc(cam_id, cam["rtspUrl"])

    def _dung_worker(self, cam_id: str) -> None:
        # Khong join: worker co the dang ket trong grab() toi het han doc (5 giay).
        # No la daemon va se tu thoat khi thay co dung.
        self.workers.pop(cam_id).dung()

    def _dang_ky_go2rtc(self, cam_id: str, url: str) -> None:
        if self._go2rtc is None:
            return
        try:
            self._go2rtc.dang_ky(cam_id, url)
            self._da_dang_ky_go2rtc.add(cam_id)
        except Exception as e:
            # Chua dang ky duoc thi lan dong bo sau thu lai.
            logger.warning("Khong dang ky duoc camera %s vao go2rtc: %s", cam_id, e)

    def _xoa_go2rtc(self, cam_id: str) -> None:
        self._da_dang_ky_go2rtc.discard(cam_id)
        if self._go2rtc is None:
            return
        try:
            self._go2rtc.xoa(cam_id)
        except Exception as e:
            logger.warning("Khong xoa duoc camera %s khoi go2rtc: %s", cam_id, e)

    def _vong_lap(self) -> None:
        while not self._dung.is_set():
            self.dong_bo()
            self._dung.wait(self.chu_ky_giay)

    def start(self) -> None:
        self._luong = threading.Thread(target=self._vong_lap, name="camera-manager", daemon=True)
        self._luong.start()

    def stop(self) -> None:
        self._dung.set()
        if self._luong is not None:
            self._luong.join(timeout=5)
        for cam_id in list(self.workers):
            self._dung_worker(cam_id)
        if self._don_dep is not None:
            self._don_dep()


# --- Ket noi ra ngoai: access-service (C1, C2), go2rtc (C7), Kafka (C3) ---

# Mat khau = tu dau ':' sau ten dang nhap toi dau '@' CUOI CUNG (cung quy uoc RtspUrls.java).
_RTSP_CO_TAI_KHOAN = re.compile(r"^(rtsp://)([^:/@]+):(.*)@([^@]*)$")


def ma_hoa_tai_khoan_rtsp(url: str | None) -> str | None:
    """access-service luu tai khoan/mat khau NGUYEN VAN trong URL. Mat khau co '?', '#',
    '/'... thi ffmpeg va go2rtc cat URL sai cho ("Port missing in uri") -> camera khong
    bao gio ket noi. Percent-encode lai; unquote truoc de URL da ma hoa khong bi ma hoa hai lan."""
    m = _RTSP_CO_TAI_KHOAN.match(url or "")
    if not m:
        return url
    def ma(s: str) -> str:
        return quote(unquote(s), safe="")
    return f"{m[1]}{ma(m[2])}:{ma(m[3])}@{m[4]}"


def lay_camera(base_url: str, client: httpx.Client) -> list[dict]:
    r = client.get(f"{base_url}/internal/cameras", params={"type": "RTSP"})
    r.raise_for_status()
    return [{**c, "rtspUrl": ma_hoa_tai_khoan_rtsp(c.get("rtspUrl"))} for c in r.json()]


def bao_ket_noi(base_url: str, client: httpx.Client, camera_id: str,
                online: bool, last_frame_at: str | None) -> None:
    """C2. Loi mang chi log: trang thai online la thong tin phu, khong duoc lam
    worker chet."""
    try:
        r = client.patch(f"{base_url}/internal/cameras/{camera_id}/ket-noi",
                         json={"online": online, "lastFrameAt": last_frame_at})
        r.raise_for_status()
    except httpx.HTTPError as e:
        logger.warning("Khong bao duoc ket noi camera %s: %s", camera_id, e)


class Go2rtc:
    """Ten luong trong go2rtc = cameraId (C7)."""

    def __init__(self, base_url: str, client: httpx.Client):
        self._base = base_url.rstrip("/")
        self._client = client

    def dang_ky(self, ten: str, src: str) -> None:
        self._client.put(f"{self._base}/api/streams",
                         params={"name": ten, "src": src}).raise_for_status()

    def xoa(self, ten: str) -> None:
        self._client.delete(f"{self._base}/api/streams", params={"src": ten}).raise_for_status()


class PhatKafka:
    """Producer cua confluent-kafka an toan da luong: moi worker dung chung mot cai."""

    def __init__(self, producer):
        self._producer = producer

    def phat(self, key: str, payload: dict) -> None:
        try:
            self._producer.produce(TOPIC, key=key.encode(), value=json.dumps(payload).encode(),
                                   on_delivery=self._khi_gui_xong)
        except BufferError as e:
            logger.warning("Hang doi Kafka day, bo ket qua camera %s: %s", key, e)
        self._producer.poll(0)

    @staticmethod
    def _khi_gui_xong(loi, tin) -> None:
        if loi is not None:
            logger.warning("Gui Kafka %s that bai: %s", TOPIC, loi)


def tao_quan_ly_tu_env() -> CameraManager:
    """Dung CameraManager tu bien moi truong. Chi goi khi CAMERA_WORKERS=1 (main.py)."""
    from confluent_kafka import Producer

    import face_routes

    access_url = os.getenv("ACCESS_INTERNAL_URL", "http://localhost:8083").rstrip("/")
    go2rtc_url = os.getenv("GO2RTC_URL", "").strip()
    # VD rtsp://go2rtc:8554 — worker doc <GO2RTC_RTSP>/<cameraId> (cung ten luong da dang ky).
    go2rtc_rtsp = os.getenv("GO2RTC_RTSP", "").strip().rstrip("/")
    fps = float(os.getenv("CAMERA_FPS", "2"))
    nguong = float(os.getenv("CAMERA_NGUONG_CHUYEN_DONG", "2.0"))
    chu_ky = float(os.getenv("CAMERA_SYNC_GIAY", "15"))

    http = httpx.Client(timeout=5)
    producer = Producer({
        "bootstrap.servers": os.getenv("KAFKA_BOOTSTRAP_SERVERS", "localhost:29092"),
        # access-service bo tin cu hon 3 giay (face.rtsp.max-age-ms): giu lau hon vo ich.
        "message.timeout.ms": 3000,
    })
    kafka = PhatKafka(producer)

    def nhan_dang(jpeg: bytes) -> list[dict]:
        return face_routes.nhan_dang_anh(face_routes.get_engine(), jpeg)

    def tao_worker(cam: dict) -> CameraWorker:
        return CameraWorker(
            cam["id"], cam["rtspUrl"], nhan_dang=nhan_dang, phat=kafka.phat,
            bao_ket_noi=lambda cid, online, ts: bao_ket_noi(access_url, http, cid, online, ts),
            fps=fps, nguong_chuyen_dong=nguong,
            doc_tu=f"{go2rtc_rtsp}/{cam['id']}" if go2rtc_rtsp and go2rtc_url else None)

    def don_dep() -> None:
        producer.flush(2)
        http.close()

    logger.info("Bat camera worker: access=%s, go2rtc=%s, doc qua=%s, fps=%s",
                access_url, go2rtc_url or "(tat)", go2rtc_rtsp or "(noi thang camera)", fps)
    return CameraManager(
        lay_danh_sach=lambda: lay_camera(access_url, http),
        tao_worker=tao_worker,
        go2rtc=Go2rtc(go2rtc_url, http) if go2rtc_url else None,
        chu_ky_giay=chu_ky,
        don_dep=don_dep)
