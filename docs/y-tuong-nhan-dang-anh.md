# Backlog — Nhận dạng ảnh (khuôn mặt, CCCD, camera)

**Lập ngày:** 2026-10-05, sau đợt kiểm tra toàn bộ luồng nhận diện khuôn mặt trên `main`.
**Cách dùng:** làm dần từ trên xuống; xong mục nào thì đánh dấu `[x]` và ghi link PR/spec bên cạnh.
Mỗi mục lớn đi qua spec → plan → triển khai như các tính năng khác (`docs/superpowers/`).

---

## Hiện trạng (để đối chiếu khi làm)

| Chức năng | Công nghệ | File chính |
|---|---|---|
| Nhận diện khuôn mặt 1:N ở cổng | InsightFace `buffalo_l` (SCRFD + ArcFace, vector 512), pgvector + HNSW | `ai-service/face_service.py`, `face_repository.py` |
| Chống giả mạo (liveness) | MiniFASNetV2, thụ động, 1 khung hình | `ai-service/anti_spoof.py` |
| Đăng ký khuôn mặt có hướng dẫn | 3–5 ảnh, đo yaw / độ sáng / chất lượng (`/face/check`) | `ai-service/face_routes.py`, FE `DangKyKhuonMat.tsx` |
| Quyết định ở cổng | ≥ 0.55 cho qua · 0.40–0.55 bảo vệ chốt · < 0.40 từ chối · liveness ≥ 0.60 · chống trùng 30 s | `access-service/.../application.yml` (`face.threshold.*`) |
| OCR CCCD | PaddleOCR + nắn phối cảnh + Otsu + bộ chọn cách đọc tiếng Việt | `ai-service/ocr_service.py`, `vietnamese_reader.py` |

**Điểm yếu đã thấy khi chạy thật (2026-10-05):**
- Ngưỡng đặt tay, chưa có số liệu; cặp ảnh cùng người chỉ đạt similarity 0.67 (cách ngưỡng 0.12).
- Quyết định theo từng khung hình → kết quả dao động; nhật ký FE ghi 9 dòng / 4 giây (server chỉ ghi 1 lượt).
- Liveness chưa thử với video phát lại / ảnh in chất lượng cao.
- OCR CCCD không có test hay bộ đánh giá nào.
- CPU, ~2 khung/giây — đủ 1 cổng, không đủ nhiều camera.

---

## Ưu tiên 1 — Nên làm ngay (giá trị cao, công sức thấp)

- [ ] **1. Chương đánh giá thực nghiệm (FAR/FRR, chọn ngưỡng có căn cứ)**
  - Thu 15–20 người × ~10 ảnh: sáng/tối, đeo kính, khẩu trang, nghiêng mặt (theo `ai-service/eval/HUONG_DAN_CHUP_DU_LIEU.md`).
  - Chạy `ai-service/eval/danh_gia_nguong.py` → ROC, FAR/FRR, EER; cập nhật `face.threshold.*` theo kết quả.
  - Bộ tấn công nhỏ (ảnh in, màn hình điện thoại, video phát lại) → đo APCER/BPCER cho liveness.
  - *Lưu ý:* dữ liệu khuôn mặt là dữ liệu nhạy cảm — xin đồng ý bằng văn bản, không commit ảnh vào git.

- [ ] **2. Đọc mã QR trên CCCD gắn chip (thay OCR làm đường chính)**
  - QR trên CCCD mới chứa số CCCD, họ tên, ngày sinh, giới tính, địa chỉ, ngày cấp → gần như chính xác tuyệt đối.
  - FE đã có `jsqr`; giữ OCR làm dự phòng cho CCCD cũ / ảnh mờ.
  - Đưa vào khóa luận bảng so sánh độ chính xác QR vs OCR.

- [ ] **3. Gộp nhiều khung hình trước khi quyết định**
  - Lấy 3–5 khung trong 1–2 giây, dùng trung vị similarity + liveness rồi mới chốt.
  - Đồng thời sửa nhật ký `/quet-mat` ghi một dòng mỗi khung hình → một dòng mỗi lượt.

## Ưu tiên 2 — Điểm nhấn kỹ thuật

- [ ] **4. Đối chiếu ảnh chân dung CCCD với khuôn mặt đăng ký (xác minh 1:1, eKYC)**
  - Lúc đăng ký: selfie phải khớp ảnh trên CCCD → nối OCR/QR với nhận diện thành một luồng xác minh danh tính.
  - Dùng lại model ArcFace sẵn có.

- [ ] **5. Liveness chủ động chỉ ở vùng nghi ngờ**
  - Khi liveness sát ngưỡng hoặc similarity rơi vào vùng chờ chốt → yêu cầu chớp mắt / quay đầu (landmark InsightFace).
  - Người hợp lệ không bị chậm; tăng mạnh khả năng chống giả mạo.

- [ ] **6. Tự cập nhật mẫu khuôn mặt**
  - Lượt quét rất chắc (similarity > 0.75, liveness cao) được thêm vào bộ mẫu, có giới hạn số mẫu.
  - Thích nghi khi đổi tóc / đeo kính. Phải chống "đầu độc" mẫu (chỉ nhận khi liveness cao, giới hạn tần suất).

## Ưu tiên 3 — Mở rộng (nếu còn thời gian)

- [ ] **7. Nhận diện biển số xe ở cổng hầm** — YOLO phát hiện biển + PaddleOCR → đối chiếu danh sách xe đã đăng ký (đã có quản lý phương tiện + màu biển). Cần dữ liệu biển Việt Nam.
- [ ] **8. Camera phát hiện khói/lửa, người té ngã → tự tạo ca khẩn cấp** — kiến trúc đã sẵn (`emergency.events`); khó đảm bảo độ chính xác, phù hợp làm "hướng phát triển" trong khóa luận.
- [ ] **9. Mục tuân thủ Nghị định 13/2023 về bảo vệ dữ liệu cá nhân** — trình bày cơ chế đồng ý, xóa khuôn mặt, lưu trữ 30 ngày sẵn có. Ít công, ghi điểm.

## Lỗi nhỏ đã biết (sửa kèm khi đụng tới)

- [ ] Nhật ký `/quet-mat` ghi một dòng mỗi khung hình (gộp vào mục 3).
- [ ] Gửi file ảnh hỏng → access trả 503 "dịch vụ không phản hồi" thay vì báo ảnh không đọc được (`FaceScanService.goiAiNhanDang` bắt chung `RestClientException`; ai-service trả 422).
- [ ] `GET /residents/me/faces` luôn trả `qualityAvg: 0.0`.
- [ ] Không có kiểm tra phiên bản giữa các service — container ai-service cũ thiếu `/face/check` mà không ai biết.
