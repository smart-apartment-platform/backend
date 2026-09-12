import logging
from fastapi import FastAPI, UploadFile, File, HTTPException
from ocr_service import OcrService

# Set up logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI(title="AI Service for SRP", version="1.0")

# Initialize OCR service globally (loads model into memory)
ocr_service = OcrService()

@app.post("/api/v1/ai/ocr/cccd")
async def ocr_cccd(image: UploadFile = File(...)):
    """
    Receives an image of CCCD and returns extracted text in FPT.AI compatible format.
    """
    if not image.content_type.startswith("image/"):
        raise HTTPException(status_code=400, detail="File is not an image")
        
    try:
        contents = await image.read()
        logger.info(f"Received image for OCR, size: {len(contents)} bytes")
        
        extracted_data = ocr_service.extract_cccd_info(contents)
        
        # Check if ID was found to determine success
        error_code = 0 if extracted_data.get("id") else 1
        error_message = "" if error_code == 0 else "Không tìm thấy số CCCD"
        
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
