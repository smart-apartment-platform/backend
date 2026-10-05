# Hướng dẫn chụp bộ ảnh cho thực nghiệm nhận diện khuôn mặt

Dành cho nhóm khóa luận khi đi thu thập ảnh. Mục tiêu: có bộ ảnh có nhãn, đủ đa dạng
để chạy [`danh_gia_nguong.py`](danh_gia_nguong.py) và chọn ngưỡng dựa trên số liệu
(ROC/EER/FAR-FRR). Bộ ảnh tốt quyết định chất lượng cả chương thực nghiệm — quan trọng
hơn bản thân đoạn code.

## 1. Quy mô cần đạt

| Thông số | Tối thiểu | Khuyến nghị |
|---|---|---|
| Số người | 10 | 15–20 |
| Ảnh / người | 6 | 8–10 |
| Tách enroll / probe | bắt buộc | 3–4 enroll + 4–6 probe |

Dưới 10 người thì ROC/EER gần như vô nghĩa về thống kê. Cần đa dạng **người** (giới
tính, độ tuổi, có/không kính, có/không râu) chứ không chỉ đa dạng ảnh của một người.

## 2. Hai loại ảnh phải phân biệt

Mô phỏng đúng hai thời điểm thật trong hệ thống:

- **enroll** — giống lúc cư dân *đăng ký* tại quầy: chính diện, đủ sáng, rõ, nghiêm túc.
  Đây là ảnh "chuẩn" đưa vào gallery.
- **probe** — giống lúc *đi qua cổng*: đa dạng và "đời thường" hơn (hơi nghiêng, ánh
  sáng khác, biểu cảm khác, ngày khác). Đây là ảnh dùng để thử.

> Nguyên tắc vàng: **ảnh enroll và probe của cùng người phải là các lần chụp KHÁC NHAU**
> (khác buổi càng tốt). Dùng lại cùng tấm ảnh cho cả hai là "chấm bài mình tự làm" →
> điểm ảo cao, báo cáo mất giá trị.

## 3. Điều kiện cần biến thiên (trải đều trong tập probe)

Mỗi người nên có probe rải qua vài điều kiện dưới đây, không dồn hết vào một kiểu:

| Nhóm | Biến thể cần có |
|---|---|
| Góc | chính diện, nghiêng trái/phải ~15–30°, hơi cúi/ngẩng |
| Ánh sáng | đủ sáng; thiếu sáng; ngược sáng (đứng trước cửa sổ) |
| Phụ kiện | có kính / không kính (nếu người đó đeo kính); mũ (nếu thực tế cổng cho đội) |
| Thời điểm | ít nhất 2 buổi khác nhau, lý tưởng là 2 ngày |
| Khoảng cách | gần (~0.5 m) và xa hơn (~1.5–2 m, giống đứng trước cổng) |

**Khẩu trang:** chỉ chụp bộ khẩu trang riêng nếu đề tài muốn đánh giá riêng tình huống
đó — đừng trộn lẫn vào tập chung, vì nó kéo điểm xuống và làm nhiễu kết luận.

## 4. Chất lượng mỗi ảnh (checklist)

- [ ] **Đúng một người** trong khung (ảnh nhiều mặt bị harness bỏ qua).
- [ ] Mặt đủ lớn — cạnh ngắn khuôn mặt **≥ ~160px** (ở xa thì zoom/tiến lại gần).
- [ ] Rõ nét, không nhòe do rung tay hoặc chuyển động.
- [ ] Mắt mở, không bị tóc/tay che quá nửa mặt.
- [ ] Không chỉnh sửa, không filter làm mịn da (làm sai đặc trưng).
- [ ] Định dạng `.jpg` / `.png`.

## 5. Quy ước thư mục & đặt tên (khớp harness)

Dùng **mã ẩn danh** (P01, P02…) thay cho tên thật trong tên thư mục/ảnh. Bảng ánh xạ
mã ↔ tên thật giữ riêng ngoài repo (xem mục 6).

```
data/
  P01/
    enroll/  P01_e1.jpg  P01_e2.jpg  P01_e3.jpg
    probe/   P01_p1.jpg  P01_p2.jpg  P01_p3.jpg  P01_p4.jpg
  P02/
    enroll/  ...
    probe/   ...
```

Nếu muốn chụp nhanh để test luồng, có thể để phẳng rồi dùng `--mode flat`
(xem [README](README.md)), nhưng bộ chính thức nên theo `folders` cho rõ ràng.

## 6. Riêng tư & pháp lý (bắt buộc)

- **KHÔNG commit ảnh người thật lên git.** `.gitignore` gốc đã chặn, nhưng vẫn phải tự
  kiểm trước khi `git add`.
- Lưu ảnh ở nơi an toàn (ổ cá nhân, không public cloud chia sẻ link).
- **Mỗi người phải ký bảng đồng thuận** (mục 7) trước khi chụp.
- Bảng ánh xạ mã ↔ tên (vd `P01 = Nguyễn Văn A`) lưu riêng, **không để chung** với ảnh,
  không commit.
- Cho phép người tham gia **rút lui và yêu cầu xóa** bất cứ lúc nào; xóa cả ảnh lẫn dòng
  trong bảng ánh xạ.
- Chỉ dùng ảnh cho **mục đích thực nghiệm khóa luận**, không dùng việc khác.

## 7. Mẫu bảng đồng thuận (sao chép, điền từng người)

```
BẢN ĐỒNG THUẬN THAM GIA THU THẬP DỮ LIỆU KHUÔN MẶT
(Phục vụ khóa luận: hệ thống kiểm soát ra vào chung cư thông minh)

Người thu thập / nhóm thực hiện: ......................................................
Trường / đơn vị: .....................................................................

Tôi tên là: ..........................................  Mã ẩn danh: P....
Đồng ý cho nhóm chụp và sử dụng ảnh khuôn mặt của tôi, với hiểu biết rằng:

  1. Ảnh chỉ dùng để thử nghiệm và đánh giá mô hình nhận diện trong khóa luận này.
  2. Ảnh KHÔNG được công bố, chia sẻ ra ngoài nhóm, hay đưa lên internet/repo công khai.
  3. Danh tính của tôi được thay bằng mã ẩn danh; bảng liên kết mã–tên lưu riêng, bảo mật.
  4. Tôi có thể rút lui và yêu cầu xóa toàn bộ ảnh của tôi bất cứ lúc nào, không cần lý do.
  5. Sau khi khóa luận hoàn tất / đến ngày ....../....../........, ảnh gốc sẽ được xóa.

Số ảnh được chụp hôm nay: ........      Ngày: ....../....../........

Chữ ký người tham gia: ....................   Chữ ký người thu thập: ....................
```

> Mẫu này là khung tham khảo. Nếu trường/khoa có quy định riêng về dữ liệu cá nhân,
> hãy theo quy định đó.

## 8. Chụp ảnh giả mạo (cho đánh giá chống giả mạo)

Mục tiêu: đo tỉ lệ ảnh giả **lọt** qua lớp liveness (APCER) theo từng kiểu tấn công.

| Thông số | Tối thiểu | Khuyến nghị |
|---|---|---|
| Số người làm "nạn nhân" bị giả mạo | 5 | 10 (lấy trong số người đã chụp ở trên) |
| Mẫu / loại / người | 5 ảnh | 10 ảnh hoặc 1 video ~10 giây |

**Bắt buộc chụp qua đúng webcam/máy dùng ở cổng**, cùng khoảng cách và góc như người thật
đứng trước cổng — liveness rất nhạy với camera, chụp bằng điện thoại khác sẽ cho số sai.

Ba loại tấn công (mỗi loại một thư mục con trong `spoof/`):

| Thư mục | Cách làm |
|---|---|
| `spoof/in/` | In ảnh chân dung (ảnh enroll) ra giấy A4/A5, cầm trước webcam; thử phẳng và hơi cong; đủ sáng |
| `spoof/man_hinh/` | Mở ảnh chân dung trên điện thoại / máy tính bảng, độ sáng tối đa, đưa trước webcam |
| `spoof/video/` | Phát video người đó (quay sẵn, có chớp mắt, quay đầu nhẹ) trên màn hình trước webcam; quay lại bằng webcam thành `.mp4` |

Mẹo: dùng màn `/quet-mat` hoặc phần mềm webcam để chụp/quay; video `.mp4` để nguyên, script
tự trích 2 khung/giây. Ảnh giả **cũng là dữ liệu cá nhân** — áp dụng mọi quy tắc ở mục 6.

```
data/P01/
  enroll/  probe/                      (như mục 5)
  spoof/in/        P01_in_1.jpg ...
  spoof/man_hinh/  P01_mh_1.jpg ...
  spoof/video/     P01_video_1.mp4
```

## 9. Chụp xong thì chạy

```bash
docker cp ai-service/eval srp-ai-service:/app/eval
docker cp data srp-ai-service:/app/eval/data
# Ngưỡng nhận diện (FAR/FRR/EER)
docker exec srp-ai-service python /app/eval/danh_gia_nguong.py \
    --data /app/eval/data --mode folders
# Chống giả mạo (APCER/BPCER)
docker exec srp-ai-service python /app/eval/danh_gia_liveness.py --data /app/eval/data
docker cp srp-ai-service:/app/eval/data/ket_qua ./ket_qua
```

Kết quả nằm trong `ket_qua/` (CSV điểm, `tom_tat.txt` với EER/ngưỡng, và biểu đồ nếu
có `matplotlib`). Đọc ý nghĩa các con số ở [README](README.md).
