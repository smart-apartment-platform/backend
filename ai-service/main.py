import logging
from fastapi import FastAPI, UploadFile, File, Form, HTTPException
from ocr_service import OcrService

import db
import face_routes

# Set up logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI(title="AI Service for SRP", version="1.0")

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
        
        extracted_data = ocr_service.extract_cccd_info(contents, side=side)
        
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
        logger.error(f"Error processing image: {e}", exc_info=True)
        return {
            "errorCode": 2,
            "errorMessage": f"Lỗi hệ thống: {str(e)}",
            "data": []
        }

@app.get("/health")
def health_check():
    return {"status": "ok"}

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8000)
