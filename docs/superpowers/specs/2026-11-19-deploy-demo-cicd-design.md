# Deploy cho buổi demo bảo vệ + CI/CD GitHub Actions — thiết kế

> Viết 2026-11-19. Nối tiếp `docs/trien-khai-tai-cho.md` (hình dạng triển khai, mạng, camera, ESP32):
> tài liệu đó trả lời "đặt máy ở đâu, nối dây thế nào", tài liệu này trả lời "đưa đúng phiên bản lên máy
> đó bằng cách nào, và quay lại bản cũ ra sao".

## 1. Mục tiêu và phạm vi

**Mục tiêu:** một máy chủ đặt tại chỗ chạy toàn bộ stack ổn định trong buổi bảo vệ và vài ngày thử trước đó;
phiên bản đang chạy luôn xác định được bằng một git tag; đổi phiên bản hoặc quay lại bản cũ bằng một lệnh
hoặc một nút bấm trên GitHub.

**Trong phạm vi**

1. `docker-compose.prod.yml` ghi đè lên compose hiện có.
2. Build image và đẩy lên GHCR khi đẩy tag `v*`.
3. `tools/deploy/deploy.sh`: sao lưu, kéo image, khởi động, smoke test, tự quay lại bản cũ khi hỏng.
4. Deploy qua self-hosted runner cài trên máy chủ.
5. Tunnel HTTPS và runbook ngày bảo vệ.

**Ngoài phạm vi** (không làm): Kubernetes, cloud, môi trường staging riêng, blue-green, stack giám sát
(Prometheus/Grafana), tự deploy mỗi lần push `main`, CI cho app mobile.

## 2. Các quyết định đã chốt

| # | Quyết định | Lý do |
|---|---|---|
| 1 | Một máy tại chỗ + tunnel, theo `trien-khai-tai-cho.md` | Camera và ESP32 nằm trong LAN |
| 2 | CD = self-hosted runner gọi `deploy.sh`; script chạy tay được | Máy chủ sau NAT; runner chết hoặc mất mạng vẫn deploy được |
| 3 | Chỉ deploy khi đẩy tag `v*` hoặc bấm tay | Bản demo không được tự đổi trước giờ bảo vệ |
| 4 | Image chỉ build khi có tag, build đủ cả bộ | Một tag = một bộ image đầy đủ, rollback không phải dò từng service |
| 5 | Một tag backend xác định cả phiên bản web (`deploy/versions.env`) | Frontend là repo riêng; cần một điểm duy nhất nói "bản demo gồm những gì" |
| 6 | Giữ mật khẩu DB nội bộ `*_dev`, đổi những gì lộ ra ngoài mạng Docker | Xem mục 4.3 |

## 3. Tổng thể

```
 repo backend ──tag v*──> release.yml ──build──> ghcr.io/smart-apartment-platform/<service>:vX
 repo frontend ─tag v*──> release.yml ──build──> ghcr.io/smart-apartment-platform/web:vY
                                │
                                └─ job deploy (runs-on: self-hosted, nhãn srp-demo)
                                                   │
 ┌──────────────── máy chủ tại chỗ ───────────────▼────────────────────────────┐
 │ ~/srp  (git checkout repo backend tại tag vX)   .env.prod (không commit)    │
 │ tools/deploy/deploy.sh vX ─> docker compose -f docker-compose.yml           │
 │                                             -f docker-compose.prod.yml      │
 │ tailscale funnel ─> 127.0.0.1:80 (nginx)        backups/                    │
 └─────────────────────────────────────────────────────────────────────────────┘
```

Máy chủ giữ một bản checkout repo backend ở thư mục cố định (`SRP_HOME`, mặc định `~/srp`). Cần checkout vì
compose mount file cấu hình từ `infra/` (nginx, mosquitto, go2rtc, postgres init). `deploy.sh` tự
`git fetch --tags && git checkout <tag>`, nên cấu hình luôn khớp với image cùng tag. Workflow deploy
không dùng `actions/checkout`; nó chỉ `cd $SRP_HOME` và gọi script. Nhờ vậy đường tay và đường CD là một.

## 4. `docker-compose.prod.yml`

Chạy bằng `docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.prod`.
Không sửa hai file compose dev. Cần Compose ≥ 2.24 để dùng `!reset` / `!override`.

Đã thử ngày 2026-11-19 với Compose v2.40.3 bằng `docker compose config`: file ghi đè áp được lên cả service
hạ tầng đến từ `include` (`ports: !reset []` trên `postgres` xóa sạch cổng; `volumes: !override` và
`ports: !override` trên `nginx` thay hẳn danh sách cũ). Danh sách `ports` mặc định bị **nối thêm** khi ghi đè,
nên mọi chỗ đổi cổng ở mục 4.2 phải dùng `!override`.

### 4.1. Thay đổi áp cho mọi service

- `image: ghcr.io/smart-apartment-platform/<service>:${SRP_TAG}` cho 6 service Java và ai-service.
  Khối `build:` vẫn còn từ file gốc nhưng deploy luôn chạy `--no-build`.
- `restart: unless-stopped` (trừ `kafka-init`).
- Healthcheck cho 6 service Java: `wget -qO /dev/null http://localhost:<cổng>/actuator/health`. Hiện compose
  không có, nên `docker ps` không cho biết service đã sẵn sàng hay chưa.

### 4.2. Cổng

| Service | Dev | Prod |
|---|---|---|
| postgres, mongo, redis, kafka, go2rtc, ai-service | publish ra host | `ports: !reset []` |
| mailpit | 1025, 8025 ra `0.0.0.0` | chỉ `127.0.0.1:8025` (xem thư trong lúc demo) |
| mosquitto | `0.0.0.0:1883` | `${LAN_IP}:1883` |
| nginx | `0.0.0.0:80` | `127.0.0.1:80` (chỉ tunnel trên cùng máy gọi vào) |

### 4.3. Biến môi trường và bí mật

Bổ sung những biến compose dev đang thiếu (mục 9 của `trien-khai-tai-cho.md` và rà thêm):

| Service | Biến |
|---|---|
| ai-service | `CAMERA_WORKERS=1`, `ACCESS_INTERNAL_URL`, `GO2RTC_URL`, `GO2RTC_RTSP`, `KAFKA_BOOTSTRAP_SERVERS`, `CAMERA_FPS` |
| access-service | `DOOR_DRIVER=mqtt`, `MQTT_URI=tcp://mosquitto:1883`, `MQTT_PASSWORD`, `MAIL_HOST=mailpit` |
| identity-service | `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY` (hiện để trống: mỗi lần restart sinh khóa mới, mọi người bị đăng xuất), `MAIL_HOST=mailpit` |
| residence-service | `MAIL_HOST=mailpit` |
| billing-service | `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_REDIRECT_URL`, `MOMO_IPN_URL` (trỏ về domain tunnel; compose dev không truyền biến MoMo nào) |
| mọi nơi dùng | `PUBLIC_BASE_URL=https://<domain tunnel>` |

Giá trị nằm trong `.env.prod` trên máy chủ, không commit. Repo thêm `.env.prod.example` chỉ có tên biến.

**Mật khẩu.** Phải đổi: hai mật khẩu MQTT (cổng 1883 mở ra LAN), cặp khóa JWT, mật khẩu các tài khoản seed
có quyền quản trị (web mở ra Internet qua tunnel). **Giữ nguyên:** mật khẩu 6 role Postgres. Chúng nằm cứng
trong `infra/postgres/init.sql` và hai file compose; đổi nghĩa là sửa cả luồng dev hoặc thêm bước `ALTER ROLE`,
trong khi cổng 5432 đã đóng và chỉ container trong `srp-net` tới được. Ghi điều này vào chương hạn chế của báo cáo.

### 4.4. Web tĩnh

`infra/nginx/html/` trong repo backend chỉ là trang giữ chỗ; compose hiện không phục vụ frontend thật.
Repo frontend build image `web` = `nginx:1.29-alpine` + `dist/` tại `/usr/share/nginx/html`. Frontend chỉ gọi
đường dẫn tương đối và không có biến `VITE_*` lúc build, nên một image dùng được ở mọi domain.

Trong prod, service `nginx` đổi `image` sang `ghcr.io/smart-apartment-platform/web:${WEB_TAG}` và
`volumes: !override` chỉ còn mount `infra/nginx/nginx.conf`. Cấu hình nginx vẫn thuộc repo backend.

### 4.5. Sửa `infra/nginx/nginx.conf`

Frontend (`phatGo2rtc.ts`) gọi `/go2rtc/api/ws` (WebSocket, MSE) và `/go2rtc/api/stream.mp4`; nginx hiện chỉ
cho qua `frame.jpeg`, nên video trực tiếp không chạy sau nginx. Thêm đúng hai `location =`:

- `/go2rtc/api/ws`: header `Upgrade`/`Connection`, giữ nguyên `Host` (go2rtc từ chối khi Origin khác Host).
- `/go2rtc/api/stream.mp4`: chỉ GET, `proxy_buffering off`, `proxy_read_timeout 3600s`.

Phần còn lại của API go2rtc vẫn đóng. Thay đổi này áp cho cả dev chạy full Docker, đúng với ý đồ sẵn có.

### 4.6. `kid` của khóa JWT

`JwtConfig` đặt `kid` bằng UUID ngẫu nhiên mỗi lần khởi động, còn gateway chọn khóa trong JWKS theo `kid`.
Vì vậy nạp cặp khóa PEM cố định (mục 4.3) vẫn chưa đủ: identity-service restart là mọi token bị từ chối.
Sửa một dòng: lấy `kid` từ thumbprint của khóa công khai. Đây là thay đổi mã duy nhất ngoài hạ tầng.

## 5. Image và registry

- Registry: GHCR của tổ chức `smart-apartment-platform`, package để private.
- 7 image từ repo backend: `api-gateway`, `identity-service`, `residence-service`, `access-service`,
  `billing-service`, `agent-service`, `ai-service`. 1 image `web` từ repo frontend.
- Tag: đúng tên git tag (`v1.0.0`). Không dùng `latest`.
- Kiến trúc CPU: build cho kiến trúc của máy chủ. **Máy chủ chưa chốt**, nên trước mắt build cả `linux/amd64`
  và `linux/arm64` bằng runner native của GitHub (`ubuntu-latest`, `ubuntu-24.04-arm`) rồi gộp manifest.
  Không dùng QEMU: `insightface` phải biên dịch từ nguồn trên arm64, giả lập sẽ rất chậm. Chốt máy xong thì
  bỏ kiến trúc thừa.
- Cache layer bằng `cache-from/to: type=gha`. Sáu Dockerfile Java cùng build một reactor Maven, cache giúp
  các lần sau nhanh; không gộp Dockerfile.

## 6. Workflow GitHub Actions

### Repo backend

| File | Kích hoạt | Việc |
|---|---|---|
| `ci.yml` (đã có) | push, pull_request | Giữ nguyên: build + test |
| `release.yml` (mới) | push tag `v*` | `mvn verify` → build và đẩy 7 image → job `deploy` |
| `deploy.yml` (mới) | `workflow_dispatch`, nhập `tag` và `web_tag` (tùy chọn) | Deploy lại hoặc quay về một tag đã có |

Job deploy ở cả hai file giống nhau: `runs-on: [self-hosted, srp-demo]`, đăng nhập GHCR bằng `GITHUB_TOKEN`,
chạy `"$SRP_HOME/tools/deploy/deploy.sh" <tag>`, in kết quả smoke test ra phần tóm tắt của job.
`concurrency: deploy-demo` để hai lượt deploy không chạy chồng nhau.

### Repo frontend

`release.yml` (mới): push tag `v*` → `npm ci && npm run build` → build và đẩy image `web`. Không tự deploy.
Đưa bản web mới lên demo: sửa `WEB_TAG` trong `deploy/versions.env` của repo backend rồi đẩy tag backend mới;
khi gấp thì bấm `deploy.yml` với `web_tag`.

### Runner

- Cài trên máy chủ, chạy như dịch vụ hệ thống, nhãn `srp-demo`, đăng ký ở repo backend.
- Chỉ có `release.yml` và `deploy.yml` dùng runner này, và cả hai chỉ kích hoạt bởi người có quyền ghi.
  Không workflow `pull_request` nào được chạy trên nó.
- **Điều kiện:** repo backend phải private. Nếu repo public thì phải bật yêu cầu duyệt cho workflow từ fork
  trước khi đăng ký runner.

## 7. `tools/deploy/deploy.sh`

`deploy.sh <tag> [--web-tag <tag>]` và `deploy.sh --rollback`. Các bước, dừng ngay khi một bước hỏng:

1. **Kiểm tra trước:** có Docker, có `.env.prod`, đĩa trống ≥ 10 GB, tag tồn tại.
2. **Sao lưu** (bỏ qua ở lần cài đầu): `pg_dump` cả DB `srp` và tar volume `residence_uploads` vào
   `backups/<thời điểm>-<tag đang chạy>/`. Giữ 5 bản gần nhất.
3. **Lấy cấu hình:** `git fetch --tags && git checkout <tag>`; đọc `WEB_TAG` từ `deploy/versions.env`.
4. **Kéo image:** `docker compose pull`. Hỏng ở đây thì bản đang chạy chưa bị đụng tới.
5. **Khởi động:** `docker compose up -d --no-build --remove-orphans`. Không dùng `--wait`: `kafka-init` là
   container chạy một lần rồi thoát, và bước 6 đã tự chờ.
6. **Smoke test**, hỏi lại mỗi 5 giây trong tối đa 300 giây, qua nginx `http://127.0.0.1`: `/` trả trang web
   thật (có `id="root"`); `/api/v1/<service>/actuator/health` của identity, residence, access, billing, agent
   trả `UP`; healthcheck container của api-gateway và ai-service là `healthy` (hai đường này không công khai qua nginx).
7. **Ghi trạng thái** vào `.deploy-state` (tag hiện tại, tag trước đó, thời điểm).

Bước 5 hoặc 6 hỏng: tự chạy lại bước 3–6 với tag trước đó, in rõ bản nào hỏng và bản nào đang chạy, thoát mã lỗi.

**Giới hạn của rollback:** chỉ quay lại image và cấu hình. Flyway chỉ đi tới; nếu bản mới đã chạy migration
thì bản cũ có thể không khởi động được với schema mới. Khi đó khôi phục bản sao lưu ở bước 2 bằng
`tools/deploy/restore.sh <thư mục sao lưu>` (script riêng, có hỏi xác nhận vì ghi đè dữ liệu).

## 8. Cài máy chủ lần đầu

Một lần, làm tay theo `docs/van-hanh-demo.md` (viết mới), gồm:

1. Docker + Compose ≥ 2.24, tắt ngủ máy, bật đồng bộ giờ, Docker tự mở khi khởi động.
2. `git clone` repo backend vào `~/srp`; tạo `.env.prod` từ `.env.prod.example`; sinh cặp khóa JWT.
3. Đăng ký self-hosted runner; `docker login ghcr.io` bằng token chỉ có quyền `read:packages` (cho đường chạy tay).
4. Tailscale + `tailscale funnel 80`; điền domain `*.ts.net` vào `PUBLIC_BASE_URL` và hai URL MoMo.
5. `deploy.sh <tag>` lần đầu trên DB trống; chạy `tools/seed` để có dữ liệu demo; đổi mật khẩu tài khoản quản trị.
6. Đăng ký khuôn mặt thật của người demo, cấu hình camera và cửa theo `trien-khai-tai-cho.md`.

DB của máy demo là DB mới, không lấy từ máy dev (DB dev đang lệch migration với `main`).

**Tunnel:** dùng Tailscale Funnel (miễn phí, domain cố định, không cần tên miền riêng, không giới hạn video).
Dự phòng: `cloudflared tunnel --url http://127.0.0.1:80` cho ngay một địa chỉ `trycloudflare.com` tạm.
Đổi tunnel thì MoMo redirect/IPN phải cập nhật theo.

## 9. Runbook ngày bảo vệ

| Mốc | Việc |
|---|---|
| T-7 ngày | Cài máy chủ (mục 8), deploy bản đầu, chạy hết checklist mục 10 của `trien-khai-tai-cho.md` |
| T-3 ngày | Đẩy tag bản demo. Từ đây chỉ deploy bản vá lỗi chặn demo |
| T-1 ngày | Lắp đặt tại phòng bảo vệ, chạy lại checklist, **quay video toàn bộ kịch bản demo** làm dự phòng |
| Ngày D | Bật router → máy chủ → camera, ESP32; kiểm `docker compose ps` và domain tunnel từ 4G trước khi vào |

Phương án dự phòng, theo thứ tự sự cố dễ gặp:

| Sự cố | Xử lý |
|---|---|
| Tailscale Funnel không lên | Chuyển sang `cloudflared` quick tunnel |
| Mất Internet hoàn toàn | Demo trên chính máy chủ tại `http://localhost` (trình duyệt coi localhost là ngữ cảnh an toàn nên webcam vẫn dùng được). Trợ lý AI và MoMo không chạy được: chiếu đoạn video tương ứng |
| Camera Tapo mất luồng | Bật profile `camera-gia` (mediamtx phát video quay sẵn) |
| ESP32 hoặc khóa hỏng | Đặt `DOOR_DRIVER=simulated`, trình bày trạng thái cửa trên giao diện |
| Bản vừa deploy lỗi | `deploy.sh --rollback` |
| Máy chủ hỏng | Chiếu video quay ở T-1 |

## 10. Tiêu chí nghiệm thu

1. `docker compose -f docker-compose.yml -f docker-compose.prod.yml config` chạy không lỗi; kết quả không còn
   cổng nào của postgres, mongo, redis, kafka, go2rtc, ai-service.
2. Đẩy tag `v0.1.0-rc1`: `release.yml` xanh, 7 image có trên GHCR, máy chủ tự chạy bản đó, smoke test qua.
3. Bấm `deploy.yml` với tag cũ: máy chủ quay về bản cũ, `.deploy-state` ghi đúng.
4. Cố ý deploy một tag có image hỏng: script tự quay lại bản trước và job đỏ.
5. Tắt runner, chạy `deploy.sh` bằng tay: kết quả như qua GitHub.
6. Khởi động lại máy chủ: mọi container và tunnel tự lên, không cần thao tác.
7. Từ điện thoại dùng 4G: đăng nhập được, xem được video camera, mở cửa bằng khuôn mặt.
8. Từ máy khác trong LAN: `nmap` máy chủ chỉ thấy 1883.

## 11. File thêm và sửa

| Repo | File | Loại |
|---|---|---|
| backend | `docker-compose.prod.yml` | mới |
| backend | `.env.prod.example` | mới |
| backend | `deploy/versions.env` | mới |
| backend | `tools/deploy/deploy.sh`, `tools/deploy/restore.sh` | mới |
| backend | `.github/workflows/release.yml`, `.github/workflows/deploy.yml` | mới |
| backend | `infra/nginx/nginx.conf` | sửa: thêm 2 location go2rtc |
| backend | `backend/identity-service/.../JwtConfig.java` (+ test) | sửa: `kid` ổn định |
| backend | `docs/van-hanh-demo.md` | mới: cài lần đầu + runbook |
| backend | `.gitignore` | sửa: `.env.prod`, `backups/`, `.deploy-state` |
| frontend | `Dockerfile`, `.dockerignore`, `.github/workflows/release.yml` | mới |

## 12. Còn mở

1. **Máy chủ là máy nào.** Quyết định kiến trúc image (mục 5), cách tự khởi động, và việc gắn 1883 vào IP LAN
   (trên Docker Desktop cần thử lại). Thiết kế chạy được trên cả macOS lẫn Linux cho tới khi chốt.
2. **Repo backend public hay private.** Điều kiện để dùng self-hosted runner an toàn (mục 6).
3. Job `ai` trong `ci.yml` vẫn `if: false` dù `ai-service/` đã có. Ngoài phạm vi; nên bật lại ở một thay đổi riêng.
