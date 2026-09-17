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
import threading
import uuid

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


@router.post("/enroll")
async def enroll(resident_id: uuid.UUID = Form(...),
                 images: list[UploadFile] = File(...),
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
        mats = await run_in_threadpool(_detect_tuan_tu, engine, du_lieu)
    except AnhKhongDocDuoc:
        # Khung hinh hong la 422 de ben goi khong nham voi ai-service chet (5xx).
        raise HTTPException(422, "Khong doc duoc anh (file hong hoac rong)")

    faces = []
    for mat in mats:
        khop = await run_in_threadpool(kho.identify, mat.embedding)   # None CHI khi chua ai dang ky
        faces.append({
            "bbox": list(mat.bbox),
            "resident_id": khop.resident_id if khop and khop.similarity >= NGUONG_SAN else None,
            # 0.0 chi xay ra khi bang rong — khong co ai de so sanh.
            "similarity": round(khop.similarity, 4) if khop else 0.0,
            "liveness": round(mat.liveness, 4),
            "quality": round(mat.quality, 4),
        })
    return {"faces": faces}


@router.delete("/{resident_id}")
def xoa(resident_id: uuid.UUID):
    return {"deleted": kho.delete(str(resident_id))}


@router.get("/{resident_id}")
def dem(resident_id: uuid.UUID):
    so_luong, thoi_diem = kho.count(str(resident_id))
    return {"count": so_luong, "enrolled_at": thoi_diem}
