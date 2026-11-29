# Vận hành bản demo — cài máy chủ, deploy, ngày bảo vệ

> Lắp đặt camera, ESP32 và mạng: xem `docs/trien-khai-tai-cho.md`.
> Vì sao làm thế này: xem `docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md`.

## 1. Cài máy chủ lần đầu

Cần: Docker với Compose ≥ 2.24 (`docker compose version`), git, curl. RAM ≥ 16 GB, đĩa trống ≥ 30 GB.

Máy chủ hiện tại là **MacBook Apple Silicon, cũng là máy dev**. Hai điều kéo theo:

- Stack dev và bản demo dùng chung tên container `srp-*` và cổng 80/1883, nên **không chạy cùng lúc**.
  Trước khi deploy bản demo, tắt stack dev (dữ liệu dev vẫn còn trong volume `srp_*`):
  ```bash
  cd ~/smart-apartment-platform && ./dev.sh down; docker compose -f docker-compose.infra.yml down
  ```
  Quay lại dev: `cd ~/srp && docker compose -p srp-demo down`, rồi dựng stack dev như thường lệ.
- Bản demo là project compose `srp-demo` với volume riêng (`srp-demo_postgres-data`, ...): DB demo là DB mới,
  không đụng DB dev.
- Docker Desktop → Settings → Resources: đặt Memory **≥ 10 GB** (mặc định đang 7,7 GB; cả stack cần khoảng 6 GB
  cộng phần nhận diện khuôn mặt).

1. Tắt ngủ máy, bật đồng bộ giờ, cho Docker tự chạy khi khởi động.
   - Ubuntu: `sudo systemctl enable docker` và `sudo systemctl mask sleep.target suspend.target`.
   - macOS: Docker Desktop → Settings → *Start Docker Desktop when you sign in*; `sudo pmset -a sleep 0 disablesleep 1`.
2. Lấy mã:
   ```bash
   git clone https://github.com/smart-apartment-platform/backend.git ~/srp
   ```
3. Đăng nhập GHCR bằng token chỉ có quyền `read:packages` (GitHub → Settings → Developer settings → Personal access tokens):
   ```bash
   docker login ghcr.io -u <tên GitHub>
   ```
4. Tạo `.env.prod` (mục 2).
5. Cài tunnel (mục 3) và runner (mục 4).
6. Deploy bản đầu, nạp dữ liệu demo (mục 5).

## 2. `.env.prod`

```bash
cd ~/srp && cp .env.prod.example .env.prod && chmod 600 .env.prod
```

| Biến | Cách lấy |
|---|---|
| `LAN_IP` | IP cố định của máy chủ trong LAN (đặt DHCP reservation trên router) |
| `PUBLIC_BASE_URL` | Địa chỉ `https://...ts.net` ở mục 3, không có `/` cuối |
| `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY` | Lệnh bên dưới |
| `MQTT_ACCESS_PASSWORD`, `MQTT_DOOR_PASSWORD` | `openssl rand -hex 16` cho mỗi cái. Nhập `MQTT_DOOR_PASSWORD` vào ESP32 qua `SRP-Door-Setup` |
| `MOMO_ENDPOINT`, `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY` | Lấy bộ mã tích hợp từ [MoMo for Business](https://business.momo.vn/). Dùng bộ sandbox với endpoint mặc định cho máy demo. Sau khi M4B cấp quyền production, cấu hình bộ mã production cùng endpoint `https://payment.momo.vn/v2/gateway/api` trên máy chủ nhận thanh toán. |
| `FPT_AI_API_KEY`, `AGENT_*` | Chép từ `.env` của máy dev |

Stack demo lấy `/billing/return` và `/api/v1/billing/payments/momo/ipn` từ `PUBLIC_BASE_URL`. MoMo cần gọi được IPN từ Internet qua HTTPS để gửi kết quả thanh toán. Lưu bộ mã tích hợp trong `.env.prod` trên máy chủ hoặc kho bí mật và kiểm tra luồng thanh toán trong sandbox trước khi đổi endpoint.

Mục Chuyển khoản dùng nhóm biến `BANK_TRANSFER_*`. Điền mã BIN, tên ngân hàng, số tài khoản (giữ số 0 đầu) và tên chủ tài khoản để hiển thị VietQR theo hóa đơn. Để bật lựa chọn Ví MoMo, điền thêm `BANK_TRANSFER_MOMO_PHONE`, `BANK_TRANSFER_MOMO_ACCOUNT_NAME` và `BANK_TRANSFER_MOMO_QR_PAYLOAD` bằng nội dung đọc từ mã QR **Nhận tiền** do chủ ví cung cấp. Cả hai lựa chọn tạo yêu cầu chờ Quản lý đối chiếu. Với môi trường kiểm thử, dùng dữ liệu mẫu và bật `BANK_TRANSFER_DEMO_MODE=true`.

Sinh cặp khóa JWT (mỗi khóa là phần thân Base64 trên một dòng):

```bash
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt.pem
echo "JWT_PRIVATE_KEY=$(openssl pkcs8 -topk8 -nocrypt -in jwt.pem -outform DER | base64 | tr -d '\n')"
echo "JWT_PUBLIC_KEY=$(openssl rsa -in jwt.pem -pubout -outform DER 2>/dev/null | base64 | tr -d '\n')"
rm jwt.pem
```

Dán hai dòng in ra vào `.env.prod`.

## 3. Tunnel HTTPS

Cài Tailscale trên máy chủ, đăng nhập, bật Funnel cho tailnet (trang quản trị Tailscale → Access controls → cho phép `funnel`), rồi:

```bash
tailscale funnel --bg 80
tailscale funnel status
```

Địa chỉ `https://<tên máy>.<tailnet>.ts.net` là `PUBLIC_BASE_URL`. `--bg` giữ cấu hình qua các lần khởi động lại.

Dự phòng khi Tailscale không lên:

```bash
docker run --rm --network host cloudflare/cloudflared:latest tunnel --url http://127.0.0.1:80
```

Lệnh in một địa chỉ `https://....trycloudflare.com`. Địa chỉ này đổi mỗi lần chạy: sửa `PUBLIC_BASE_URL` rồi chạy lại `tools/deploy/deploy.sh <tag đang chạy>` để link email, Excel tuần tra và MoMo trỏ đúng. (Trên macOS, `--network host` cần Docker Desktop ≥ 4.34 và bật *host networking*; nếu không, cài `cloudflared` bằng Homebrew.)

## 4. Self-hosted runner

Máy chủ cần **hai runner**, mỗi repo một cái (runner cấp repo không dùng chung được): `~/actions-runner` cho backend và
`~/actions-runner-frontend` cho frontend, cùng nhãn `srp-demo`. Các bước dưới đây làm cho từng repo.

Chỉ đăng ký khi repo là **private**. Nếu repo public: Settings → Actions → General → *Require approval for all external contributors* trước.

GitHub → repo backend → Settings → Actions → Runners → *New self-hosted runner*, làm theo lệnh hiển thị, với:

```bash
./config.sh --url https://github.com/smart-apartment-platform/backend --token <token trên trang> --labels srp-demo --name srp-demo
sudo ./svc.sh install && sudo ./svc.sh start      # Linux
./svc.sh install && ./svc.sh start                # macOS (chạy khi người dùng đăng nhập)
```

Trên macOS, dịch vụ runner mặc định chạy trong phiên riêng không mở được Keychain, nên `docker pull` từ GHCR báo
`error getting credentials`. Sửa một lần sau khi `svc.sh install`:

```bash
P=~/Library/LaunchAgents/$(cat .service)
./svc.sh stop && /usr/libexec/PlistBuddy -c "Set :SessionCreate false" "$P" && ./svc.sh start
```

Runner chạy bằng chính người dùng đã `docker login` và sở hữu `~/srp`. Nếu cài ở thư mục khác, thêm `SRP_HOME=<đường dẫn>` vào file `.env` trong thư mục runner rồi khởi động lại dịch vụ.

## 5. Deploy

**Merge vào `main` là tự deploy.** Mỗi repo deploy phần của mình, không đụng phần kia:

| Việc | Điều xảy ra |
|---|---|
| Merge vào `main` của repo **backend** | *Release* test → build 7 image `main-<sha>` → runner deploy backend, **giữ nguyên bản web đang chạy** |
| Merge vào `main` của repo **frontend** | *Release* build image `web:main-<sha>` → runner chỉ thay web, **giữ nguyên backend** |
| Đẩy tag `v*` ở repo backend | Bản phát hành có tên: build image theo tag, deploy kèm bản web ghim trong `deploy/versions.env` |
| Đẩy tag `v*` ở repo frontend | Chỉ build image `web:<tag>` (để ghim vào `deploy/versions.env`), không deploy |

Thay đổi chỉ đụng `docs/`, file `.md` hoặc `firmware/` (backend) và `mobile/`, file `.md` (frontend) không kích hoạt deploy.

| Việc khác | Cách |
|---|---|
| Deploy lại / quay về một bản | Actions → *Deploy* → *Run workflow*, nhập `v1.0.0` hoặc `main-1a2b3c4` |
| Deploy tay trên máy chủ | `~/srp/tools/deploy/deploy.sh <bản> [--keep-web \| --web-tag <tag>]` |
| Chỉ đổi bản web bằng tay | `~/srp/tools/deploy/deploy.sh --web-tag <tag>` |
| Quay về bản trước | `~/srp/tools/deploy/deploy.sh --rollback` |
| Xem đang chạy bản nào | `cat ~/srp/.deploy-state` |
| Chốt bản cho buổi bảo vệ | Đẩy tag `v1.0.0` ở cả hai repo, ghim `WEB_TAG`, rồi **ngừng merge vào `main`** tới sau buổi bảo vệ |

Hai lượt deploy không chạy chồng nhau: `deploy.sh` giữ khóa `~/srp/.deploy-lock`, lượt sau chờ tối đa 15 phút. Nếu một lượt bị
giết giữa chừng và khóa còn sót: `rmdir ~/srp/.deploy-lock`.

Lần đầu trên máy mới (DB trống):

```bash
~/srp/tools/deploy/deploy.sh v1.0.0
cd ~/srp && SEED_GATEWAY=http://127.0.0.1 node tools/seed/index.mjs
```

Sau khi seed, **đổi ngay mật khẩu tài khoản `admin`** trên web (mật khẩu mặc định nằm trong mã nguồn) và đổi mật khẩu hoặc khóa các tài khoản seed có vai trò quản lý. Web đang mở ra Internet qua tunnel.

DB máy demo là DB mới. Không chép volume từ máy dev sang.

### Khi rollback không lên

Rollback chỉ đổi image và cấu hình. Nếu bản mới đã chạy migration thì bản cũ có thể không khởi động được. Khi đó:

```bash
ls ~/srp/backups
~/srp/tools/deploy/restore.sh backups/<bản sao lưu ngay trước lần deploy hỏng>
~/srp/tools/deploy/deploy.sh <tag của bản sao lưu đó>
```

Tên thư mục sao lưu có sẵn tag đang chạy lúc sao lưu.

### Gửi email thật

Mặc định mọi thư hệ thống gửi (thông báo, nhắc phí, đặt lại mật khẩu, cảnh báo an ninh) chỉ nằm trong Mailpit, xem ở
`http://127.0.0.1:8025` trên máy chủ. Để một số thư tới được hộp thư thật, bật chuyển tiếp trong `.env.prod`:

```bash
SMTP_RELAY_HOST=smtp.gmail.com
SMTP_RELAY_USERNAME=<địa chỉ Gmail dùng để gửi>
SMTP_RELAY_PASSWORD=<App password 16 ký tự, viết liền>
SMTP_RELAY_MATCHING=@gmail\.com$
```

rồi chạy lại `tools/deploy/deploy.sh <tag đang chạy>`. App password tạo ở https://myaccount.google.com/apppasswords
(tài khoản phải bật xác minh hai bước).

- Mailpit vẫn giữ mọi thư; chỉ thư có người nhận khớp `SMTP_RELAY_MATCHING` mới được gửi ra ngoài. Các địa chỉ bịa của
  dữ liệu demo (`...@cudan.smartres.local`) không khớp nên không bị gửi.
- Gmail ghi đè người gửi thành `SMTP_RELAY_USERNAME`, và giới hạn khoảng 500 thư mỗi ngày.
- Tắt: xóa giá trị `SMTP_RELAY_HOST` rồi deploy lại.

## 6. Kiểm tra nhanh

```bash
cd ~/srp && cat .deploy-state
docker ps --format 'table {{.Names}}\t{{.Status}}'
curl -s http://127.0.0.1/api/v1/identity/actuator/health
curl -sI "$(sed -n 's/^PUBLIC_BASE_URL=//p' .env.prod)/" | head -1
```

Xem log một dịch vụ: `docker logs --tail 100 -f srp-access-service`. Thư hệ thống gửi: mở `http://127.0.0.1:8025` trên máy chủ.

## 7. Runbook ngày bảo vệ

| Mốc | Việc |
|---|---|
| T-7 ngày | Cài máy chủ (mục 1–5). Chạy hết checklist mục 10 của `trien-khai-tai-cho.md` |
| T-3 ngày | Đẩy tag bản demo. Từ đây chỉ deploy bản vá lỗi chặn demo |
| T-1 ngày | Lắp đặt tại phòng bảo vệ, chạy lại checklist, **quay video toàn bộ kịch bản demo** |
| Ngày D, trước giờ | Bật router → máy chủ → camera, ESP32. Chạy mục 6. Mở web từ điện thoại dùng 4G |

| Sự cố | Xử lý |
|---|---|
| Tailscale Funnel không lên | Chạy `cloudflared` ở mục 3 |
| Mất Internet hoàn toàn | Demo trên chính máy chủ tại `http://localhost` (webcam vẫn dùng được vì localhost là ngữ cảnh an toàn). Trợ lý AI và MoMo cần Internet: chiếu đoạn video |
| Camera Tapo mất luồng | `docker compose -f docker-compose.infra.yml --profile camera-gia up -d mediamtx`, phát video quay sẵn theo `tools/camera-gia` |
| ESP32 hoặc khóa hỏng | Sửa `DOOR_DRIVER=simulated` trong `.env.prod`, chạy lại `tools/deploy/deploy.sh <tag đang chạy>`; trình bày trạng thái cửa trên giao diện |
| Bản vừa deploy lỗi | `tools/deploy/deploy.sh --rollback` |
| Máy chủ hỏng | Chiếu video quay ở T-1 |
