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

## Đánh giá chống giả mạo — `danh_gia_liveness.py`

Đo lớp liveness (MiniFASNetV2, cùng model production) theo ISO/IEC 30107-3. Dùng chung
thư mục dữ liệu với đánh giá ngưỡng, thêm `spoof/<loại tấn công>/`:
```
data/P01/probe/            ảnh THẬT (dùng luôn tập probe ở trên)
data/P01/spoof/in/         ảnh in giấy, chụp lại qua webcam cổng
data/P01/spoof/man_hinh/   ảnh hiển thị trên điện thoại / máy tính bảng
data/P01/spoof/video/      video phát lại (.mp4 tự trích 2 khung/giây, --fps để đổi)
```
Tên thư mục con của `spoof/` chính là tên loại tấn công trong báo cáo (thêm loại mới
không cần sửa code).

```bash
docker exec srp-ai-service python /app/eval/danh_gia_liveness.py --data /app/eval/data
```
Tham số: `--liveness 0.60` (ngưỡng hiện hành của `access-service`), `--fps 2`, `--out <dir>`.

Kết quả: `liveness_tom_tat.txt`, `liveness_diem.csv`, `liveness_phan_bo.png` (nếu có matplotlib).

- **APCER** (theo từng loại): tỉ lệ mẫu **giả** được chấp nhận là thật → càng thấp càng an toàn.
  Báo cáo cả **APCER_max** = loại tấn công tệ nhất (cách báo cáo chuẩn).
- **BPCER**: tỉ lệ người **thật** bị coi là giả → càng thấp càng tiện.
- Ngưỡng gợi ý: thấp nhất đạt APCER_max ≤ 5% / ≤ 1%, và điểm cân bằng APCER_max = BPCER.

## Mốc tham chiếu công khai — LFW

`chuan_bi_lfw.py` xếp bộ LFW (ảnh báo chí, ~5.7k người) thành cấu trúc `folders`:
200 người có ≥ 4 ảnh, 2 ảnh đăng ký + tối đa 4 ảnh thử mỗi người, chọn ngẫu nhiên có seed.
```bash
curl -L -o eval/_lfw/lfw.tgz https://ndownloader.figshare.com/files/5976018
python eval/chuan_bi_lfw.py --tgz eval/_lfw/lfw.tgz --out eval/_lfw/data
python eval/danh_gia_nguong.py --mode folders --data eval/_lfw/data --out eval/ket_qua_lfw
```
Kết quả đã chạy nằm trong [`ket_qua_lfw/`](ket_qua_lfw/) (chỉ số liệu, không ảnh).

**Kết quả 2026-10-05** (buffalo_l, CPU; 196 người hợp lệ, 350 ảnh enroll, 532 ảnh thử,
532 cặp cùng người, 103.740 cặp khác người; 136 ảnh bị bỏ vì có 0 hoặc ≥ 2 mặt):

| Chỉ số | Giá trị |
|---|---|
| Rank-1 | 99,25% |
| EER | 0,75% (ngưỡng ≈ 0,17) |
| Ngưỡng @ FAR ≤ 0,1% | 0,22 (FRR 0,75%) |
| Điểm khác người cao nhất | 0,356 |
| Với ngưỡng hiện hành 0,55 / 0,40 | người thật: 96,1% cho qua · 3,2% hỏi bảo vệ · 0,8% từ chối; mạo danh lọt: **0%** |

Đọc: trên ảnh chất lượng tốt, hai phân bố tách hẳn nhau và ngưỡng hiện hành **dư an
toàn** (mạo danh cao nhất 0,356 < 0,40). Ở camera cổng thật, điểm cùng người sẽ thấp hơn
(ví dụ cặp ảnh mẫu `tests/fixtures/nguoi_a_*` chỉ đạt 0,67), nên tỉ lệ "hỏi bảo vệ" dự
kiến tăng — cần bộ ảnh tự chụp để quyết định có hạ ngưỡng hay không.
Dùng làm **mốc so sánh** trong khóa luận: "trên ảnh chất lượng tốt (LFW) model đạt …, ở
điều kiện camera cổng thật đạt …". LFW **không** dùng để đánh giá liveness (toàn ảnh
chụp lại).

## Giới hạn

- Cần **≥ ~10 người**, mỗi người vài ảnh, mới có ROC/EER đáng tin. 1–2 người chỉ kiểm
  được luồng chạy.
- Ngưỡng tối ưu trên bộ ảnh tự chụp có thể **lệch điều kiện triển khai** (camera, ánh
  sáng khác) — báo cáo cần nêu cảnh báo này.
- Ngưỡng **liveness** phụ thuộc mạnh vào camera và ánh sáng: phải chụp ảnh giả qua
  **đúng webcam dùng ở cổng**, nếu không số liệu không chuyển sang triển khai được.
