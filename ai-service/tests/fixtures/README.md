# Ảnh mẫu cho test nhận diện khuôn mặt

Không commit ảnh người thật lên repo. Tự chụp và đặt vào đây trước khi chạy test:

| Tên file | Nội dung |
|---|---|
| `nguoi_a_1.jpg` | Người A, chụp chính diện, đủ sáng |
| `nguoi_a_2.jpg` | Người A, góc khác hoặc lần chụp khác |
| `nguoi_b_1.jpg` | Người B — một người KHÁC |
| `hai_mat.jpg`   | Hai người trong cùng một khung hình |
| `anh_in_a.jpg`  | Chụp lại một tấm ảnh in hoặc màn hình điện thoại đang hiện ảnh người A |

Thiếu file nào thì test tương ứng tự bỏ qua (skip) kèm lý do, không làm hỏng cả bộ.
