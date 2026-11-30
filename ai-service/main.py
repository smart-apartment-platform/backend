import logging
import os
from contextlib import asynccontextmanager

from fastapi import FastAPI, UploadFile, File, Form, HTTPException
from starlette.concurrency import run_in_threadpool
from ocr_service import OcrService

import camera_worker
import db
import face_routes

# Set up logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)


@asynccontextmanager
async def lifespan(app: FastAPI):
    # Nap san model khuon mat TRUOC khi nhan request dau tien (uvicorn chi mo cong sau
    # khi lifespan khoi dong xong), dung "nap model mot lan luc khoi dong" cua spec
    # muc 4. Bat bang FACE_PRELOAD=1 (docker-compose dat san). Mac dinh KHONG nap san:
    # test route dung TestClient se chay lifespan, khong duoc keo model that vao.
    if os.getenv("FACE_PRELOAD") == "1":
        logger.info("FACE_PRELOAD=1: nap san model khuon mat truoc khi nhan request")
        try:
            face_routes.get_engine()
        except Exception as e:
            # Cung ly do voi apply_schema ben duoi: loi phan khuon mat khong duoc keo
            # chet OCR. get_engine() se thu nap lai o request /face dau tien.
            logger.error("Nap san model khuon mat that bai, se thu lai o request dau tien: %s", e)

    # Doc camera RTSP (camera_worker.py). Mac dinh TAT, cung ly do FACE_PRELOAD: test
    # route chay lifespan, khong duoc mo RTSP that hay ket noi Kafka.
    quan_ly_camera = None
    if os.getenv("CAMERA_WORKERS") == "1":
        quan_ly_camera = camera_worker.tao_quan_ly_tu_env()
        quan_ly_camera.start()
    yield
    if quan_ly_camera is not None:
        quan_ly_camera.stop()


app = FastAPI(title="AI Service for SRP", version="1.0", lifespan=lifespan)

# Initialize OCR service globally (loads model into memory)
ocr_service = OcrService()

# Tao bang neu chua co. NUOT loi co chu y: Postgres sap thi phan khuon mat hong,
# nhung OCR CCCD khong dung toi database nen phai van chay duoc. Chet ca service
# vi mot tinh nang khong lien quan la tu bien mot su co thanh hai.
try:
    db.apply_schema()
except Exception as e:
    logger.error("Khong ap dung duoc schema khuon mat, cac endpoint /face se loi: %s", e)

app.include_router(face_routes.router)

@app.post("/ocr/cccd")
@app.post("/api/v1/ai/ocr/cccd")
async def ocr_cccd(image: UploadFile = File(...), side: str = Form("front")):
    """
    Receives one side of a CCCD and returns the extracted fields.
    """
    if not image.content_type or not image.content_type.startswith("image/"):
        raise HTTPException(status_code=400, detail="File is not an image")
        
    try:
        contents = await image.read()
        logger.info(f"Received image for OCR, size: {len(contents)} bytes")
        
        extracted_data = await run_in_threadpool(ocr_service.extract_cccd_info, contents, side=side)
        
        # Mặt sau thường không có số CCCD; chỉ cần đọc được ít nhất một trường.
        has_data = any(value is not None and str(value).strip() for value in extracted_data.values())
        error_code = 0 if has_data else 1
        error_message = "" if error_code == 0 else "Không tìm thấy thông tin trên ảnh CCCD"
        
        response = {
            "errorCode": error_code,
            "errorMessage": error_message,
            "data": [extracted_data] if error_code == 0 else []
        }
        
        return response
    except Exception as e:
        logger.error("Error processing image: %s", type(e).__name__)
        return {
            "errorCode": 2,
            "errorMessage": "Không xử lý được ảnh CCCD. Vui lòng chụp lại hoặc thử lại sau.",
            "data": []
        }

@app.get("/health")
def health_check():
    return {"status": "ok"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8000)
