# Kế hoạch tối ưu CPU của ai-service

Trạng thái: **kế hoạch, chưa làm** (lập 2026-11-11).

## Vấn đề

Đo trên máy dev (11 nhân, 18 GB RAM), lúc chỉ có một camera Tapo thật (172.20.10.3) và
một camera seed bị lỗi:

| Đo | Số liệu |
|---|---|
| `srp-ai-service` (6 lần chụp `docker stats`) | 340–790% CPU, tức chiếm 3–8 nhân liên tục |
| VM của Docker | khoảng 243% CPU, chiếm 1,4 GB RAM |
| Tải trung bình của máy | 8–10, đã swap khoảng 3 triệu lần |
| Kafka (đo CPU tích lũy 20 s) | trung bình khoảng 3%, **không phải vấn đề** |

Máy ì phần lớn vì ai-service. API thường của các dịch vụ Java chỉ mất 10–130 ms.

## Nguyên nhân (từ `camera_worker.py`, `face_service.py`)

1. **Giải mã mọi khung hình.** `_doc()` gọi `cap.grab()` liên tục để xả bộ đệm, mà với
   FFmpeg thì `grab()` đã giải mã H.264. Camera phát 15–25 khung/giây ở `stream1`
   (2K/1080p), nên mọi khung đều bị giải mã dù chỉ xử lý 2 khung/giây.
2. **Nén JPEG rồi giải nén lại.** `_xu_ly()` gọi `cv2.imencode(".jpg", khung)` ở độ phân
   giải đầy đủ rồi đưa bytes cho `nhan_dang_anh()`, hàm này lại giải mã ra ảnh. Tốn CPU
   hai lần và thêm nhiễu nén.
3. **Số luồng không giới hạn.** OpenCV tự mở 11 luồng (`cv2.getNumThreads()`). Hai phiên
   ONNX Runtime (InsightFace và anti-spoof) dùng `CPUExecutionProvider` không đặt
   `intra_op_num_threads`, nên mỗi phiên cũng lấy đủ số nhân. Mấy nhóm luồng giành nhau CPU.
4. **Camera lỗi bị thử lại mỗi 10 giây.** `BACKOFF_GIAY = (1, 2, 5, 10)` rồi giữ 10 giây.
   Camera seed "Hầm xe" trỏ vào mediamtx đã tắt, nên cứ 10 giây lại mở RTSP một lần
   (`DESCRIBE failed: 404`).

Bước phát hiện mặt luôn thu khung về 640×640 (`det_size=(640, 640)`). Bước nhận ra là ai
(ArcFace) và chống ảnh giả thì cắt mặt từ **khung gốc**: độ phân giải đầu vào chỉ ảnh
hưởng tới người đứng xa camera.

## Thứ tự làm

Làm theo từng bước, đo lại sau mỗi bước. Bước sau chỉ làm khi bước trước chưa đủ.

### Bước 0: đo mốc (bắt buộc trước khi sửa)

- **CPU:** đọc tick CPU tích lũy của tiến trình uvicorn trong `/proc/<pid>/stat` cách nhau
  60 giây, không dùng một lần chụp `docker stats` (đã từng chụp trúng nhịp vọt của Kafka
  và kết luận sai).
- **Độ trễ:** từ `frameTs` trong `ai.recognition` tới lúc access-service ghi lượt ra vào.
  Lấy p50 và p90 của 20 lượt đi qua cổng.
- **Chất lượng:** chạy `eval/danh_gia_nguong.py` lấy EER, FAR và FRR tại ngưỡng đang dùng.
  Lưu kết quả để so sánh.

### Bước 1: không đổi chất lượng (làm trước)

| # | Việc | Chỗ sửa | Dự kiến |
|---|---|---|---|
| 1.1 | Truyền thẳng mảng ảnh cho nhận dạng, bỏ nén/giải nén JPEG: thêm `nhan_dang_khung(engine, khung)` cạnh `nhan_dang_anh`, hai hàm dùng chung phần còn lại | `camera_worker.py`, `face_routes.py` | giảm vừa; chất lượng không đổi hoặc tốt hơn |
| 1.2 | Đặt số luồng: `cv2.setNumThreads(2)`, `intra_op_num_threads=2` cho hai phiên ONNX, biến `OMP_NUM_THREADS=2`; cho chỉnh qua biến môi trường | `face_service.py`, `anti_spoof.py`, `Dockerfile` | giảm tranh chấp; kết quả giống hệt |
| 1.3 | Giãn thử lại: `BACKOFF_GIAY = (1, 2, 5, 10, 30, 60)` | `camera_worker.py` | bớt mở RTSP vô ích |
| 1.4 | Hạ FPS phát của camera trong app Tapo (vd 15 → 10) | cấu hình camera, không sửa code | giảm giải mã khoảng 1/3; xem trực tiếp kém mượt hơn |
| 1.5 | Tắt camera seed "Hầm xe" trên `/security/cua` khi không dùng | dữ liệu dev | hết lỗi 404 lặp lại |

Kiểm: `pytest tests/test_camera_worker.py tests/test_face_routes.py`. Thêm test cho
`nhan_dang_khung` (cùng một ảnh cho ra cùng kết quả với `nhan_dang_anh`). Đo lại như
Bước 0, so độ trễ và EER với mốc.

### Bước 2: giới hạn trần (khi Bước 1 chưa đủ)

| # | Việc | Ảnh hưởng |
|---|---|---|
| 2.1 | Giới hạn container `cpus: 3` trong `docker-compose.yml` và lệnh `docker run` trong ghi chú dev | Độ chính xác không đổi, nhưng mỗi khung xử lý lâu hơn nên mở cửa có thể trễ hơn. Siết quá thì việc giải mã không theo kịp camera và hình bị trễ dần. Đo độ trễ p90, chọn mức vẫn dưới khoảng 1,5 s |
| 2.2 | Biến `CAMERA_WORKERS=0` cho phiên dev không làm camera | Mất tính năng tự nhận diện qua camera. Kiosk quét mặt vẫn chạy |

### Bước 3: luồng độ phân giải thấp (có ảnh hưởng chất lượng)

Chỉ làm nếu sau Bước 1–2 vẫn nặng.

- Worker đọc `stream2` qua go2rtc. Giao diện web vẫn xem `stream1`.
- Trong app Tapo, đặt `stream2` ở **1280×720, không dùng 640×360**: tính năng chống ảnh
  giả cần mặt đủ nét.
- **Kiểm chất lượng trước khi chốt:** thu nhỏ ảnh probe trong bộ eval về độ phân giải
  tương ứng rồi chạy lại `danh_gia_nguong.py`. Chụp thêm ở 1, 2 và 3 mét. Chỉ chuyển
  nếu FRR ở khoảng cách cổng không tăng quá mức chấp nhận, và liveness vẫn tách được ảnh
  in, ảnh trên màn hình.

### Không làm

- **Nâng ngưỡng phát hiện chuyển động** (`CAMERA_NGUONG_CHUYEN_DONG`): người đi chậm
  hoặc đứng yên bị bỏ qua tới 2 giây (`XU_LY_TOI_THIEU_GIAY`), đổi lại không được bao nhiêu.
- **Giới hạn CPU cho Kafka:** đo trung bình chỉ khoảng 3%.

## Tiêu chí xong

- CPU trung bình của ai-service khi có 1 camera thật dưới khoảng 150% (1,5 nhân).
- Độ trễ từ khung hình tới lượt ra vào: p90 không tăng quá 20% so với mốc.
- EER, FAR và FRR trên bộ eval không xấu đi (Bước 1–2), hoặc nằm trong mức đã chấp nhận
  (Bước 3).
