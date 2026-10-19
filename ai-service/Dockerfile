FROM python:3.11-slim

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    PIP_NO_CACHE_DIR=1

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends libgl1 libglib2.0-0 libgomp1 \
       build-essential python3-dev \
    && rm -rf /var/lib/apt/lists/*

COPY requirements.txt ./
# insightface==0.7.3 khong co wheel linux/arm64 nen pip phai build tu nguon —
# can build-essential/python3-dev de bien dich. Lenh purge o duoi chi go khoi
# runtime (image van chat day bộ bien dich), vi layer Docker bat bien — go o
# layer sau chi an file bang whiteout marker, khong co lại layer truoc. De giam
# dung luong phai gop ca 3 buoc (cai, pip install, purge) vao mot RUN duy nhat
# hoac dung multi-stage build (chua lam).
RUN pip install --no-cache-dir -r requirements.txt \
    && apt-get purge -y --auto-remove build-essential python3-dev

# Vietnamese recognition preserves the tone marks that the Latin OCR model loses.
RUN apt-get update \
    && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-vie \
    && rm -rf /var/lib/apt/lists/*

# Pin trained data so rebuilding cannot silently change recognition behavior.
ADD https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/e12c65a915945e4c28e237a9b52bc4a8f39a0cec/vie.traineddata /opt/tessdata/vie.traineddata
ENV TESSDATA_PREFIX=/opt/tessdata

# Tai san model truoc, de container khoi dong khong phai cho tai ~280 MB.
RUN python -c "from insightface.app import FaceAnalysis; \
    a = FaceAnalysis(name='buffalo_l', providers=['CPUExecutionProvider']); \
    a.prepare(ctx_id=-1, det_size=(640, 640))"

# Model chong gia mao (anti-spoofing) la file nhi phan lon, khong commit vao
# git (*.onnx trong .gitignore). Ghim URL + kiem SHA-256 luc build, cung tien
# le voi vie.traineddata o tren, de build khong am tham dung mot file khac.
RUN mkdir -p models \
    && python -c "import urllib.request; urllib.request.urlretrieve( \
        'https://github.com/yakhyo/face-anti-spoofing/releases/download/weights/MiniFASNetV2.onnx', \
        'models/anti_spoof.onnx')" \
    && echo "b32929adc2d9c34b9486f8c4c7bc97c1b69bc0ea9befefc380e4faae4e463907  models/anti_spoof.onnx" | sha256sum -c -

COPY main.py ocr_service.py vietnamese_reader.py ./
COPY db.py schema.sql face_service.py face_repository.py face_routes.py anti_spoof.py camera_worker.py ./

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=10s --start-period=120s --retries=5 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://localhost:8000/health', timeout=5)"

CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
