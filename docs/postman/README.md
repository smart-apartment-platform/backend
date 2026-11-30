# Postman collection — Smart Residence Platform

Bộ request gọi API SRP qua gateway `http://localhost:8080/api/v1` (gateway cắt `/api/v1/<dịch vụ>` rồi chuyển tiếp, ví dụ `/api/v1/residence/apartments` → residence-service `/apartments`).

| Tệp | Nội dung |
|---|---|
| `SRP.postman_collection.json` | Collection (schema v2.1): 208 request, trong đó 59 ca lỗi |
| `SRP-local.postman_environment.json` | Environment `SRP local` (dev, gateway `:8080`): tài khoản do `tools/seed` tạo, căn `S1-101` |
| `SRP-demo.postman_environment.json` | Environment `SRP demo` (bộ docker `srp-demo` qua nginx `:80`): tài khoản `postman.*`, căn `S1-502` |

## Chuẩn bị

1. Dựng backend (gateway + 5 dịch vụ). AI Agent cần agent-service có khóa LLM.
2. Tài khoản và căn hộ lấy từ environment (`managerUsername`, `securityUsername`, `residentUsername`, `apartmentCode`):
   - **local**: chạy `node tools/seed/index.mjs`, dùng `huong.tran` (MANAGER), `hung.le` (SECURITY), `hai.nguyen` (RESIDENT, căn `S1-101`).
   - **demo**: dùng `postman.quanly`, `postman.baove`, `postman.cudan` (căn `S1-502`), tạo một lần bằng admin qua `POST /identity/users`, cùng mật khẩu seed. Quản lý được cấp đủ quyền MANAGER.
   - Mật khẩu `admin` lấy từ `backend/identity-service/src/main/resources/db/migration/V2__auth.sql`; mật khẩu tài khoản seed lấy từ `SEED_PASSWORD` trong `tools/seed/lib.mjs`. Đây là mật khẩu DEV, đổi trong environment nếu máy bạn khác.

## Dùng trong Postman

1. **Import** cả hai tệp (File → Import).
2. Chọn environment **SRP local** hoặc **SRP demo** ở góc trên bên phải.
3. Chạy thư mục **Auth** trước: nó đăng nhập 4 vai trò, lưu `adminToken`, `managerToken`, `securityToken`, `residentToken` (và `accessToken` = token ADMIN, dùng làm Bearer mặc định của collection), đồng thời sinh dữ liệu ngẫu nhiên cho lần chạy (mã căn tạm `Z9-xxxx`, CCCD, biển số, kỳ hóa đơn 2040–2089...).
4. Sau đó chạy từng thư mục dịch vụ. Mỗi thư mục chọn token theo vai trò (ghi đè auth ở thư mục / request). Request tạo mới lưu ID vào environment để các request sau (xem → sửa → xóa) dùng.
5. Mỗi dịch vụ có thư mục **Ca lỗi**: không token → 401, sai vai trò → 403, body sai → 400, ID không tồn tại → 404, trùng → 409 (và 410/422 nơi code có). Các test kiểm tra mã trạng thái và body là ProblemDetail (`status` + `title`/`detail`).
6. Thư mục **Đăng xuất** chạy CUỐI: đăng xuất tài khoản cư dân, token RESIDENT hết hiệu lực. Muốn chạy lại thì chạy lại **Auth**.

## Chạy bằng newman

```bash
npx newman run docs/postman/SRP.postman_collection.json \
  -e docs/postman/SRP-local.postman_environment.json \
  --delay-request 150
```

Chạy riêng một thư mục (sau Auth, cùng một lần chạy để giữ token):

```bash
npx newman run docs/postman/SRP.postman_collection.json \
  -e docs/postman/SRP-local.postman_environment.json \
  --folder Auth --folder Billing --delay-request 150
```

## Lưu ý

- **Rate limit**: gateway giới hạn 10 req/s, burst 20 cho mỗi người dùng (dùng `--delay-request`). Đăng nhập/đăng ký có hạn mức riêng theo IP: khoảng 10 lần liên tiếp rồi 1 lần mỗi 6 giây. Một lượt chạy đủ collection dùng 8 lần, nên chạy lại ngay có thể nhận 429; đợi khoảng 1 phút.
- **Khóa tài khoản**: ca lỗi "Đăng nhập sai mật khẩu" tăng bộ đếm sai của tài khoản cư dân lên 1 (khóa sau 5 lần sai liên tiếp). Lần đăng nhập đúng ở Auth sẽ đặt lại bộ đếm.
- **Dữ liệu để lại**: phần lớn bản ghi tạm được xóa ngay trong luồng (căn hộ, cư dân, hộ, xe, camera, tuần tra...). Còn lại: một hóa đơn của `apartmentCode` ở kỳ ngẫu nhiên năm 2040–2089 đã thu 100.000đ, một hợp đồng thuê đã chấm dứt, một sự cố đã đóng, một lượt ra vào thủ công, một thông báo cá nhân cho tài khoản cư dân, một hội thoại AI.
- **Ca tuần tra**: request ghi của tài khoản chỉ có vai trò SECURITY bị khóa ngoài ca, nên các thao tác ghi ở Access dùng token ADMIN; thư mục bảo vệ chỉ đọc.
- Không có request multipart (ảnh CCCD, khuôn mặt, nhập Excel, tải tệp tri thức) và MoMo; các API `/internal/**` bị gateway chặn nên không đưa vào.

## Kết quả chạy gần nhất

30/11/2026, bộ demo (`main@b20fa88`), newman 6.2.1: 208/208 request, 279/279 assertion pass (105×200, 23×201, 21×204, 14×400, 11×401, 15×403, 12×404, 5×409, 1×410, 1×422).
