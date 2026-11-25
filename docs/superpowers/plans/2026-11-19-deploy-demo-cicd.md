# Deploy demo bảo vệ + CI/CD — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Đưa đúng một phiên bản (git tag) của Smart Residence Platform lên máy chủ tại chỗ bằng một lệnh hoặc một nút trên GitHub, và quay lại bản trước khi hỏng.

**Architecture:** Đẩy tag `v*` ở repo backend → GitHub Actions build 7 image lên GHCR → job chạy trên self-hosted runner của máy chủ gọi `tools/deploy/deploy.sh`. Script checkout đúng tag, sao lưu, kéo image, `docker compose up` với `docker-compose.prod.yml` ghi đè, smoke test, tự rollback. Web tĩnh là image `web` build từ repo frontend, ghim phiên bản trong `deploy/versions.env`.

**Tech Stack:** Docker Compose ≥ 2.24, GitHub Actions, GHCR, bash, nginx 1.29, Tailscale Funnel.

**Spec:** `docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md`

## Global Constraints

- Registry: `ghcr.io/smart-apartment-platform/<tên>`; tên image: `api-gateway`, `identity-service`, `residence-service`, `access-service`, `billing-service`, `agent-service`, `ai-service`, `web`.
- Tag image = đúng tên git tag (`v1.0.0`). Không dùng `latest`.
- Không sửa `docker-compose.yml` và `docker-compose.infra.yml`.
- Lệnh compose prod luôn là: `docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.prod`.
- Trong file ghi đè, mọi chỗ **đổi** cổng dùng `ports: !override [...]`, mọi chỗ **xóa** cổng dùng `ports: !reset []` (danh sách `ports` mặc định bị nối thêm).
- Giữ mật khẩu 6 role Postgres `*_dev`; không đụng `infra/postgres/init.sql`.
- Self-hosted runner có nhãn `srp-demo`; chỉ `release.yml` và `deploy.yml` dùng nó.
- Thư mục cài trên máy chủ: `SRP_HOME`, mặc định `~/srp`.
- Commit theo kiểu của repo: `feat:[Deploy] ...`, `fix:[BE] ...`, `feat:[FE] ...`, không dấu, **không** có `Co-Authored-By` hay "Generated with Claude Code".
- Script bash phải chạy được trên cả macOS (BSD) lẫn Linux: không dùng `head -n -N`, `sed -i` không hậu tố, `readlink -f`.
- Nhánh backend: `feat/deploy-demo` tạo từ `origin/main` trong một worktree riêng (thư mục làm việc hiện tại đang dở nhánh `feat/agent-tool-day-du`). Nhánh frontend: `feat/deploy-image` tạo từ `origin/main` của repo `frontend/`.

## Cấu trúc file

| Repo | File | Trách nhiệm |
|---|---|---|
| backend | `infra/nginx/nginx.conf` (sửa) | Thêm 2 location go2rtc cho video |
| backend | `backend/identity-service/.../JwtConfig.java` (sửa) | `kid` của khóa JWT ổn định qua các lần restart |
| backend | `docker-compose.prod.yml` | Ghi đè cho máy chủ: image, cổng, restart, healthcheck, biến môi trường |
| backend | `.env.prod.example` | Danh sách biến máy chủ phải điền |
| backend | `deploy/versions.env` | Ghim `WEB_TAG` |
| backend | `tools/deploy/deploy.sh` | Deploy một tag, rollback |
| backend | `tools/deploy/restore.sh` | Khôi phục một bản sao lưu |
| backend | `.github/workflows/release.yml` | Tag `v*` → test → build → deploy |
| backend | `.github/workflows/deploy.yml` | Bấm tay deploy một tag |
| backend | `docs/van-hanh-demo.md` | Cài máy chủ lần đầu + runbook ngày bảo vệ |
| frontend | `Dockerfile`, `.dockerignore` | Image `web` |
| frontend | `.github/workflows/release.yml` | Tag `v*` → build image `web` |

Thứ tự phụ thuộc: Task 1 trước tất cả. Task 2, 3, 7 độc lập nhau. Task 4 cần Task 2. Task 5 cần Task 4. Task 6 cần Task 5. Task 8 cần 5 và 6. Task 9 cần tất cả.

---

### Task 1: Chuẩn bị nhánh và đưa spec vào nhánh

**Files:**
- Create: worktree `../srp-deploy` trên nhánh `feat/deploy-demo`
- Create (trong worktree): `docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md`, `docs/superpowers/plans/2026-11-19-deploy-demo-cicd.md`

**Interfaces:**
- Produces: worktree `/Users/mac/srp-deploy` trên `feat/deploy-demo`. Mọi task backend sau làm việc tại đây.

- [ ] **Step 1: Tạo worktree từ `origin/main`**

```bash
cd /Users/mac/smart-apartment-platform
git fetch origin
git worktree add -b feat/deploy-demo ../srp-deploy origin/main
```

Expected: `Preparing worktree (new branch 'feat/deploy-demo')`.

- [ ] **Step 2: Chép spec và plan sang worktree**

```bash
mkdir -p ../srp-deploy/docs/superpowers/specs ../srp-deploy/docs/superpowers/plans
cp docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md ../srp-deploy/docs/superpowers/specs/
cp docs/superpowers/plans/2026-11-19-deploy-demo-cicd.md ../srp-deploy/docs/superpowers/plans/
```

- [ ] **Step 3: Commit**

```bash
cd ../srp-deploy
git add docs/superpowers
git commit -m "docs:[Deploy] Thiet ke va ke hoach deploy demo bao ve + CI/CD GitHub Actions"
```

---

### Task 2: nginx cho qua video go2rtc

> **ĐÃ BỎ QUA (2026-11-25):** `origin/main` đã có `location = /go2rtc/api/ws`, và frontend không còn gọi
> `stream.mp4`. Không sửa nginx. Phần dưới giữ lại để tham khảo.

Frontend (`frontend/src/components/camera/phatGo2rtc.ts`) gọi `/go2rtc/api/ws` (WebSocket + MSE) và `/go2rtc/api/stream.mp4`. nginx hiện chỉ cho qua `frame.jpeg`.

**Files:**
- Modify: `infra/nginx/nginx.conf` (ngay sau khối `location = /go2rtc/api/frame.jpeg { ... }`)

**Interfaces:**
- Produces: nginx phục vụ `GET /go2rtc/api/ws` (nâng cấp WebSocket) và `GET /go2rtc/api/stream.mp4`.

- [ ] **Step 1: Viết phép kiểm trước (phải hỏng)**

```bash
cd /Users/mac/srp-deploy
grep -c 'location = /go2rtc/api/' infra/nginx/nginx.conf
```

Expected: `1` (chỉ có `frame.jpeg`). Sau khi sửa phải là `3`.

- [ ] **Step 2: Thêm hai location**

Chèn ngay sau dấu `}` đóng của khối `location = /go2rtc/api/frame.jpeg`:

```nginx

        # --- Video truc tiep camera qua go2rtc: WebSocket + MSE (phatGo2rtc.ts) ---
        # go2rtc chi nhan WebSocket khi host cua Origin trung Host -> giu nguyen Host.
        location = /go2rtc/api/ws {
            set $go2rtc http://go2rtc:1984;
            proxy_pass $go2rtc/api/ws$is_args$args;
            proxy_http_version 1.1;
            proxy_set_header Upgrade    $http_upgrade;
            proxy_set_header Connection "upgrade";
            proxy_set_header Host       $host;
            proxy_read_timeout 3600s;
        }

        # --- Du phong khi trinh duyet khong co MSE: luong MP4 vo han ------------
        location = /go2rtc/api/stream.mp4 {
            limit_except GET { deny all; }
            set $go2rtc http://go2rtc:1984;
            proxy_pass $go2rtc/api/stream.mp4$is_args$args;
            proxy_http_version 1.1;
            proxy_set_header Host $host;
            proxy_buffering off;
            proxy_read_timeout 3600s;
        }
```

- [ ] **Step 3: Kiểm cú pháp nginx**

```bash
docker run --rm -v "$PWD/infra/nginx/nginx.conf:/etc/nginx/nginx.conf:ro" nginx:1.29-alpine nginx -t
grep -c 'location = /go2rtc/api/' infra/nginx/nginx.conf
```

Expected: `syntax is ok`, `test is successful`, và `3`.

- [ ] **Step 4: Kiểm phần còn lại của API go2rtc vẫn đóng**

```bash
grep -n 'location' infra/nginx/nginx.conf | grep go2rtc
```

Expected: đúng 3 dòng, cả 3 đều là `location =` (khớp chính xác). Không có `location /go2rtc/`.

- [ ] **Step 5: Commit**

```bash
git add infra/nginx/nginx.conf
git commit -m "fix:[Infra] nginx cho qua /go2rtc/api/ws va stream.mp4 de video camera chay sau nginx; phan con lai cua API go2rtc van dong"
```

---

### Task 3: `kid` của khóa JWT ổn định

`JwtConfig.rsaKey` đặt `keyID(UUID.randomUUID())`. Gateway chọn khóa trong JWKS theo `kid`, nên dù nạp cùng một cặp khóa PEM, mỗi lần identity-service restart là `kid` đổi và mọi token đang dùng bị từ chối. Nạp khóa cố định (Task 4) chỉ có tác dụng khi `kid` cũng cố định.

**Files:**
- Modify: `backend/identity-service/src/main/java/vn/edu/srp/identity/JwtConfig.java` (phương thức `rsaKey`)
- Test: `backend/identity-service/src/test/java/vn/edu/srp/identity/JwtConfigTest.java` (mới)

**Interfaces:**
- Produces: với cùng `JWT_PRIVATE_KEY`/`JWT_PUBLIC_KEY`, `kid` trong JWKS giống nhau giữa các lần khởi động.

- [ ] **Step 1: Viết test hỏng**

```java
package vn.edu.srp.identity;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class JwtConfigTest {

    @Test
    void cungCapKhoaPemThiKidKhongDoiGiuaCacLanKhoiDong() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        JwtProperties props = new JwtProperties(
                "srp-identity", Duration.ofMinutes(15), Duration.ofDays(7),
                Base64.getEncoder().encodeToString(kp.getPrivate().getEncoded()),
                Base64.getEncoder().encodeToString(kp.getPublic().getEncoded()));

        RSAKey lan1 = new JwtConfig().rsaKey(props);
        RSAKey lan2 = new JwtConfig().rsaKey(props);

        assertThat(lan1.getKeyID()).isEqualTo(lan2.getKeyID());
    }
}
```

- [ ] **Step 2: Chạy test, xác nhận hỏng**

```bash
cd /Users/mac/srp-deploy
./backend/mvnw -q -f backend/pom.xml -pl identity-service -am test -Dtest=JwtConfigTest -Dsurefire.failIfNoSpecifiedTests=false
```

Expected: FAIL, hai `kid` là hai UUID khác nhau.

- [ ] **Step 3: Sửa `rsaKey`**

Thay thân phương thức `rsaKey` bằng:

```java
    @Bean
    RSAKey rsaKey(JwtProperties props) throws GeneralSecurityException, JOSEException {
        KeyPair keyPair = hasConfiguredKeys(props) ? loadPem(props) : generateEphemeralKeyPair();
        // kid = thumbprint cua khoa cong khai: cung mot cap khoa thi kid khong doi qua cac lan
        // restart, nen token da phat hanh van duoc gateway chap nhan.
        return new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey(keyPair.getPrivate())
                .keyIDFromThumbprint()
                .algorithm(JWSAlgorithm.RS256)
                .build();
    }
```

Xóa `import java.util.UUID;` nếu không còn chỗ nào trong file dùng. `JOSEException` đã được import sẵn (phương thức `jwtDecoder` dùng).

- [ ] **Step 4: Chạy lại test của identity-service**

```bash
./backend/mvnw -q -f backend/pom.xml -pl identity-service -am test
```

Expected: BUILD SUCCESS, `JwtConfigTest` PASS, các test cũ không hỏng.

- [ ] **Step 5: Commit**

```bash
git add backend/identity-service
git commit -m "fix:[BE] JWT: kid lay tu thumbprint cua khoa cong khai thay vi UUID ngau nhien, de nap khoa PEM co dinh thi token con hieu luc sau khi identity-service restart"
```

---

### Task 4: `docker-compose.prod.yml` và file môi trường

**Files:**
- Create: `docker-compose.prod.yml`, `.env.prod.example`, `deploy/versions.env`
- Modify: `.gitignore`

**Interfaces:**
- Consumes: 2 location go2rtc của Task 2.
- Produces:
  - Biến compose bắt buộc: `SRP_TAG`, `WEB_TAG` (do `deploy.sh` xuất ra môi trường), và các biến trong `.env.prod`: `LAN_IP`, `PUBLIC_BASE_URL`, `JWT_PRIVATE_KEY`, `JWT_PUBLIC_KEY`, `MQTT_ACCESS_PASSWORD`, `MQTT_DOOR_PASSWORD`; tùy chọn `DOOR_DRIVER` (mặc định `mqtt`).
  - `deploy/versions.env` có đúng một dòng `WEB_TAG=<tag>`.
  - Tên container giữ nguyên từ file gốc: `srp-postgres`, `srp-nginx`, `srp-api-gateway`, `srp-ai-service`, `srp-<service>`.
  - Volume uploads: `srp_residence_uploads`.

- [ ] **Step 1: Viết `docker-compose.prod.yml`**

```yaml
# =============================================================================
# Ghi de cho may chu demo (docs/van-hanh-demo.md). KHONG chay truc tiep — dung
# tools/deploy/deploy.sh, script tu dat SRP_TAG / WEB_TAG:
#
#   docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.prod ...
#
# Can Compose >= 2.24 (!reset / !override). `ports` mac dinh bi NOI THEM khi ghi de,
# nen doi cong phai dung !override, xoa cong phai dung !reset.
# =============================================================================
name: srp

x-java-health: &java-health
  interval: 10s
  timeout: 5s
  retries: 12
  start_period: 60s

services:

  # --- Ha tang: dong cong ra host, tu chay lai -------------------------------
  postgres:
    restart: unless-stopped
    ports: !reset []

  mongo:
    restart: unless-stopped
    ports: !reset []

  redis:
    restart: unless-stopped
    ports: !reset []

  kafka:
    restart: unless-stopped
    ports: !reset []

  go2rtc:
    restart: unless-stopped
    # API 1984 tra URL RTSP kem mat khau camera -> chi nginx trong srp-net duoc goi.
    ports: !reset []

  mosquitto:
    restart: unless-stopped
    environment:
      MQTT_ACCESS_PASSWORD: ${MQTT_ACCESS_PASSWORD:?thieu MQTT_ACCESS_PASSWORD trong .env.prod}
      MQTT_DOOR_PASSWORD: ${MQTT_DOOR_PASSWORD:?thieu MQTT_DOOR_PASSWORD trong .env.prod}
    # Chi nghe tren IP LAN de ESP32 ket noi; khong mo ra moi giao dien mang.
    ports: !override
      - "${LAN_IP:?thieu LAN_IP trong .env.prod}:1883:1883"

  mailpit:
    restart: unless-stopped
    # Giu Mailpit de xem thu trong luc demo; chi mo giao dien tren chinh may chu.
    ports: !override
      - "127.0.0.1:8025:8025"

  # --- Dich vu ung dung --------------------------------------------------------
  api-gateway:
    image: ghcr.io/smart-apartment-platform/api-gateway:${SRP_TAG:?thieu SRP_TAG}
    restart: unless-stopped
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8080/actuator/health"]
      <<: *java-health

  identity-service:
    image: ghcr.io/smart-apartment-platform/identity-service:${SRP_TAG}
    restart: unless-stopped
    environment:
      # Than Base64 cua khoa (mot dong, khong can dong BEGIN/END) — xem docs/van-hanh-demo.md.
      JWT_PRIVATE_KEY: ${JWT_PRIVATE_KEY:?thieu JWT_PRIVATE_KEY trong .env.prod}
      JWT_PUBLIC_KEY: ${JWT_PUBLIC_KEY:?thieu JWT_PUBLIC_KEY trong .env.prod}
      MAIL_HOST: mailpit
      MAIL_PORT: 1025
      WEB_BASE_URL: ${PUBLIC_BASE_URL:?thieu PUBLIC_BASE_URL trong .env.prod}
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8081/actuator/health"]
      <<: *java-health

  residence-service:
    image: ghcr.io/smart-apartment-platform/residence-service:${SRP_TAG}
    restart: unless-stopped
    environment:
      MAIL_HOST: mailpit
      MAIL_PORT: 1025
      WEB_BASE_URL: ${PUBLIC_BASE_URL}
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8082/actuator/health"]
      <<: *java-health

  access-service:
    image: ghcr.io/smart-apartment-platform/access-service:${SRP_TAG}
    restart: unless-stopped
    environment:
      # Dat DOOR_DRIVER=simulated trong .env.prod khi ESP32/khoa hong giua buoi demo.
      DOOR_DRIVER: ${DOOR_DRIVER:-mqtt}
      MQTT_URI: tcp://mosquitto:1883
      MQTT_PASSWORD: ${MQTT_ACCESS_PASSWORD}
      MAIL_HOST: mailpit
      MAIL_PORT: 1025
      PUBLIC_BASE_URL: ${PUBLIC_BASE_URL}
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8083/actuator/health"]
      <<: *java-health

  billing-service:
    image: ghcr.io/smart-apartment-platform/billing-service:${SRP_TAG}
    restart: unless-stopped
    environment:
      MOMO_PARTNER_CODE: ${MOMO_PARTNER_CODE:-}
      MOMO_ACCESS_KEY: ${MOMO_ACCESS_KEY:-}
      MOMO_SECRET_KEY: ${MOMO_SECRET_KEY:-}
      MOMO_REDIRECT_URL: ${PUBLIC_BASE_URL}/billing/return
      MOMO_IPN_URL: ${PUBLIC_BASE_URL}/api/v1/billing/payments/momo/ipn
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8084/actuator/health"]
      <<: *java-health

  agent-service:
    image: ghcr.io/smart-apartment-platform/agent-service:${SRP_TAG}
    restart: unless-stopped
    healthcheck:
      test: ["CMD-SHELL", "wget -qO /dev/null http://localhost:8085/actuator/health"]
      <<: *java-health

  ai-service:
    image: ghcr.io/smart-apartment-platform/ai-service:${SRP_TAG}
    restart: unless-stopped
    ports: !reset []
    environment:
      # Bat doc camera RTSP qua go2rtc va day ket qua nhan dien sang access-service.
      CAMERA_WORKERS: "1"
      CAMERA_FPS: ${CAMERA_FPS:-2}
      ACCESS_INTERNAL_URL: http://access-service:8083
      GO2RTC_URL: http://go2rtc:1984
      GO2RTC_RTSP: rtsp://go2rtc:8554
      KAFKA_BOOTSTRAP_SERVERS: kafka:9092

  # --- Web: image `web` cua repo frontend (nginx + dist), cau hinh nginx cua repo nay
  nginx:
    image: ghcr.io/smart-apartment-platform/web:${WEB_TAG:?thieu WEB_TAG}
    restart: unless-stopped
    volumes: !override
      - ./infra/nginx/nginx.conf:/etc/nginx/nginx.conf:ro
    # Chi tunnel tren cung may goi vao.
    ports: !override
      - "127.0.0.1:80:80"
```

- [ ] **Step 2: Viết `.env.prod.example`**

```bash
# =============================================================================
# Bien moi truong cho may chu demo. Cach dung: cp .env.prod.example .env.prod roi dien.
# .env.prod KHONG commit. Huong dan sinh tung gia tri: docs/van-hanh-demo.md muc 2.
# SRP_TAG va WEB_TAG do tools/deploy/deploy.sh dat, khong ghi o day.
# =============================================================================

# IP co dinh cua may chu trong LAN (DHCP reservation). Mosquitto chi nghe tren IP nay.
LAN_IP=

# Dia chi cong khai cua web, khong co / cuoi. Vi du https://srp.tailnet-xxxx.ts.net
PUBLIC_BASE_URL=

# Cap khoa RSA ky JWT: than Base64 tren MOT dong, khong co dong BEGIN/END.
JWT_PRIVATE_KEY=
JWT_PUBLIC_KEY=

# MQTT: srp-access la access-service, srp-door la ESP32 (nhap cung mat khau nay vao SRP-Door-Setup).
MQTT_ACCESS_PASSWORD=
MQTT_DOOR_PASSWORD=

# MoMo sandbox (ADR 0012). De trong thi thanh toan MoMo khong chay.
MOMO_PARTNER_CODE=
MOMO_ACCESS_KEY=
MOMO_SECRET_KEY=

# FPT.AI doc CCCD. De trong thi tinh nang xac thuc CCCD khong chay.
FPT_AI_API_KEY=

# Tro ly AI. De trong thi chat tra "Tro ly AI chua duoc cau hinh".
AGENT_LLM_API_KEY=
AGENT_EMBEDDING_API_KEY=

# Tuan tra: false de bao ve ngoai ca van ghi duoc trong luc demo.
PATROL_ENFORCE_SHIFT=true

# So khung hinh/giay dem nhan dien moi camera cong. Giam neu may yeu.
CAMERA_FPS=2

# Cua tu dong: mqtt (ESP32 that) hoac simulated (khi phan cung hong giua buoi demo).
DOOR_DRIVER=mqtt
```

- [ ] **Step 3: Viết `deploy/versions.env`**

```bash
# Phien ban image `web` (repo frontend) di kem ban backend nay.
# Doi gia tri roi day tag backend moi de dua ban web moi len demo.
WEB_TAG=v0.1.0
```

- [ ] **Step 4: Thêm vào `.gitignore`**

Thêm ngay sau dòng `.env.local`:

```gitignore
.env.prod

# --- Trang thai deploy tren may chu (tools/deploy) ---------------------------
/backups/
/.deploy-state
```

- [ ] **Step 5: Kiểm cấu hình ghép**

```bash
cd /Users/mac/srp-deploy
T=$(mktemp)
cat > "$T" <<'EOF'
LAN_IP=192.168.1.10
PUBLIC_BASE_URL=https://thu.example
JWT_PRIVATE_KEY=x
JWT_PUBLIC_KEY=y
MQTT_ACCESS_PASSWORD=a
MQTT_DOOR_PASSWORD=b
EOF
SRP_TAG=v0.0.0 WEB_TAG=v0.0.0 docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file "$T" config > /tmp/srp-prod.yml && echo CONFIG_OK
grep -E 'published:' /tmp/srp-prod.yml | sort | uniq -c
grep -B3 'published:' /tmp/srp-prod.yml | grep host_ip | sort | uniq -c
grep -c 'restart: unless-stopped' /tmp/srp-prod.yml
grep -E 'image: ghcr.io' /tmp/srp-prod.yml | sort
rm -f "$T" /tmp/srp-prod.yml
```

Expected:
- `CONFIG_OK`.
- Đúng 3 dòng `published`: `"80"`, `"1883"`, `"8025"`.
- `host_ip`: 2 lần `127.0.0.1`, 1 lần `192.168.1.10`.
- `restart: unless-stopped` xuất hiện `15` lần (postgres, mongo, redis, kafka, go2rtc, mosquitto, mailpit, 6 service Java, ai-service, nginx; `kafka-init` và `mediamtx` không có).
- 8 dòng image `ghcr.io/smart-apartment-platform/...`, 7 cái mang `v0.0.0` của backend và `web:v0.0.0`.

- [ ] **Step 6: Kiểm thiếu biến thì báo lỗi rõ**

```bash
SRP_TAG=v0 WEB_TAG=v0 docker compose -f docker-compose.yml -f docker-compose.prod.yml --env-file /dev/null config 2>&1 | head -3
```

Expected: lỗi có chữ `thieu ... trong .env.prod`, mã thoát khác 0.

- [ ] **Step 7: Commit**

```bash
git add docker-compose.prod.yml .env.prod.example deploy/versions.env .gitignore
git commit -m "feat:[Deploy] docker-compose.prod.yml ghi de cho may chu demo: image GHCR theo tag, dong cong ha tang, restart, healthcheck, bat camera worker + MQTT + khoa JWT + MoMo + mail; .env.prod.example va deploy/versions.env"
```

---

### Task 5: `deploy.sh` và `restore.sh`

**Files:**
- Create: `tools/deploy/deploy.sh`, `tools/deploy/restore.sh` (đều `chmod +x`)

**Interfaces:**
- Consumes: `docker-compose.prod.yml`, `.env.prod`, `deploy/versions.env` (Task 4); container `srp-postgres`, volume `srp_residence_uploads`.
- Produces:
  - `tools/deploy/deploy.sh <tag> [--web-tag <tag>]`: mã thoát 0 khi bản `<tag>` chạy và qua smoke test; khác 0 khi hỏng (kể cả khi đã tự quay lại bản trước).
  - `tools/deploy/deploy.sh --rollback`: deploy lại bản `PREVIOUS` trong `.deploy-state`.
  - `.deploy-state`: file `KEY=value` gồm `CURRENT`, `CURRENT_WEB`, `PREVIOUS`, `PREVIOUS_WEB`, `AT`.
  - `backups/<YYYYmmdd-HHMMSS>-<tag>/srp.dump` và `uploads.tgz`.
  - `tools/deploy/restore.sh <thư mục sao lưu>`.

- [ ] **Step 1: Viết `tools/deploy/deploy.sh`**

```bash
#!/usr/bin/env bash
# Deploy mot tag len may chu demo. Xem docs/van-hanh-demo.md.
#
#   tools/deploy/deploy.sh v1.0.0                 deploy tag v1.0.0
#   tools/deploy/deploy.sh v1.0.0 --web-tag v1.2.0  ghi de WEB_TAG trong deploy/versions.env
#   tools/deploy/deploy.sh --rollback             quay ve ban truoc do
#
# Toan bo than script nam trong main() va duoc goi o dong cuoi: bash doc het file
# truoc khi chay, nen `git checkout` doi chinh file nay giua chung cung khong sao.
set -euo pipefail

main() {
  SRP_HOME="${SRP_HOME:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
  cd "$SRP_HOME"

  local STATE=.deploy-state
  local SMOKE_URL="${SMOKE_URL:-http://127.0.0.1}"
  local SMOKE_TIMEOUT="${SMOKE_TIMEOUT:-300}"
  local tag="" web_override="" rollback=0

  while [ $# -gt 0 ]; do
    case "$1" in
      --rollback) rollback=1 ;;
      --web-tag)  shift; web_override="${1:?--web-tag can gia tri}" ;;
      -*)         chet "Tuy chon la: $1" ;;
      *)          tag="$1" ;;
    esac
    shift
  done

  # shellcheck disable=SC2034  # AT chi de nguoi doc file trang thai
  local CURRENT="" CURRENT_WEB="" PREVIOUS="" PREVIOUS_WEB="" AT=""
  # shellcheck disable=SC1090
  [ -f "$STATE" ] && . "./$STATE"

  if [ "$rollback" = 1 ]; then
    [ -n "$PREVIOUS" ] || chet "Chua co ban truoc do de quay ve ($STATE trong)."
    tag="$PREVIOUS"; web_override="$PREVIOUS_WEB"
    ghi "Quay ve $tag (web $web_override)"
  fi
  [ -n "$tag" ] || chet "Cach dung: deploy.sh <tag> [--web-tag <tag>] | --rollback"

  kiem_truoc "$tag"
  sao_luu "$CURRENT"

  if chay "$tag" "$web_override"; then
    # Deploy lai dung ban dang chay thi giu nguyen PREVIOUS.
    if [ "$tag" != "$CURRENT" ] || [ "$WEB_TAG" != "$CURRENT_WEB" ]; then
      PREVIOUS="$CURRENT"; PREVIOUS_WEB="$CURRENT_WEB"
    fi
    ghi_trang_thai "$tag" "$WEB_TAG" "$PREVIOUS" "$PREVIOUS_WEB"
    ghi "XONG: dang chay $tag (web $WEB_TAG)"
    return 0
  fi

  ghi "HONG: ban $tag khong qua kiem tra."
  # Khong thu lai khi ban hong chinh la ban dang chay (cung tag, cung web).
  if [ -n "$CURRENT" ] && { [ "$CURRENT" != "$tag" ] || [ "${WEB_TAG:-}" != "$CURRENT_WEB" ]; }; then
    ghi "Tu quay ve $CURRENT (web $CURRENT_WEB)..."
    if chay "$CURRENT" "$CURRENT_WEB"; then
      ghi "Da quay ve $CURRENT. Ban $tag KHONG duoc dua len."
    else
      ghi "Quay ve $CURRENT cung hong. He thong dang KHONG chay dung — xem docker compose ps/logs."
    fi
  fi
  return 1
}

ghi()  { printf '[deploy %s] %s\n' "$(date '+%H:%M:%S')" "$*"; }
chet() { printf '[deploy] LOI: %s\n' "$*" >&2; exit 2; }

compose() {
  SRP_TAG="$SRP_TAG" WEB_TAG="$WEB_TAG" docker compose \
    -f docker-compose.yml -f docker-compose.prod.yml --env-file .env.prod "$@"
}

kiem_truoc() {
  local tag="$1"
  docker compose version >/dev/null 2>&1 || chet "Khong co docker compose."
  [ -f .env.prod ] || chet "Thieu .env.prod (cp .env.prod.example .env.prod roi dien)."
  local trong_kb; trong_kb=$(df -Pk . | awk 'NR==2 {print $4}')
  [ "$trong_kb" -ge $((10 * 1024 * 1024)) ] || chet "Dia con duoi 10 GB trong."
  if ! git diff --quiet || ! git diff --cached --quiet; then
    chet "Thu muc $PWD co thay doi chua commit; khong checkout de len."
  fi
  git fetch --tags --quiet origin || ghi "Canh bao: khong fetch duoc origin, dung tag dang co san."
  git rev-parse -q --verify "refs/tags/$tag" >/dev/null || chet "Khong co tag $tag."
}

# Sao luu Postgres + anh upload cua ban dang chay. Bo qua o lan cai dau (chua co container).
sao_luu() {
  local dang_chay="$1"
  if ! docker ps --format '{{.Names}}' | grep -qx srp-postgres; then
    ghi "Chua co srp-postgres dang chay -> bo qua sao luu."
    return 0
  fi
  local thu_muc
  thu_muc="backups/$(date '+%Y%m%d-%H%M%S')-${dang_chay:-chua-ro}"
  mkdir -p "$thu_muc"
  ghi "Sao luu vao $thu_muc"
  docker exec srp-postgres pg_dump -U srp_admin -d srp -Fc > "$thu_muc/srp.dump"
  docker run --rm -v srp_residence_uploads:/d:ro -v "$PWD/$thu_muc":/b alpine:3 \
    tar czf /b/uploads.tgz -C /d .
  # Giu 5 ban gan nhat.
  find backups -mindepth 1 -maxdepth 1 -type d | sort -r | tail -n +6 | while read -r cu; do rm -rf "$cu"; done
}

# Checkout tag, keo image, khoi dong, smoke test. Tra ve 0 khi ban do chay dung.
chay() {
  local tag="$1" web_override="$2"
  ghi "Checkout $tag"
  git checkout --quiet --detach "refs/tags/$tag" || return 1
  SRP_TAG="$tag"
  if [ -n "$web_override" ]; then
    WEB_TAG="$web_override"
  else
    WEB_TAG=$(sed -n 's/^WEB_TAG=//p' deploy/versions.env)
  fi
  [ -n "$WEB_TAG" ] || { ghi "deploy/versions.env khong co WEB_TAG"; return 1; }

  ghi "Keo image $SRP_TAG (web $WEB_TAG)"
  compose pull --quiet || return 1
  ghi "Khoi dong"
  compose up -d --no-build --remove-orphans || return 1
  smoke
}

# Hoi lai moi 5 giay cho toi khi moi thu san sang hoac het SMOKE_TIMEOUT giay.
smoke() {
  local han=$(( $(date +%s) + SMOKE_TIMEOUT )) thieu=""
  while :; do
    thieu=""
    local svc
    for svc in identity residence access billing agent; do
      curl -fsS -m 5 "$SMOKE_URL/api/v1/$svc/actuator/health" 2>/dev/null | grep -q '"status":"UP"' \
        || thieu="$thieu $svc"
    done
    [ "$(docker inspect -f '{{.State.Health.Status}}' srp-api-gateway 2>/dev/null)" = healthy ] || thieu="$thieu gateway"
    [ "$(docker inspect -f '{{.State.Health.Status}}' srp-ai-service 2>/dev/null)" = healthy ] || thieu="$thieu ai"
    # Trang web that co <div id="root">; trang giu cho trong infra/nginx/html thi khong.
    curl -fsS -m 5 "$SMOKE_URL/" 2>/dev/null | grep -q 'id="root"' || thieu="$thieu web"

    if [ -z "$thieu" ]; then ghi "Smoke test: tat ca san sang."; return 0; fi
    if [ "$(date +%s)" -ge "$han" ]; then
      ghi "Smoke test het ${SMOKE_TIMEOUT}s, chua san sang:$thieu"
      compose ps
      return 1
    fi
    sleep 5
  done
}

ghi_trang_thai() {
  cat > .deploy-state <<EOF
CURRENT=$1
CURRENT_WEB=$2
PREVIOUS=$3
PREVIOUS_WEB=$4
AT=$(date '+%Y-%m-%dT%H:%M:%S%z')
EOF
}

main "$@"
```

Lưu ý cho người triển khai: `ghi`, `chet`, `compose` và các hàm khác định nghĩa **sau** `main()` nhưng **trước** dòng `main "$@"`, nên đều tồn tại lúc `main` chạy. Biến `SMOKE_URL`, `SMOKE_TIMEOUT`, `SRP_TAG`, `WEB_TAG` được các hàm con đọc qua phạm vi động của bash (`local` trong `main` nhìn thấy được từ hàm được `main` gọi).

- [ ] **Step 2: Viết `tools/deploy/restore.sh`**

```bash
#!/usr/bin/env bash
# Khoi phuc mot ban sao luu do deploy.sh tao. GHI DE du lieu hien tai.
#
#   tools/deploy/restore.sh backups/20261201-093000-v1.0.0
#
# Sau khi khoi phuc, chay tools/deploy/deploy.sh <tag cua ban sao luu> de dich vu len lai.
set -euo pipefail

SRP_HOME="${SRP_HOME:-$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)}"
cd "$SRP_HOME"

thu_muc="${1:?Cach dung: restore.sh <thu muc sao luu>}"
thu_muc="${thu_muc%/}"
[ -f "$thu_muc/srp.dump" ] || { echo "Khong thay $thu_muc/srp.dump" >&2; exit 2; }
[ -f "$thu_muc/uploads.tgz" ] || { echo "Khong thay $thu_muc/uploads.tgz" >&2; exit 2; }

echo "Sap GHI DE database srp va anh upload bang ban sao luu: $thu_muc"
printf 'Go "khoi phuc" de tiep tuc: '
read -r tra_loi
[ "$tra_loi" = "khoi phuc" ] || { echo "Da huy."; exit 1; }

echo "Dung cac dich vu ung dung (giu ha tang)..."
docker stop srp-nginx srp-api-gateway srp-identity-service srp-residence-service \
  srp-access-service srp-billing-service srp-agent-service srp-ai-service >/dev/null

echo "Khoi phuc Postgres..."
docker exec -i srp-postgres pg_restore -U srp_admin -d srp --clean --if-exists < "$thu_muc/srp.dump"

echo "Khoi phuc anh upload..."
docker run --rm -v srp_residence_uploads:/d -v "$PWD/$thu_muc":/b:ro alpine:3 \
  sh -c 'find /d -mindepth 1 -delete && tar xzf /b/uploads.tgz -C /d'

echo "Xong. Chay tools/deploy/deploy.sh <tag> de dich vu len lai."
```

- [ ] **Step 3: Cấp quyền chạy và kiểm cú pháp**

```bash
cd /Users/mac/srp-deploy
chmod +x tools/deploy/deploy.sh tools/deploy/restore.sh
bash -n tools/deploy/deploy.sh && bash -n tools/deploy/restore.sh && echo CU_PHAP_OK
docker run --rm -v "$PWD/tools/deploy:/mnt:ro" koalaman/shellcheck:stable /mnt/deploy.sh /mnt/restore.sh && echo SHELLCHECK_OK
```

Expected: `CU_PHAP_OK` và `SHELLCHECK_OK`.

- [ ] **Step 4: Kiểm các nhánh từ chối (không đụng tới Docker đang chạy)**

Chạy trong một bản clone tạm để không ảnh hưởng worktree:

```bash
TMP=$(mktemp -d) && git clone --quiet /Users/mac/srp-deploy "$TMP/srp" && cd "$TMP/srp"
git checkout --quiet feat/deploy-demo
tools/deploy/deploy.sh; echo "ma=$?"
tools/deploy/deploy.sh --rollback; echo "ma=$?"
tools/deploy/deploy.sh v9.9.9; echo "ma=$?"
cp .env.prod.example .env.prod
tools/deploy/deploy.sh v9.9.9; echo "ma=$?"
cd / && rm -rf "$TMP"
```

Expected, lần lượt:
1. `LOI: Cach dung: deploy.sh <tag> ...`, `ma=2`
2. `LOI: Chua co ban truoc do de quay ve`, `ma=2`
3. `LOI: Thieu .env.prod`, `ma=2`
4. `LOI: Khong co tag v9.9.9.`, `ma=2`

Không lần nào được chạy tới `docker compose pull` hay `up`. (Luồng deploy thật được nghiệm thu trên máy chủ ở Task 9: máy dev dùng chung tên container `srp-*` và volume `srp_*` với stack dev, nên không chạy thử `up` ở đây.)

- [ ] **Step 5: Commit**

```bash
cd /Users/mac/srp-deploy
git add tools/deploy
git commit -m "feat:[Deploy] deploy.sh: checkout tag, sao luu Postgres + uploads, keo image, khoi dong, smoke test qua nginx, tu quay ve ban truoc khi hong; restore.sh khoi phuc ban sao luu"
```

---

### Task 6: Workflow `release.yml` và `deploy.yml` (repo backend)

**Files:**
- Create: `.github/workflows/release.yml`, `.github/workflows/deploy.yml`

**Interfaces:**
- Consumes: `tools/deploy/deploy.sh <tag> [--web-tag <tag>]` (Task 5); runner nhãn `srp-demo`; máy chủ đã `docker login ghcr.io` sẵn (Task 8) nên job deploy không đăng nhập lại.
- Produces: image `ghcr.io/smart-apartment-platform/<service>:<tag>` đa kiến trúc (amd64 + arm64) cho 7 service.

- [ ] **Step 1: Viết `.github/workflows/release.yml`**

```yaml
# =============================================================================
# Day tag v* -> test -> build 7 image len GHCR (amd64 + arm64) -> deploy len may chu demo.
# Thiet ke: docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md
# =============================================================================
name: Release

on:
  push:
    tags: ['v*']

permissions:
  contents: read
  packages: write

env:
  REGISTRY: ghcr.io/smart-apartment-platform

jobs:

  # --- Giong job build-backend cua ci.yml: khong phat hanh ban test do --------
  test:
    runs-on: ubuntu-latest
    services:
      postgres:
        image: postgres:17
        env:
          POSTGRES_USER: srp
          POSTGRES_PASSWORD: srp
          POSTGRES_DB: srp
        ports:
          - 5432:5432
        options: >-
          --health-cmd "pg_isready -U srp -d srp"
          --health-interval 10s
          --health-timeout 5s
          --health-retries 10
    env:
      TEST_DB_URL: jdbc:postgresql://localhost:5432/srp
      TEST_DB_USER: srp
      TEST_DB_PASSWORD: srp
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - run: mvn -B -f backend/pom.xml verify

  # --- Build tung image tren runner dung kien truc (khong QEMU: insightface phai
  #     bien dich tu nguon tren arm64, gia lap rat cham). Moi kien truc day mot tag
  #     phu <tag>-amd64 / <tag>-arm64; job manifest gop lai thanh <tag>.
  #     Chot may chu la x86 thi bo `arm64` khoi matrix (va nguoc lai).
  build:
    needs: test
    strategy:
      fail-fast: true
      matrix:
        arch: [amd64, arm64]
        service:
          - api-gateway
          - identity-service
          - residence-service
          - access-service
          - billing-service
          - agent-service
          - ai-service
    runs-on: ${{ matrix.arch == 'arm64' && 'ubuntu-24.04-arm' || 'ubuntu-latest' }}
    steps:
      - uses: actions/checkout@v4
      - uses: docker/setup-buildx-action@v3
      - uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}
      - uses: docker/build-push-action@v6
        with:
          # Dich vu Java: context la backend/ (Maven multi-module). ai-service: context rieng.
          context: ${{ matrix.service == 'ai-service' && 'ai-service' || 'backend' }}
          file: ${{ matrix.service == 'ai-service' && 'ai-service/Dockerfile' || format('backend/{0}/Dockerfile', matrix.service) }}
          push: true
          provenance: false
          tags: ${{ env.REGISTRY }}/${{ matrix.service }}:${{ github.ref_name }}-${{ matrix.arch }}
          cache-from: type=gha,scope=${{ matrix.service }}-${{ matrix.arch }}
          cache-to: type=gha,scope=${{ matrix.service }}-${{ matrix.arch }}

  manifest:
    needs: build
    runs-on: ubuntu-latest
    strategy:
      matrix:
        service:
          - api-gateway
          - identity-service
          - residence-service
          - access-service
          - billing-service
          - agent-service
          - ai-service
    steps:
      - uses: docker/setup-buildx-action@v3
      - uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}
      - name: Gop manifest da kien truc
        env:
          IMG: ${{ env.REGISTRY }}/${{ matrix.service }}
          TAG: ${{ github.ref_name }}
        run: docker buildx imagetools create -t "$IMG:$TAG" "$IMG:$TAG-amd64" "$IMG:$TAG-arm64"

  deploy:
    needs: manifest
    runs-on: [self-hosted, srp-demo]
    concurrency:
      group: deploy-demo
      cancel-in-progress: false
    steps:
      - name: Deploy len may chu demo
        env:
          TAG: ${{ github.ref_name }}
        run: |
          set -o pipefail
          "${SRP_HOME:-$HOME/srp}/tools/deploy/deploy.sh" "$TAG" 2>&1 | tee deploy.log
      - name: Tom tat
        if: always()
        run: |
          { echo '```'; tail -n 30 deploy.log 2>/dev/null || echo 'khong co log'; echo '```'; } >> "$GITHUB_STEP_SUMMARY"
```

- [ ] **Step 2: Viết `.github/workflows/deploy.yml`**

```yaml
# =============================================================================
# Bam tay: deploy lai hoac quay ve mot tag DA CO image tren GHCR.
# =============================================================================
name: Deploy

on:
  workflow_dispatch:
    inputs:
      tag:
        description: 'Tag backend can chay (vd v1.0.0)'
        required: true
        type: string
      web_tag:
        description: 'Ghi de tag image web (de trong = theo deploy/versions.env cua tag backend)'
        required: false
        type: string

permissions:
  contents: read

jobs:
  deploy:
    runs-on: [self-hosted, srp-demo]
    concurrency:
      group: deploy-demo
      cancel-in-progress: false
    steps:
      - name: Deploy len may chu demo
        env:
          TAG: ${{ inputs.tag }}
          WEB_TAG_INPUT: ${{ inputs.web_tag }}
        run: |
          set -o pipefail
          if [ -n "$WEB_TAG_INPUT" ]; then
            "${SRP_HOME:-$HOME/srp}/tools/deploy/deploy.sh" "$TAG" --web-tag "$WEB_TAG_INPUT" 2>&1 | tee deploy.log
          else
            "${SRP_HOME:-$HOME/srp}/tools/deploy/deploy.sh" "$TAG" 2>&1 | tee deploy.log
          fi
      - name: Tom tat
        if: always()
        run: |
          { echo '```'; tail -n 30 deploy.log 2>/dev/null || echo 'khong co log'; echo '```'; } >> "$GITHUB_STEP_SUMMARY"
```

Giá trị nhập (`inputs.tag`, `inputs.web_tag`) đi qua `env:` rồi mới vào shell, không nội suy thẳng `${{ }}` trong `run:`, để tránh chèn lệnh.

- [ ] **Step 3: Kiểm cú pháp workflow**

```bash
cd /Users/mac/srp-deploy
docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:latest -color
```

Expected: không in gì, mã thoát 0. (actionlint có thể cảnh báo nhãn runner lạ `srp-demo`; nếu có, tạo `.github/actionlint.yaml` với nội dung `self-hosted-runner:\n  labels:\n    - srp-demo` rồi chạy lại.)

- [ ] **Step 4: Commit và đẩy nhánh**

```bash
git add .github
git commit -m "feat:[CI] release.yml: tag v* -> test -> build 7 image len GHCR (amd64+arm64) -> deploy qua self-hosted runner; deploy.yml bam tay de deploy lai/quay ve mot tag"
git push -u origin feat/deploy-demo
```

Đẩy nhánh là bước ra ngoài: chỉ làm khi người dùng đã đồng ý đẩy. Workflow `release.yml` chỉ chạy khi có tag `v*`, nên đẩy nhánh chưa kích hoạt build image.

---

### Task 7: Image `web` (repo frontend)

**Files (trong `/Users/mac/smart-apartment-platform/frontend`, là repo git riêng):**
- Create: `Dockerfile`, `.dockerignore`, `.github/workflows/release.yml`

**Interfaces:**
- Produces: image `ghcr.io/smart-apartment-platform/web:<tag>`; file tĩnh tại `/usr/share/nginx/html`, có `index.html` chứa `<div id="root">`.

- [ ] **Step 1: Tạo nhánh từ `origin/main` của repo frontend**

Thư mục `frontend/` đang ở nhánh `feat/agent-hien-model` và có thay đổi dở, nên dùng worktree:

```bash
cd /Users/mac/smart-apartment-platform/frontend
git fetch origin
git worktree add -b feat/deploy-image ../../srp-frontend-deploy origin/main
cd ../../srp-frontend-deploy
```

- [ ] **Step 2: Viết `.dockerignore`**

```
node_modules
dist
.git
.github
.claude
.superpowers
*.local
```

- [ ] **Step 3: Viết `Dockerfile`**

```dockerfile
# Image `web`: nginx + ban build cua frontend. Cau hinh nginx (proxy /api, /ws, /go2rtc)
# KHONG nam o day — may chu mount infra/nginx/nginx.conf cua repo backend.

# Stage build luon chay tren kien truc cua may build ($BUILDPLATFORM): ket qua chi la
# file tinh, nen build da kien truc khong can gia lap.
FROM --platform=$BUILDPLATFORM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
RUN npm run build

FROM nginx:1.29-alpine
COPY --from=build /app/dist /usr/share/nginx/html
```

- [ ] **Step 4: Build và kiểm trên máy**

```bash
docker build -t srp-web:thu .
docker run --rm -d --name srp-web-thu -p 127.0.0.1:18080:80 srp-web:thu
sleep 2
curl -fsS http://127.0.0.1:18080/ | grep -c 'id="root"'
docker rm -f srp-web-thu
```

Expected: build xong không lỗi; `curl` in `1`.

- [ ] **Step 5: Viết `.github/workflows/release.yml`**

```yaml
# Day tag v* -> build image `web` (amd64 + arm64) len GHCR.
# Khong tu deploy: phien ban web tren may chu demo do deploy/versions.env cua repo backend ghim.
name: Release

on:
  push:
    tags: ['v*']

permissions:
  contents: read
  packages: write

jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: docker/setup-buildx-action@v3
      - uses: docker/login-action@v3
        with:
          registry: ghcr.io
          username: ${{ github.actor }}
          password: ${{ secrets.GITHUB_TOKEN }}
      - uses: docker/build-push-action@v6
        with:
          context: .
          push: true
          provenance: false
          # Stage cuoi chi COPY file tinh (khong RUN), nen build ca hai kien truc khong can QEMU.
          platforms: linux/amd64,linux/arm64
          tags: ghcr.io/smart-apartment-platform/web:${{ github.ref_name }}
          cache-from: type=gha
          cache-to: type=gha
```

- [ ] **Step 6: Kiểm cú pháp workflow và commit**

```bash
docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:latest -color
git add Dockerfile .dockerignore .github
git commit -m "feat:[FE] Image web (nginx + dist) va release.yml: day tag v* thi build image len GHCR cho may chu demo"
git push -u origin feat/deploy-image
```

Expected: actionlint không in gì. Đẩy nhánh chỉ khi người dùng đã đồng ý.

---

### Task 8: Tài liệu vận hành `docs/van-hanh-demo.md`

**Files:**
- Create: `docs/van-hanh-demo.md` (trong worktree backend)

**Interfaces:**
- Consumes: mọi tên lệnh, biến và file ở Task 4–7.

- [ ] **Step 1: Viết tài liệu**

````markdown
# Vận hành bản demo — cài máy chủ, deploy, ngày bảo vệ

> Lắp đặt camera, ESP32 và mạng: xem `docs/trien-khai-tai-cho.md`.
> Vì sao làm thế này: xem `docs/superpowers/specs/2026-11-19-deploy-demo-cicd-design.md`.

## 1. Cài máy chủ lần đầu

Cần: Docker với Compose ≥ 2.24 (`docker compose version`), git, curl. RAM ≥ 16 GB, đĩa trống ≥ 30 GB.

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
| `MOMO_*`, `FPT_AI_API_KEY`, `AGENT_*` | Chép từ `.env` của máy dev |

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

Chỉ đăng ký khi repo backend là **private**. Nếu repo public: Settings → Actions → General → *Require approval for all external contributors* trước.

GitHub → repo backend → Settings → Actions → Runners → *New self-hosted runner*, làm theo lệnh hiển thị, với:

```bash
./config.sh --url https://github.com/smart-apartment-platform/backend --token <token trên trang> --labels srp-demo --name srp-demo
sudo ./svc.sh install && sudo ./svc.sh start      # Linux
./svc.sh install && ./svc.sh start                # macOS (chạy khi người dùng đăng nhập)
```

Runner chạy bằng chính người dùng đã `docker login` và sở hữu `~/srp`. Nếu cài ở thư mục khác, thêm `SRP_HOME=<đường dẫn>` vào file `.env` trong thư mục runner rồi khởi động lại dịch vụ.

## 5. Deploy

| Việc | Cách |
|---|---|
| Phát hành bản mới | `git tag v1.0.0 && git push origin v1.0.0` ở repo backend. Theo dõi ở tab Actions → *Release* |
| Deploy lại / quay về một tag | Actions → *Deploy* → *Run workflow*, nhập tag |
| Deploy tay trên máy chủ | `~/srp/tools/deploy/deploy.sh v1.0.0` |
| Quay về bản trước | `~/srp/tools/deploy/deploy.sh --rollback` |
| Đưa bản web mới | Đẩy tag ở repo frontend, chờ *Release* xanh, sửa `WEB_TAG` trong `deploy/versions.env`, đẩy tag backend mới. Khi gấp: *Deploy* với ô `web_tag` |
| Xem đang chạy bản nào | `cat ~/srp/.deploy-state` |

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
````

- [ ] **Step 2: Kiểm các lệnh sinh khóa JWT chạy được**

```bash
T=$(mktemp -d) && cd "$T"
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt.pem
openssl pkcs8 -topk8 -nocrypt -in jwt.pem -outform DER | base64 | tr -d '\n' | wc -c
openssl rsa -in jwt.pem -pubout -outform DER 2>/dev/null | base64 | tr -d '\n' | wc -c
cd / && rm -rf "$T"
```

Expected: hai số, khoảng `1624` và `392` (một dòng Base64, không rỗng).

- [ ] **Step 3: Commit**

```bash
cd /Users/mac/srp-deploy
git add docs/van-hanh-demo.md
git commit -m "docs:[Deploy] van-hanh-demo.md: cai may chu lan dau, .env.prod, tunnel, runner, cach deploy/rollback/khoi phuc, runbook ngay bao ve"
git push
```

---

### Task 9: Nghiệm thu trên máy chủ

Làm trên máy chủ thật, sau khi hai nhánh đã merge vào `main` của hai repo. Không có mã mới; mỗi bước là một tiêu chí ở mục 10 của spec. Bước nào hỏng thì sửa ở nhánh mới, đẩy tag `rc` tiếp theo, làm lại từ bước đó.

**Điều kiện trước:** đã chốt máy chủ (mục 12.1 của spec) và biết repo backend là private (mục 12.2). Nếu máy chủ là x86, bỏ `arm64` khỏi `matrix.arch` và bỏ `"$IMG:$TAG-arm64"` trong job `manifest` của `release.yml` trước khi đẩy tag; nếu là Mac ARM thì bỏ `amd64` tương ứng.

- [ ] **Step 1: Phát hành image web**

```bash
cd <repo frontend, nhánh main đã có Task 7>
git tag v0.1.0 && git push origin v0.1.0
```

Expected: workflow *Release* của repo frontend xanh; `docker manifest inspect ghcr.io/smart-apartment-platform/web:v0.1.0` liệt kê cả `amd64` và `arm64`.

- [ ] **Step 2: Cài máy chủ theo `docs/van-hanh-demo.md` mục 1–4**

Expected: `tailscale funnel status` có địa chỉ; runner hiện *Idle* trên GitHub với nhãn `srp-demo`.

- [ ] **Step 3: Phát hành bản backend đầu tiên**

```bash
cd <repo backend, nhánh main>
git tag v0.1.0-rc1 && git push origin v0.1.0-rc1
```

Expected: *Release* xanh cả 4 job; phần tóm tắt job `deploy` có dòng `XONG: dang chay v0.1.0-rc1 (web v0.1.0)`. Trên máy chủ: `cat ~/srp/.deploy-state` có `CURRENT=v0.1.0-rc1`.

Nếu job `build` kiến trúc `arm64` nằm ở trạng thái chờ runner mãi: gói GitHub của tổ chức không có runner `ubuntu-24.04-arm` cho repo private. Bỏ `arm64` khỏi matrix (máy chủ x86) hoặc đổi máy chủ; ghi lại vào spec mục 12.

- [ ] **Step 4: Nạp dữ liệu và kiểm từ bên ngoài**

```bash
cd ~/srp && SEED_GATEWAY=http://127.0.0.1 node tools/seed/index.mjs
```

Expected: `XONG, không lỗi.` Sau đó từ điện thoại dùng 4G mở `PUBLIC_BASE_URL`: đăng nhập được, đổi mật khẩu admin, xem được video camera trực tiếp, mở cửa bằng khuôn mặt.

- [ ] **Step 5: Deploy lại và quay về bằng nút bấm**

Đẩy thêm tag `v0.1.0-rc2` (cùng commit cũng được), chờ xanh. Rồi Actions → *Deploy* → nhập `v0.1.0-rc1`.

Expected: `.deploy-state` có `CURRENT=v0.1.0-rc1`, `PREVIOUS=v0.1.0-rc2`. Có 2 thư mục trong `~/srp/backups`.

- [ ] **Step 6: Bản hỏng phải tự quay về**

Trên máy chủ, giả lập image hỏng bằng một tag web không tồn tại:

```bash
~/srp/tools/deploy/deploy.sh v0.1.0-rc2 --web-tag v0.0.0-khong-co; echo "ma=$?"
cat ~/srp/.deploy-state
curl -s http://127.0.0.1/api/v1/identity/actuator/health
```

Expected: script in `HONG: ban v0.1.0-rc2 khong qua kiem tra`, `Da quay ve v0.1.0-rc1`, `ma=1`; `.deploy-state` vẫn `CURRENT=v0.1.0-rc1`; health trả `UP`.

- [ ] **Step 7: Đường chạy tay khi không có runner**

```bash
sudo ./svc.sh stop        # trong thư mục runner (macOS: bỏ sudo)
~/srp/tools/deploy/deploy.sh v0.1.0-rc2; echo "ma=$?"
sudo ./svc.sh start
```

Expected: `XONG: dang chay v0.1.0-rc2`, `ma=0`.

- [ ] **Step 8: Khởi động lại máy chủ**

Khởi động lại máy, không thao tác gì thêm, chờ 5 phút.

Expected: `docker ps` có đủ 15 container `Up`; `PUBLIC_BASE_URL` mở được từ 4G; đăng nhập cũ **vẫn còn hiệu lực** (khóa JWT và `kid` cố định, Task 3).

- [ ] **Step 9: Cổng lộ ra LAN**

Từ một máy khác trong cùng LAN:

```bash
nmap -Pn -p 80,1883,1984,5432,6379,8000,8025,27017,29092 <LAN_IP>
```

Expected: chỉ `1883` là `open`.

- [ ] **Step 10: Chạy checklist tại chỗ**

Chạy toàn bộ mục 10 của `docs/trien-khai-tai-cho.md`. Ghi kết quả từng dòng vào `docs/ket-qua-test-full-luong.md` (mục mới "Nghiệm thu bản demo"), commit:

```bash
git add docs/ket-qua-test-full-luong.md
git commit -m "docs:[Deploy] Ket qua nghiem thu ban demo tren may chu tai cho"
```
