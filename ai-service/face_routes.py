"""
Endpoint nhan dien khuon mat.

Dich vu nay la HAM NHAN DANG THUAN: no bao "day la ai, giong bao nhieu, co ve that
khong" va dung o do. Quyet dinh cho vao hay chan thuoc ve access-service — de o day
thi kiosk se tro thanh noi quyet dinh, ma kiosk thi khong tin duoc.

KHONG CHAN EVENT LOOP: detect() (SCRFD + ArcFace + MiniFASNet tren CPU) va lenh
Postgres dong bo deu chay trong threadpool qua run_in_threadpool. Giu handler la
async def va day phan nang ra threadpool mot cach TUONG MINH, thay vi doi handler
sang def: doc UploadFile van dung API async chuan (await read()), va nhin vao
handler thay ngay cho nao nang. Goi thang detect() trong async def se bat /health,
OCR va moi request khac xep hang sau tung khung hinh.
"""
import logging
import os
import threading
import uuid
import math

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile
from fastapi.responses import JSONResponse
from starlette.concurrency import run_in_threadpool

import face_repository as kho
from face_service import AnhKhongDocDuoc, FaceService

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api/v1/ai/face")

SO_ANH_TOI_THIEU = 3
SO_ANH_TOI_DA = 5

# Cong chat luong LUC DANG KY: kiem tra DAU VAO, khong phai quyet dinh ra vao nen duoc
# dat o day. Chat luong = det_score * min(1, canh_ngan / 160) (face_service.
# _cham_chat_luong): voi det_score khoang 0.9 thi chat luong >= 0.5 tuong ung canh mat
# ngan khoang >= 89 px — hop voi anh dang ky chup gan. Gia tri se hieu chinh o chuong
# thuc nghiem.
NGUONG_CHAT_LUONG_DANG_KY = 0.5

# Duoi muc nay thi resident_id tra ve null (coi nhu khong khop ai). DAY KHONG PHAI
# NGUONG QUYET DINH va KHONG dung de sua similarity: no chi quyet dinh co dien
# resident_id hay khong — khong co no thi nguoi hoan toan la van bi gan cho cu dan
# "gan nhat", va endpoint khong bao gio tra resident_id = null nhu spec muc 7.1.
# similarity luon tra ra gia tri THAT (ke ca rat thap) vi access-service ghi no vao
# match_score de ve FAR/FRR. Ba nguong quyet dinh (0.40 / 0.55 / liveness 0.60) nam
# o access-service va deu cao hon han muc nay.
NGUONG_SAN = 0.20

# --- Nguong cua /check (man hinh huong dan chup luc dang ky) ---
# TAM THOI, chua hieu chinh: chua co bo anh quay dau that de do, moc duy nhat la mot
# anh nghieng nhe (tests/fixtures/nguoi_a_2.jpg, t = 0.564). Vi vay doc tu bien moi
# truong de chinh lai bang so do that ma khong phai sua code va build lai anh Docker;
# va /check luon tra yaw THO ke ca khi ok=false, de co du lieu ma hieu chinh.
NGUONG_YAW_GIUA_MIN = float(os.getenv("FACE_YAW_GIUA_MIN", "0.45"))
NGUONG_YAW_GIUA_MAX = float(os.getenv("FACE_YAW_GIUA_MAX", "0.55"))
# 0.60/0.40 chu khong phai 0.62/0.38: diem du lieu THAT duy nhat dang co la
# nguoi_a_2.jpg — mot cu nghieng NHIN THAY RO (lo han tai phai) ma chi day yaw
# len 0.5636. Neu mot cu quay ro rang moi dat 0.564 thi doi 0.62 la doi mot goc
# rat gat, va buoc "quay trai" se kho qua. Van giu cao hon 0.564 vi muc dich la
# bat mot cu quay THAT, khong phai nghieng nhe.
# VAN CHUA HIEU CHINH: can 5-10 anh quay dau that roi doc yaw tho tu chinh
# endpoint nay. Doi bang bien moi truong, dung sua so o day.
NGUONG_YAW_TRAI_MIN = float(os.getenv("FACE_YAW_TRAI_MIN", "0.60"))
NGUONG_YAW_PHAI_MAX = float(os.getenv("FACE_YAW_PHAI_MAX", "0.40"))

# Do sang vung mat duoi muc nay thi anh coi nhu qua toi de dang ky.
NGUONG_DO_SANG = float(os.getenv("FACE_DO_SANG_MIN", "0.25"))
# Registration checks input authenticity; gate recognition/decision rules remain separate.
NGUONG_SONG_DANG_KY = float(os.getenv("FACE_ENROLL_LIVENESS_MIN", "0.60"))
NGUONG_NET_DANG_KY = float(os.getenv("FACE_ENROLL_SHARPNESS_MIN", "35"))
NGUONG_CUNG_NGUOI = float(os.getenv("FACE_ENROLL_SAME_PERSON_MIN", "0.35"))


def _loi_anh_dang_ky(mat, image_bytes: bytes) -> str | None:
    """Mobile opt-in policy. Legacy Web registration and identification stay unchanged."""
    if mat.liveness < NGUONG_SONG_DANG_KY:
        return "khong vuot qua kiem tra chong gia mao, hay chup truc tiep bang camera"
    if mat.brightness < NGUONG_DO_SANG:
        return "anh qua toi, can chup o cho du sang hon"
    import cv2
    import numpy as np
    image = cv2.imdecode(np.frombuffer(image_bytes, np.uint8), cv2.IMREAD_GRAYSCALE)
    if image is None:
        return "khong doc duoc anh (file hong hoac rong)"
    x, y, w, h = mat.bbox
    crop = image[max(0, y):min(image.shape[0], y + h), max(0, x):min(image.shape[1], x + w)]
    if crop.size == 0:
        return "khuon mat nam ngoai khung anh, vui long chup lai"
    # Normalize the face patch size so camera resolution does not change the blur score.
    normalized = cv2.resize(crop, (160, 160), interpolation=cv2.INTER_AREA)
    if cv2.Laplacian(normalized, cv2.CV_64F).var() < NGUONG_NET_DANG_KY:
        return "anh khuon mat bi mo, giu may on dinh va chup lai ro net hon"
    return None

_engine: FaceService | None = None

# Khoa NAP. FastAPI chay dependency dong bo get_engine trong threadpool, nen moi request
# den trong luc model dang nap deu thay _engine is None va tu dung FaceService rieng —
# da do duoc: nap gia lap 3 giay, kiosk 2 khung/giay -> 6 FaceService, +826 MB RSS moi cai.
_khoa_nap = threading.Lock()

# Khoa SUY LUAN toan cuc. detect() an het CPU; cho nhieu lenh chay chong len nhau khong
# nhanh hon ma con tranh CPU voi nhau va voi OCR. Tuan tu hoa o day, ngoai event loop.
_khoa_suy_luan = threading.Lock()


def get_engine() -> FaceService:
    """Tra ve FaceService DUY NHAT, dung dung mot lan du nhieu request den cung luc.

    Nap san luc khoi dong khi FACE_PRELOAD=1 (main.py, lifespan); neu khong thi nap o
    request dau tien. Test ghi de bang app.dependency_overrides de khong nap model that."""
    global _engine
    if _engine is None:                 # duong nhanh: da nap thi khong cham toi khoa
        with _khoa_nap:
            if _engine is None:         # kiem lai: request khac co the vua nap xong luc minh cho khoa
                _engine = FaceService()
    return _engine


def _detect_tuan_tu(engine: FaceService, du_lieu: bytes):
    """Chay trong threadpool. Giu khoa suy luan de cac lenh detect() khong chong nhau."""
    with _khoa_suy_luan:
        return engine.detect(du_lieu)


def nhan_dang_anh(engine: FaceService, du_lieu: bytes) -> list[dict]:
    """Nhan dang MOI khuon mat trong mot anh — loi chung cua /identify va CameraWorker.

    Ham DONG BO: route goi qua run_in_threadpool, CameraWorker goi tu luong rieng cua
    no. detect() di qua _detect_tuan_tu (khoa suy luan dung chung) vi engine
    InsightFace khong an toan da luong. Nem AnhKhongDocDuoc khi anh hong/rong."""
    mats = _detect_tuan_tu(engine, du_lieu)
    faces = []
    for mat in mats:
        khop = kho.identify(mat.embedding)   # None CHI khi chua ai dang ky
        faces.append({
            "bbox": list(mat.bbox),
            "resident_id": khop.resident_id if khop and khop.similarity >= NGUONG_SAN else None,
            # 0.0 chi xay ra khi bang rong — khong co ai de so sanh.
            "similarity": round(khop.similarity, 4) if khop else 0.0,
            "liveness": round(mat.liveness, 4),
            "quality": round(mat.quality, 4),
        })
    return faces


def _tinh_yaw(kps: tuple[tuple[float, float], ...] | None) -> float | None:
    """Uoc luong goc quay dau tu 5 landmark: vi tri TUONG DOI cua mui giua hai mat.

        t = (mui_x - mat_trai_anh_x) / (mat_phai_anh_x - mat_trai_anh_x)

    Tat ca theo TOA DO ANH (kps[0] la mat nam ben TRAI trong anh, tuc mat PHAI cua
    nguoi dung). Khong goi model thu hai: InsightFace da tra san 5 landmark trong
    cung lan detect().

    CHIEU — do tren hai anh mau that (tests/fixtures), day la cho cuc de dao nguoc:
        nguoi_a_1.jpg, nhin thang                                  -> t = 0.490
        nguoi_a_2.jpg, nghieng sang TRAI cua nguoi chup (ro tai phai) -> t = 0.564
    Vay t > 0.5 = quay sang TRAI cua NGUOI DUNG, t < 0.5 = sang PHAI. Dao chieu
    khong lam test hinh dang JSON do, cung khong lam so lieu trong ra sai — no chi
    khien giao dien bao "quay sang trai" dung luc can quay sang phai.

    Tra None khi hai mat trung hoanh do (mau = 0): mat nhin nghieng gan 90 do hoac
    landmark hong. Khong de phep chia no, cung khong doan bua mot gia tri."""
    if kps is None:
        return None
    mat_trai_anh_x, mat_phai_anh_x, mui_x = kps[0][0], kps[1][0], kps[2][0]
    mau = mat_phai_anh_x - mat_trai_anh_x
    if mau == 0:
        return None
    return round((mui_x - mat_trai_anh_x) / mau, 4)


def _phan_loai_goc(yaw: float | None) -> str | None:
    """Xep yaw vao mot trong TRAI / PHAI / GIUA / CHUA_DU.

    CHUA_DU la VUNG CHET CO CHU Y giua "con nhin thang" va "da quay du": da quay
    nhung chua toi nguong, de giao dien bao "quay them chut nua" thay vi im lang.
    Doc nguong tu bien module (khong phai hang so trong than ham) de doi nguong luc
    hieu chinh la co hieu luc ngay."""
    if yaw is None:
        return None
    if yaw >= NGUONG_YAW_TRAI_MIN:
        return "TRAI"
    if yaw <= NGUONG_YAW_PHAI_MAX:
        return "PHAI"
    if NGUONG_YAW_GIUA_MIN <= yaw <= NGUONG_YAW_GIUA_MAX:
        return "GIUA"
    return "CHUA_DU"


@router.post("/enroll")
async def enroll(resident_id: uuid.UUID = Form(...),
                 images: list[UploadFile] = File(...),
                 strict_registration: bool = Form(False),
                 engine: FaceService = Depends(get_engine)):
    """Cham TAT CA anh — khong dung o anh loi dau tien: moi anh hoac duoc nhan, hoac
    bi loai kem ly do, de giao dien hien duoc ly do tung anh (spec muc 7.1, 8.1).

    200: {enrolled, rejected: [{index, reason}], quality_avg}. index la vi tri trong
    images[] (dem tu 0); quality_avg chi tinh tren anh duoc nhan.
    422: it hon SO_ANH_TOI_THIEU anh dat -> {detail, enrolled: 0, rejected} va dang ky
    cu con NGUYEN."""
    # Nhanh TREN nguong nam TRUOC vong lap: chan som, khoi chay model vo ich
    # tren nhung anh du gi cung se bi tu choi (vd 10 anh -> detect() 10 lan).
    if len(images) > SO_ANH_TOI_DA:
        raise HTTPException(
            422, f"Can tu {SO_ANH_TOI_THIEU} den {SO_ANH_TOI_DA} anh, nhan duoc {len(images)}")

    vectors: list[tuple[list[float], float]] = []
    rejected: list[dict] = []
    for thu_tu, anh in enumerate(images):
        ly_do = None
        du_lieu = await anh.read()
        try:
            mats = await run_in_threadpool(_detect_tuan_tu, engine, du_lieu)
        except AnhKhongDocDuoc:
            # Anh hong / bytes rong la loi DAU VAO, khong phai ai-service chet (5xx).
            # Ben goi can phan biet hai loai nay: 5xx moi fail-closed va bao dong.
            ly_do = "khong doc duoc anh (file hong hoac rong)"
        else:
            if not mats:
                ly_do = "khong thay mat nguoi trong anh"
            elif len(mats) > 1:
                ly_do = "thay nhieu mat trong anh, can anh chi mot nguoi"
            elif mats[0].quality < NGUONG_CHAT_LUONG_DANG_KY:
                ly_do = (f"chat luong {round(mats[0].quality, 4)} duoi nguong "
                         f"{NGUONG_CHAT_LUONG_DANG_KY}, chup gan va du sang hon")
            elif strict_registration:
                ly_do = _loi_anh_dang_ky(mats[0], du_lieu)

        if ly_do:
            rejected.append({"index": thu_tu, "reason": ly_do})
        else:
            vectors.append((mats[0].embedding, mats[0].quality))

    # Kiem SO ANH DAT, dat SAU vong lap de moi anh deu co ly do. Khong du thi KHONG
    # goi save(): save() thay the TOAN BO vector cu, goi no voi du lieu kem la xoa mat
    # mot lan dang ky tot ma khong co gi thay the.
    if len(vectors) < SO_ANH_TOI_THIEU:
        logger.info("Tu choi dang ky cho cu dan %s: %d/%d anh dat",
                    resident_id, len(vectors), len(images))
        return JSONResponse(status_code=422, content={
            "detail": (f"Chi {len(vectors)}/{len(images)} anh dat yeu cau, can toi thieu "
                       f"{SO_ANH_TOI_THIEU}. Dang ky cu (neu co) duoc giu nguyen"),
            "enrolled": 0,
            "rejected": rejected,
        })

    if strict_registration and any(
        math.fsum(a * b for a, b in zip(vectors[i][0], vectors[j][0])) < NGUONG_CUNG_NGUOI
        for i in range(len(vectors)) for j in range(i + 1, len(vectors))
    ):
        return JSONResponse(status_code=422, content={
            "detail": "Cac anh khong cung mot nguoi. Vui long chup lai; dang ky cu duoc giu nguyen.",
            "enrolled": 0, "rejected": rejected,
        })

    so_luong = await run_in_threadpool(kho.save, str(resident_id), vectors)
    diem_tb = round(sum(q for _, q in vectors) / len(vectors), 4)
    logger.info("Da dang ky %d anh cho cu dan %s, loai %d", so_luong, resident_id, len(rejected))
    return {"enrolled": so_luong, "rejected": rejected, "quality_avg": diem_tb}


@router.post("/identify")
async def identify(image: UploadFile = File(...),
                   engine: FaceService = Depends(get_engine)):
    """Tra ve MOI khuon mat trong khung hinh, ke ca nhung mat khong khop ai."""
    du_lieu = await image.read()
    try:
        faces = await run_in_threadpool(nhan_dang_anh, engine, du_lieu)
    except AnhKhongDocDuoc:
        # Khung hinh hong la 422 de ben goi khong nham voi ai-service chet (5xx).
        raise HTTPException(422, "Khong doc duoc anh (file hong hoac rong)")
    return {"faces": faces}


@router.post("/check")
async def check(image: UploadFile = File(...),
                strict_registration: bool = Form(False),
                engine: FaceService = Depends(get_engine)):
    """Cham MOT anh cho man hinh dang ky khuon mat: du sang chua, du ro chua, dang quay ve dau.

    LUON tra 200. Day la kiem DAU VAO — anh nguoi dung vua chup — chu khong phai loi
    he thong; giao dien doc `ok`/`reason` de huong dan chup lai, va mot ma 4xx o day
    se lan voi loi that cua dich vu.

    `angle` KHONG anh huong `ok`. `ok` chi noi ve CHAT LUONG anh; goc la du kien THO
    de giao dien tu doi chieu voi buoc dang huong dan ("quay trai" / "quay phai").
    Dung nguyen tac muc 2 cua spec: ai-service khong ra quyet dinh, chi tra so tho —
    cong chat luong luc dang ky la ngoai le duy nhat, vi no kiem dau vao.

    200: {ok, reason, faces, yaw, angle, brightness, quality}. yaw/angle/brightness/
    quality la null khi khong do duoc (khong thay mat, hoac anh khong doc duoc)."""
    du_lieu = await image.read()

    ly_do: str | None = None
    so_mat = 0
    yaw = goc = do_sang = chat_luong = None

    try:
        mats = await run_in_threadpool(_detect_tuan_tu, engine, du_lieu)
    except AnhKhongDocDuoc:
        ly_do = "khong doc duoc anh (file hong hoac rong)"
    else:
        so_mat = len(mats)
        if mats:
            # Nhieu mat thi van do tren mat DAU TIEN: `ok` da la false roi, nhung giao
            # dien van co so de hien va so do van vao duoc du lieu hieu chinh.
            yaw = _tinh_yaw(mats[0].kps)
            goc = _phan_loai_goc(yaw)
            do_sang = mats[0].brightness
            chat_luong = mats[0].quality

        if so_mat == 0:
            ly_do = "khong thay mat nguoi trong anh"
        elif so_mat > 1:
            ly_do = "co nhieu hon mot khuon mat trong anh"
        elif chat_luong < NGUONG_CHAT_LUONG_DANG_KY:
            # Nguyen van cau cua enroll: cung mot cong chat luong thi nguoi dung phai
            # doc duoc cung mot cau, khong phai hai cach noi cho cung mot ly do.
            ly_do = (f"chat luong {round(chat_luong, 4)} duoi nguong "
                     f"{NGUONG_CHAT_LUONG_DANG_KY}, chup gan va du sang hon")
        elif do_sang < NGUONG_DO_SANG:
            ly_do = "anh qua toi, can chup o cho du sang hon"
        elif strict_registration:
            ly_do = _loi_anh_dang_ky(mats[0], du_lieu)

    return {"ok": ly_do is None, "reason": ly_do, "faces": so_mat,
            "yaw": yaw, "angle": goc, "brightness": do_sang, "quality": chat_luong}


@router.delete("/{resident_id}")
def xoa(resident_id: uuid.UUID):
    return {"deleted": kho.delete(str(resident_id))}


@router.get("/{resident_id}")
def dem(resident_id: uuid.UUID):
    so_luong, thoi_diem = kho.count(str(resident_id))
    return {"count": so_luong, "enrolled_at": thoi_diem}
