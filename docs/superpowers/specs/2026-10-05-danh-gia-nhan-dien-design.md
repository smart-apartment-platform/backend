# Đánh giá thực nghiệm nhận diện khuôn mặt và chống giả mạo

**Ngày:** 2026-10-05
**Phạm vi:** mục 1 của `docs/y-tuong-nhan-dang-anh.md` — công cụ để chương thực nghiệm có số liệu:
ngưỡng nhận diện (FAR/FRR/EER) và ngưỡng chống giả mạo (APCER/BPCER), cộng mốc tham chiếu trên LFW.
Không gồm việc thu dữ liệu thật (nhóm tự chụp) và không đổi ngưỡng production.

## 1. Hiện trạng

`ai-service/eval/` (README, hướng dẫn chụp, `danh_gia_nguong.py`) do phiên trước viết, **chưa commit**. Lỗi:
- Dòng 1 `co"""` → script không chạy được.
- `quet_nguong` quét mọi điểm làm ngưỡng, mỗi ngưỡng tính lại `mean` trên toàn mảng → O(n·m); với LFW
  (~10⁶ cặp khác người) không chạy xong.
- Tóm tắt nhắc tham số `--spoof-dir` không tồn tại.
- Không có đánh giá liveness (README tự ghi giới hạn này).

## 2. Thay đổi

### 2.1 `danh_gia_nguong.py`
- Sửa dòng 1.
- `quet_nguong(genuine, impostor)` tính vector hóa: sắp xếp hai mảng, `np.searchsorted` cho mọi ngưỡng
  cùng lúc. Giữ nguyên định nghĩa: FAR = tỉ lệ impostor `>= t`; FRR = tỉ lệ genuine `< t`. Giữ kiểu trả
  về `list[(t, far, frr)]` để `tim_eer`, `nguong_tai_far`, `ve_bieu_do` không phải đổi.
- Biểu đồ ROC tỉa còn ≤ 2000 điểm khi bảng lớn.
- Dòng gợi ý cuối tóm tắt trỏ sang `danh_gia_liveness.py`.

### 2.2 `danh_gia_liveness.py` (mới)
- Dữ liệu (mở rộng cấu trúc `folders` sẵn có):
  ```
  data/P01/probe/*.jpg                 ảnh THẬT (bona fide) — đã có cho đánh giá ngưỡng
  data/P01/spoof/in/*.jpg              ảnh in giấy chụp qua webcam cổng
  data/P01/spoof/man_hinh/*.jpg        ảnh hiển thị trên điện thoại / máy tính bảng
  data/P01/spoof/video/*.mp4|*.jpg     video phát lại trên màn hình (mp4 tự trích 2 khung/giây)
  ```
  Tên thư mục con của `spoof/` là **loại tấn công** (không cố định 3 loại).
- Điểm liveness lấy từ `FaceService.detect` (cùng model production); ảnh không đúng một mặt bị bỏ qua
  kèm lý do, giống script ngưỡng.
- Chỉ số (ISO/IEC 30107-3), "chấp nhận là thật" khi `liveness >= t`:
  - **APCER(loại, t)** = tỉ lệ mẫu giả của loại đó được chấp nhận; **APCER_max** = lớn nhất qua các loại.
  - **BPCER(t)** = tỉ lệ mẫu thật bị coi là giả.
- Báo cáo `liveness_tom_tat.txt`: số mẫu theo loại; APCER từng loại + BPCER tại ngưỡng hiện hành (0.60,
  đổi bằng `--liveness`); ngưỡng thấp nhất đạt APCER_max ≤ 5% và ≤ 1% kèm BPCER; điểm cân bằng
  APCER_max = BPCER. `liveness_diem.csv`: từng mẫu (người, loại, tệp/khung, điểm). Biểu đồ phân bố theo
  loại nếu có matplotlib.
- Hàm tính toán thuần numpy, tách khỏi phần nạp model → test được không cần model.

### 2.3 `chuan_bi_lfw.py` (mới) + mốc tham chiếu
- Giải nén `lfw.tgz` (tải từ figshare, cùng nguồn scikit-learn dùng), chọn người có ≥ 4 ảnh, giới hạn
  `--so-nguoi` (mặc định 200) và `--toi-da-anh` (mặc định 6), xếp vào cấu trúc `folders` (2 enroll,
  còn lại probe), chọn ngẫu nhiên có `--seed`.
- Chạy `danh_gia_nguong.py` trên bộ này, ghi kết quả vào `eval/ket_qua_lfw/` **có commit** (chỉ số liệu,
  không ảnh) để khóa luận trích dẫn.
- LFW là ảnh báo chí chụp lại → **không dùng cho liveness**; README ghi rõ.

### 2.4 Tài liệu và git
- `.gitignore` của ai-service: chặn `eval/data/`, `eval/_lfw/`, `eval/ket_qua/`, `__pycache__`.
- README: thêm phần liveness và LFW; hướng dẫn chụp: thêm mục chụp 3 loại tấn công qua đúng webcam cổng
  (5–10 người, cùng khoảng cách/góc như người thật).

## 3. Kiểm thử
- `tests/test_danh_gia_metrics.py` (không cần model): FAR/FRR/EER/ngưỡng@FAR trên dữ liệu tổng hợp; bản
  vector hóa trả kết quả **giống hệt** bản cũ trên mảng ngẫu nhiên; APCER/BPCER/ngưỡng@APCER/điểm cân
  bằng; tách loại tấn công theo thư mục.
- Chạy thật: `danh_gia_nguong.py` hết bộ LFW; `danh_gia_liveness.py` trên fixtures + vài ảnh giả tự tạo
  (ảnh in mô phỏng) để kiểm luồng và định dạng báo cáo.
