"""
Endpoint nhan dien khuon mat.

Dich vu nay la HAM NHAN DANG THUAN: no bao "day la ai, giong bao nhieu, co ve that
khong" va dung o do. Quyet dinh cho vao hay chan thuoc ve access-service — de o day
thi kiosk se tro thanh noi quyet dinh, ma kiosk thi khong tin duoc.
"""
import logging
import uuid

from fastapi import APIRouter, Depends, File, Form, HTTPException, UploadFile

import face_repository as kho
from face_service import AnhKhongDocDuoc, FaceService

logger = logging.getLogger(__name__)

router = APIRouter(prefix="/api/v1/ai/face")

SO_ANH_TOI_THIEU = 3
SO_ANH_TOI_DA = 5

# Duoi muc nay thi resident_id tra ve null (coi nhu khong khop ai). DAY KHONG PHAI
# NGUONG QUYET DINH va KHONG dung de sua similarity: no chi quyet dinh co dien
# resident_id hay khong — khong co no thi nguoi hoan toan la van bi gan cho cu dan
# "gan nhat", va endpoint khong bao gio tra resident_id = null nhu spec muc 7.1.
# similarity luon tra ra gia tri THAT (ke ca rat thap) vi access-service ghi no vao
# match_score de ve FAR/FRR. Ba nguong quyet dinh (0.40 / 0.55 / liveness 0.60) nam
# o access-service va deu cao hon han muc nay.
NGUONG_SAN = 0.20

_engine: FaceService | None = None


def get_engine() -> FaceService:
    """Nap model mot lan, lan dau co nguoi goi toi. Test ghi de bang
    app.dependency_overrides de khong phai nap model that."""
    global _engine
    if _engine is None:
        _engine = FaceService()
    return _engine


@router.post("/enroll")
async def enroll(resident_id: uuid.UUID = Form(...),
                 images: list[UploadFile] = File(...),
                 engine: FaceService = Depends(get_engine)):
    # Nhanh TREN nguong nam TRUOC vong lap: chan som, khoi chay model vo ich
    # tren nhung anh du gi cung se bi tu choi (vd 10 anh -> detect() 10 lan).
    if len(images) > SO_ANH_TOI_DA:
        raise HTTPException(
            422, f"Can tu {SO_ANH_TOI_THIEU} den {SO_ANH_TOI_DA} anh, nhan duoc {len(images)}")

    vectors: list[tuple[list[float], float]] = []
    for thu_tu, anh in enumerate(images):
        try:
            mat = engine.detect(await anh.read())
        except AnhKhongDocDuoc:
            # Anh hong / bytes rong la loi DAU VAO (422), khong phai ai-service chet
            # (5xx). Ben goi can phan biet hai loai nay: 5xx moi fail-closed va bao dong.
            raise HTTPException(422, f"Anh thu {thu_tu + 1}: khong doc duoc anh (file hong hoac rong)")
        if not mat:
            raise HTTPException(422, f"Anh thu {thu_tu + 1}: khong thay mat nguoi trong anh")
        if len(mat) > 1:
            raise HTTPException(
                422, f"Anh thu {thu_tu + 1}: thay nhieu mat trong anh, can anh chi mot nguoi")
        vectors.append((mat[0].embedding, mat[0].quality))

    # Nhanh DUOI nguong nam SAU vong lap: test gui 1 anh de kiem ca "khong thay
    # mat" (mat) lan "nhieu mat" (mat, mat) deu phai chay qua vong lap truoc de
    # cham dung thong bao loi cua anh cu the, chu khong bi chan som o day.
    if len(images) < SO_ANH_TOI_THIEU:
        raise HTTPException(
            422, f"Can tu {SO_ANH_TOI_THIEU} den {SO_ANH_TOI_DA} anh, nhan duoc {len(images)}")

    so_luong = kho.save(str(resident_id), vectors)
    diem_tb = round(sum(q for _, q in vectors) / len(vectors), 4)
    logger.info("Da dang ky %d anh cho cu dan %s", so_luong, resident_id)
    return {"enrolled": so_luong, "quality_avg": diem_tb}


@router.post("/identify")
async def identify(image: UploadFile = File(...),
                   engine: FaceService = Depends(get_engine)):
    """Tra ve MOI khuon mat trong khung hinh, ke ca nhung mat khong khop ai."""
    try:
        mats = engine.detect(await image.read())
    except AnhKhongDocDuoc:
        # Khung hinh hong la 422 de ben goi khong nham voi ai-service chet (5xx).
        raise HTTPException(422, "Khong doc duoc anh (file hong hoac rong)")

    faces = []
    for mat in mats:
        khop = kho.identify(mat.embedding)      # None CHI khi chua ai dang ky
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
