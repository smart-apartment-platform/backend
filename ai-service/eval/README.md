# Đánh giá ngưỡng nhận diện khuôn mặt

Công cụ thực nghiệm cho chương đánh giá của khóa luận: chạy pipeline **thật**
(`FaceService.detect`, cùng model `buffalo_l` như production) trên một bộ ảnh có
nhãn, rồi tính các chỉ số để **chọn ngưỡng dựa trên số liệu** thay vì chọn tay.

Không đụng Postgres: vector đã chuẩn hóa L2 nên similarity = tích vô hướng, so sánh
trong bộ nhớ bằng numpy.

## Dữ liệu đầu vào

**KHÔNG commit ảnh người thật lên git** (xem `.gitignore` gốc). Cần sự đồng thuận
của người được chụp. Hướng dẫn chụp chi tiết + mẫu bảng đồng thuận:
[HUONG_DAN_CHUP_DU_LIEU.md](HUONG_DAN_CHUP_DU_LIEU.md).

Hai cách tổ chức:

### Cách `folders` (khuyến nghị cho bộ thật)
Tách rõ tập đăng ký (vào gallery) và tập thử (giữ riêng — tránh "chấm bài mình làm"):
```
data/
  nguyen_van_an/
    enroll/  an_1.jpg an_2.jpg an_3.jpg
    probe/   an_4.jpg an_5.jpg
  tran_thi_binh/
    enroll/  binh_1.jpg ...
    probe/   binh_2.jpg ...
```

### Cách `flat` (nhanh, hợp với fixtures sẵn có)
Tên người = phần trước dấu `_` cuối; `--enroll-k` quyết định tách:
```
data/  nguoi_a_1.jpg  nguoi_a_2.jpg  nguoi_b_1.jpg ...
```

Mỗi ảnh phải có **đúng một mặt**; ảnh nhiều mặt / không mặt / mờ bị bỏ qua kèm lý do
(giống ràng buộc của `/face/enroll`).

## Chạy

Trong container `srp-ai-service` (có sẵn model + thư viện):
```bash
docker cp ai-service/eval srp-ai-service:/app/eval
docker cp <thu_muc_anh> srp-ai-service:/app/eval/data
docker exec srp-ai-service python /app/eval/danh_gia_nguong.py \
    --data /app/eval/data --mode folders
```

Tham số: `--mode {flat,folders}`, `--enroll-k N` (flat), `--auto-allow 0.55`,
`--ask-guard 0.40` (mặc định giống `access-service`), `--out <dir>`.

## So sánh mô hình (`buffalo_l` vs `antelopev2`)

Chạy **cùng bộ ảnh, cùng cách chấm** cho nhiều mô hình để có số liệu bảo vệ lựa chọn
mô hình trong khóa luận:
```bash
python eval/danh_gia_nguong.py --data <thu_muc_anh> --mode folders \
    --so-sanh buffalo_l,antelopev2
```
- Mỗi mô hình có thư mục kết quả riêng `ket_qua/<model>/` (đủ bộ file như bên dưới),
  thêm `ket_qua/so_sanh.txt`: bảng EER, ngưỡng EER, FRR tại FAR 1% / 0,1%, Rank-1,
  độ tách biệt điểm (TB cùng người − TB khác người) và **ms/ảnh** trên CPU.
- `antelopev2` (SCRFD-10G + ArcFace **ResNet-100** train trên Glint360K) tự tải về
  `~/.insightface/models/` lần đầu (~350 MB). Bộ phát hiện mặt giống `buffalo_l`, nên
  chênh lệch chủ yếu đến từ mô hình nhận diện (ResNet-50/WebFace600K so với ResNet-100/Glint360K).
- Chỉ so bằng chỉ số **không phụ thuộc ngưỡng**. Ngưỡng `--auto-allow`/`--ask-guard` hiện
  tại chỉnh cho `buffalo_l`; mô hình khác có phân bố điểm khác nên phải chọn ngưỡng lại
  từ `tom_tat.txt` của chính nó.
- `ms/ảnh` bỏ lần gọi đầu (khởi tạo onnxruntime), gồm phát hiện + trích vector + chống
  giả mạo. Đo trên máy nào thì chỉ đúng cho máy đó — ghi rõ cấu hình khi đưa vào báo cáo.
- Chạy một mô hình lẻ: `--model antelopev2`.
- Đổi mô hình ở production **không** chỉ là đổi tên: vector khác không gian, phải đăng
  ký lại khuôn mặt toàn bộ cư dân.
- Giấy phép: mô hình huấn luyện sẵn của InsightFace chỉ cho **nghiên cứu phi thương mại**.

## Kết quả (thư mục `ket_qua/`)

| File | Nội dung |
|---|---|
| `diem_so.csv` | Điểm từng ảnh thử: genuine, impostor cao nhất, rank-1 đúng/sai, liveness |
| `tom_tat.txt` | EER + ngưỡng EER, ngưỡng tại FAR ≤ 1% / 0.1%, rank-1, phân rã 3 băng cho người thật & mạo danh |
| `roc.png`, `phan_bo_diem.png` | Nếu cài `matplotlib` (không bắt buộc) |

## Đọc số liệu

- **FAR** (False Accept Rate): tỉ lệ người lạ bị nhận nhầm thành cư dân → càng thấp càng an toàn.
- **FRR** (False Reject Rate): tỉ lệ cư dân thật bị từ chối → càng thấp càng tiện.
- **EER**: điểm FAR = FRR, dùng so sánh model/cấu hình với nhau bằng một con số.
- **Rank-1**: tỉ lệ đoán đúng người gần nhất (nhận diện closed-set).
- **Phân rã 3 băng**: với ngưỡng hiện tại, bao nhiêu % người thật được cho qua / phải hỏi
  bảo vệ / bị từ chối; và bao nhiêu % mạo danh **lọt** qua băng cho qua.

## Giới hạn

- Cần **≥ ~10 người**, mỗi người vài ảnh, mới có ROC/EER đáng tin. 1–2 người chỉ kiểm
  được luồng chạy.
- Ngưỡng tối ưu trên bộ ảnh tự chụp có thể **lệch điều kiện triển khai** (camera, ánh
  sáng khác) — báo cáo cần nêu cảnh báo này.
- Ngưỡng **liveness** cần thêm ảnh giả (ảnh in / màn hình) mới định được; bản này chỉ
  in phân bố liveness của ảnh thật.
