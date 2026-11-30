# Tài liệu Kiến trúc Hệ thống

**Đề tài:** Nền tảng quản trị thông minh dành cho Ban quản lý chung cư — tích hợp AI Agent và Computer Vision để tự động hóa kiểm soát ra vào

| | |
|---|---|
| **Loại tài liệu** | Software Architecture Document (SAD) |
| **Phiên bản** | 2.0 |
| **Ngày lập** | 2026-08-03 |
| **Quy mô nhóm** | 2 thành viên |
| **Thời gian** | ~4 tháng (16 tuần), bao gồm viết báo cáo |
| **Trạng thái** | ✅ **ĐÃ CHỐT KIẾN TRÚC** — chờ xác nhận với GVHD |

---

## ✅ Bảng chốt kiến trúc

Các quyết định dưới đây **đã đóng băng**. Từ thời điểm này, mọi thay đổi phải đi qua một ADR mới và được ghi vào [Lịch sử thay đổi](#lịch-sử-thay-đổi) — không sửa ngầm trong lúc code.

| # | Hạng mục | Quyết định | ADR |
|---|---|---|---|
| 1 | Kiến trúc tổng thể | Microservices — **5 dịch vụ + 1 Gateway** | 0001 |
| 2 | Dịch vụ AI | Tách riêng, Python + FastAPI | 0002 |
| 3 | Giao tiếp giữa dịch vụ | Kafka + **local read model** (CQRS-lite) | 0003 |
| 4 | Đảm bảo sự kiện | Transactional Outbox | 0007 |
| 5 | Kho dữ liệu | PostgreSQL (chân lý) · pgvector (embedding) · MongoDB (nhật ký) · Redis (nóng) · S3 (đối tượng) | 0004, 0009 |
| 6 | Xác thực | JWT RS256 · verify tại Gateway · refresh rotation + jti blacklist | 0005 |
| 7 | Điểm vào | Nginx (TLS/static) → Spring Cloud Gateway → dịch vụ | 0005 |
| 8 | WebSocket | Qua Gateway → `access-service`; fan-out qua Redis pub/sub | 0005 |
| 9 | Thông báo | Module `notify` **bên trong** `access-service` — không tách dịch vụ | 0010 |
| 10 | Ghi nhật ký | Mỗi dịch vụ ghi thẳng MongoDB — **không có `mongo-sink`** | 0011 |
| 11 | Đọc camera | `ai-service` tự đọc RTSP, lọc theo tầng, 1–2 fps | 0008 |
| 12 | Điều khiển cổng | Interface `GateController`, bản demo dùng hiện thực mô phỏng | 0008 |
| 13 | Repository | Monorepo | 0006 |

**Danh sách dịch vụ đã chốt — 6 tiến trình ứng dụng:**

```
api-gateway · identity-service · residence-service · access-service · billing-service · ai-service
```

**Van xả duy nhất được phép dùng mà không cần ADR mới:** gộp `billing-service` vào `residence-service` nếu đến tuần 11 chưa khởi động ([4.3](#43-van-xả-tiến-độ)). Mọi thay đổi khác về ranh giới dịch vụ đều cần ADR.

### Còn phụ thuộc bên ngoài (không chặn việc bắt đầu code)

| Việc | Ảnh hưởng |
|---|---|
| Xác nhận mô tả đề tài với GVHD | Không đổi kiến trúc; chỉ đổi cách diễn đạt trong báo cáo |
| RAM máy từng thành viên | Cách cấu hình `docker-compose`, không đổi kiến trúc |
| Tài khoản AWS + budget alert | Chặn tính năng upload ảnh, không chặn khung dự án |
| Nguồn camera khi demo | Chặn tuần 6, không chặn tuần 1–5 |

---

## Mục lục

1. [Mô tả đề tài và ràng buộc](#1-mô-tả-đề-tài-và-ràng-buộc)
2. [Phạm vi hệ thống](#2-phạm-vi-hệ-thống)
3. [Kiến trúc tổng thể](#3-kiến-trúc-tổng-thể)
4. [Phân rã dịch vụ](#4-phân-rã-dịch-vụ)
5. [Giao tiếp giữa các dịch vụ](#5-giao-tiếp-giữa-các-dịch-vụ)
6. [Chiến lược dữ liệu](#6-chiến-lược-dữ-liệu)
7. [Luồng nghiệp vụ trọng tâm](#7-luồng-nghiệp-vụ-trọng-tâm-kiểm-soát-ra-vào)
8. [Thiết kế AI Agent](#8-thiết-kế-ai-agent)
9. [Bảo mật](#9-bảo-mật)
10. [Hạ tầng và triển khai](#10-hạ-tầng-và-triển-khai)
11. [Lộ trình thực hiện](#11-lộ-trình-thực-hiện)
12. [Quản lý rủi ro và giới hạn phạm vi](#12-quản-lý-rủi-ro-và-giới-hạn-phạm-vi)
13. [Chuẩn bị bảo vệ](#13-chuẩn-bị-bảo-vệ)
14. [Phụ lục](#14-phụ-lục)

---

## 1. Mô tả đề tài và ràng buộc

### 1.1. Mô tả đề tài đã đăng ký

> Sinh viên xây dựng một nền tảng quản trị thông minh dành cho Ban quản lý chung cư, cho phép quản lý toàn diện thông tin cư dân, căn hộ, phương tiện, khách đến thăm, hóa đơn dịch vụ và các hoạt động vận hành trên một hệ thống tập trung.
>
> Tại khu vực cổng, hệ thống ứng dụng Computer Vision để nhận diện khuôn mặt và biển số xe. Kết quả nhận diện được đối chiếu với dữ liệu đã đăng ký nhằm xác định quyền truy cập, hỗ trợ tự động mở cổng và ghi nhận lịch sử ra vào. Khi phát hiện người lạ, phương tiện chưa đăng ký hoặc trường hợp không đủ quyền truy cập, hệ thống gửi cảnh báo đến Ban quản lý để xử lý kịp thời.
>
> AI được tích hợp để hỗ trợ người dùng tương tác với hệ thống bằng ngôn ngữ tự nhiên. Người dùng có thể yêu cầu thống kê số lượng cư dân, phương tiện và khách đang có mặt; tra cứu các căn hộ chưa thanh toán phí; tổng hợp doanh thu dịch vụ; kiểm tra lịch sử ra vào; hoặc phân tích các sự kiện an ninh trong một khoảng thời gian xác định.
>
> Hệ thống cung cấp dashboard trực quan, giúp Ban quản lý theo dõi tình trạng vận hành, tỷ lệ sử dụng bãi xe, tình hình thu phí và các cảnh báo an ninh. Giải pháp được phát triển theo kiến trúc Microservices; sử dụng PostgreSQL để lưu trữ dữ liệu nghiệp vụ, MongoDB để lưu nhật ký và sự kiện AI, Redis để lưu dữ liệu được truy cập thường xuyên và Kafka để trao đổi sự kiện giữa các dịch vụ.

### 1.2. Ràng buộc rút ra từ mô tả

Mô tả đề tài là căn cứ hội đồng đối chiếu khi chấm. Công nghệ nào được nêu đích danh thì bắt buộc phải hiện diện trong hệ thống **và phải có vai trò kỹ thuật giải thích được**.

| 🔒 Bị khóa bởi mô tả | 🔓 Nhóm còn quyền quyết định |
|---|---|
| Kiến trúc Microservices | **Số lượng dịch vụ** (mô tả không nêu) |
| PostgreSQL — dữ liệu nghiệp vụ | Ranh giới giữa các dịch vụ |
| MongoDB — nhật ký và sự kiện AI | Số lượng camera khi demo |
| Redis — dữ liệu truy cập thường xuyên | Cổng mở thật hay mô phỏng |
| Kafka — trao đổi sự kiện giữa dịch vụ | Model AI cụ thể |
| Nhận diện khuôn mặt + biển số xe | Có Digital Twin hay không |
| Tự động mở cổng, ghi lịch sử, cảnh báo | Phạm vi triển khai (local / AWS) |
| AI Agent với 5 nhóm truy vấn | Có tích hợp cổng thanh toán hay không |
| Dashboard: vận hành, bãi xe, thu phí, an ninh | |

> **Ghi chú quan trọng:** Mô tả **không quy định số lượng dịch vụ**. Đây là khoảng linh hoạt lớn nhất của nhóm và là cơ sở cho quyết định phân rã ở [Mục 4](#4-phân-rã-dịch-vụ).

### 1.3. Ràng buộc phi kỹ thuật

| Ràng buộc | Giá trị | Hệ quả |
|---|---|---|
| Nhân lực | 2 thành viên | Không thể vận hành hạ tầng phức tạp |
| Thời gian | 16 tuần, gồm cả viết báo cáo | Thực tế chỉ ~13 tuần lập trình |
| Mục tiêu kép | Bảo vệ khóa luận + portfolio | Ưu tiên tính năng demo được |
| Loại trừ | Kubernetes, Eureka, Config Server, Service Mesh | Vận hành bằng Docker Compose |

---

## 2. Phạm vi hệ thống

### 2.1. Trong phạm vi (bắt buộc — theo mô tả đề tài)

| Nhóm | Chức năng |
|---|---|
| **Quản trị** | Cư dân · Căn hộ · Phương tiện · Khách thăm · Hóa đơn dịch vụ |
| **Kiểm soát ra vào** | Nhận diện khuôn mặt · Nhận diện biển số · Đối chiếu quyền · Tự động mở cổng · Nhật ký ra vào |
| **Cảnh báo** | Người lạ · Phương tiện chưa đăng ký · Không đủ quyền truy cập |
| **AI Agent** | Thống kê người/xe/khách đang có mặt · Căn hộ chưa thanh toán · Doanh thu dịch vụ · Lịch sử ra vào · Phân tích sự kiện an ninh |
| **Dashboard** | Tình trạng vận hành · Tỷ lệ sử dụng bãi xe · Tình hình thu phí · Cảnh báo an ninh |

### 2.2. Ngoài phạm vi (có chủ đích — nêu rõ trong báo cáo)

| Hạng mục | Lý do loại trừ |
|---|---|
| **Digital Twin 2D** | **Không có trong mô tả đề tài.** Tính năng cộng thêm, chỉ thực hiện nếu còn thời gian sau tuần 13 |
| **Cổng thanh toán trực tuyến** (VNPay/Momo) | Đã đưa MoMo sandbox vào phạm vi — xem ADR 0012. VNPay vẫn ngoài phạm vi. |
| **Điều khiển barrier vật lý** | Trừu tượng hóa qua interface `GateController`, hiện thực mô phỏng |
| **Huấn luyện model từ đầu** | Sử dụng model pretrained; trọng tâm đề tài là tích hợp hệ thống, không phải nghiên cứu model |
| **Ứng dụng di động cho cư dân** | Chỉ làm web cho Ban quản lý |
| **Đa tòa nhà / multi-tenant** | Phạm vi 1 tòa nhà |
| **High Availability, auto-scaling** | Triển khai single-node |

> ⚠️ **Lưu ý phạm vi:** So với dự kiến ban đầu của nhóm, mô tả đề tài **bổ sung hạng mục hóa đơn dịch vụ** (ước tính ~2 tuần) và **không yêu cầu Digital Twin** (tiết kiệm ~1.5 tuần). Cần cân đối lại kế hoạch theo [Mục 11](#11-lộ-trình-thực-hiện).

---

## 3. Kiến trúc tổng thể

### 3.1. Sơ đồ tổng quan

```
                                 Browser
                                    │
                           ┌────────▼─────────┐
                           │      Nginx       │  TLS · React static
                           └────────┬─────────┘
                           ┌────────▼─────────┐
                           │   API Gateway    │  Spring Cloud Gateway
                           │  verify JWT 1 lần│  routing · rate-limit (Redis)
                           └────────┬─────────┘
           ┌──────────┬─────────────┼─────────────┬──────────────┐
           ▼          ▼             ▼             ▼              ▼
     ┌──────────┐┌──────────┐ ┌──────────┐ ┌──────────┐  ┌─────────────┐
     │ identity ││residence │ │  access  │ │ billing  │  │ ai-service  │
     │  (Java)  ││  (Java)  │ │  (Java)  │ │  (Java)  │  │  (Python)   │
     ├──────────┤├──────────┤ ├──────────┤ ├──────────┤  ├─────────────┤
     │ auth     ││ cư dân   │ │ ra/vào ★ │ │ hóa đơn  │  │ face (ONNX) │
     │ user     ││ căn hộ   │ │ cảnh báo │ │ thanh    │  │ OCR biển số │
     │ RBAC     ││ phương   │ │ mở cổng  │ │  toán    │  │ OCR CCCD    │
     │ JWT      ││  tiện    │ │ dashboard│ │ công nợ  │  │ LLM agent   │
     │          ││ khách    │ │ notify+WS│ │ doanh thu│  │ pgvector    │
     └────┬─────┘└────┬─────┘ └────┬─────┘ └────┬─────┘  └──────┬──────┘
          │           │            │            │               │
          └───────────┴────────────┼────────────┴───────────────┘
                                   ▼
                        ┌─────────────────────┐
                        │   Kafka (KRaft)     │  ★ xương sống sự kiện
                        └──────────┬──────────┘
                                   │
           ┌───────────────┬───────┴────────┐
           ▼               ▼                ▼
     ┌───────────┐  ┌───────────┐    ┌───────────┐
     │PostgreSQL │  │  MongoDB  │    │   Redis   │
     │ schema    │  │ nhật ký + │    │ cache nóng│
     │ theo dịch │  │ sự kiện AI│    │ pub/sub   │
     │ vụ        │  │ hội thoại │    │ jti, rate │
     │ +pgvector │  │           │    │ occupancy │
     └───────────┘  └───────────┘    └───────────┘
     └──────── tự vận hành trong Docker ─────────┘

     ╔══════════════════════════════════════════╗
     ║  AWS S3  —  dịch vụ ngoài, không container║
     ║  ảnh khuôn mặt · snapshot · biển số · CCCD║
     ║  truy cập bằng presigned URL, bucket private║
     ╚═══════════════════▲══════════════════════╝
                         │  AWS SDK (không qua Kafka)
        ai-service · residence-service · access-service
```

### 3.2. Nguyên tắc kiến trúc

| # | Nguyên tắc | Diễn giải |
|---|---|---|
| 1 | **Ranh giới dịch vụ phải có lý do kỹ thuật** | Mỗi lần tách phải trả lời được: khác đặc tính tải, khác vòng đời, hay khác hệ sinh thái? |
| 2 | **Database per service** | Không dịch vụ nào truy cập trực tiếp dữ liệu của dịch vụ khác |
| 3 | **Đường đi của cổng không có lệnh gọi đồng bộ** | Quyết định ra/vào chỉ đọc dữ liệu cục bộ (xem [5.2](#52-mẫu-local-read-model-cqrs-lite)) |
| 4 | **PostgreSQL là nguồn chân lý duy nhất** | MongoDB chỉ ghi nhật ký, không bao giờ là nguồn chân lý nghiệp vụ |
| 5 | **Xác thực tập trung tại Gateway** | Các dịch vụ phía sau tin tưởng gateway; mạng nội bộ không expose ra ngoài |
| 6 | **Tiết chế hạ tầng** | Không thêm thành phần vận hành nếu chưa có nhu cầu chứng minh được |

---

## 4. Phân rã dịch vụ

### 4.1. Quyết định: 5 dịch vụ + Gateway

Mô tả đề tài yêu cầu kiến trúc Microservices nhưng không quy định số lượng. Nhóm chọn **5 dịch vụ nghiệp vụ + 1 API Gateway**, dựa trên bounded context thay vì một con số định trước.

| Dịch vụ | Ngôn ngữ | Trách nhiệm | Lý do tách (bảo vệ được) |
|---|---|---|---|
| `api-gateway` | Java | Định tuyến, xác thực JWT, rate-limit | Điểm vào duy nhất; xác thực một lần cho cả hệ Java lẫn Python |
| `identity-service` | Java | Đăng nhập, người dùng, vai trò, RBAC, phát hành JWT | **Cross-cutting**: mọi dịch vụ đều cần. Một nguồn chân lý cho phân quyền. Nhỏ và ổn định sau tuần 3 |
| `residence-service` | Java | Cư dân, căn hộ, phương tiện, khách thăm | **Bounded context "đăng ký"**: bốn thực thể ràng buộc chặt với nhau; tách nhỏ hơn sẽ sinh join xuyên dịch vụ |
| `access-service` ★ | Java | Kiểm soát ra vào, quyết định cổng, sự kiện, cảnh báo, **thông báo** (module `notify`), dashboard realtime | **Đặc tính tải hoàn toàn khác**: write-heavy, thời gian thực, ngân sách độ trễ < 1s, phải hoạt động kể cả khi dịch vụ khác ngừng |
| `billing-service` | Java | Hóa đơn dịch vụ, thanh toán, công nợ, doanh thu | **Bounded context độc lập**: chu kỳ theo tháng, yêu cầu audit tài chính, không nằm trên đường đi của cổng |
| `ai-service` | Python | Nhận diện khuôn mặt, OCR biển số/CCCD, LLM Agent | **Khác hệ sinh thái** (ONNX/OpenCV không có trên JVM) · **khác tài nguyên** (CPU/GPU-bound) · **khác vòng đời** (deploy model ≠ deploy nghiệp vụ) · **khác chiều scale** (theo số camera) |

> Không có dòng nào trong cột lý do là *"vì microservices thì phải tách"*. Đó là điểm phân biệt giữa kiến trúc và trang trí kiến trúc.

### 4.2. Các phương án đã cân nhắc

| Phương án | Đánh giá |
|---|---|
| **Modular Monolith + AI Service** | Phù hợp nhất về mặt kỹ thuật với quy mô 2 người/4 tháng, nhưng **trái mô tả đề tài đã đăng ký** → loại |
| **3 dịch vụ** (gateway + core + AI) | `core-service` chứa 10 domain → thực chất là monolith có gateway. Đây là **distributed monolith**, khó bảo vệ khi bị chất vấn → loại |
| **8+ dịch vụ** (tách theo từng thực thể) | Vượt năng lực vận hành của 2 người; sinh nhiều lệnh gọi xuyên dịch vụ cho các thực thể vốn gắn chặt → loại |
| **5 dịch vụ (chọn)** | Mỗi ranh giới có lý do kỹ thuật; khối lượng vừa sức; đúng tinh thần mô tả đề tài |

### 4.3. Van xả tiến độ

Nếu đến **tuần 11** mà `billing-service` chưa khởi động, **gộp `billing` vào `residence-service`**. Đây là dịch vụ dễ gộp nhất vì không nằm trên critical path của cổng. Hệ thống còn 4 dịch vụ — vẫn thỏa mãn mô tả đề tài.

---

## 5. Giao tiếp giữa các dịch vụ

### 5.1. Ba cơ chế, ba vai trò rõ ràng

| Cơ chế | Dùng cho | Không dùng cho |
|---|---|---|
| **REST (đồng bộ)** | Thao tác của người dùng: CRUD, truy vấn, báo cáo | Đường đi của cổng |
| **Kafka (bất đồng bộ)** | Lan truyền thay đổi trạng thái giữa dịch vụ; đồng bộ read model | Truy vấn cần trả lời ngay |
| **WebSocket** | Đẩy dữ liệu server → browser: dashboard, cảnh báo | Giao tiếp giữa dịch vụ |

**Đường đi của WebSocket:** client kết nối `wss://.../ws` **qua Gateway**, Gateway proxy tới `access-service`. Giữ nguyên tắc một điểm vào duy nhất và tái sử dụng khâu xác thực JWT tại biên; các dịch vụ phía sau không mở port ra ngoài. Khi có nhiều instance `access-service`, phát tán qua Redis pub/sub (khóa `ws:broadcast` ở [6.5](#65-redis--cấu-trúc-khóa)).

### 5.2. Mẫu Local Read Model (CQRS-lite)

Đây là quyết định kiến trúc quan trọng nhất của hệ thống.

#### Vấn đề

Khi phương tiện hoặc người đến cổng, `access-service` cần biết: người này là ai, còn hiệu lực không, biển số thuộc về ai, căn hộ có nợ phí không.

**Cách tiếp cận đồng bộ — không khả thi:**

```
access-service ──HTTP──► residence-service   (cư dân còn hiệu lực?)
               ──HTTP──► residence-service   (biển số của ai?)
               ──HTTP──► billing-service     (có nợ phí không?)
```

| Vấn đề | Hệ quả |
|---|---|
| **Độ trễ** | +60–150ms, vượt ngân sách < 1s vốn đã chật vì inference |
| **Khả dụng** | `residence-service` ngừng → **cổng ngừng hoạt động**. Không chấp nhận được với hệ thống kiểm soát vật lý |
| **Coupling** | `access` phụ thuộc cứng vào 2 dịch vụ khác → distributed monolith |

#### Giải pháp

```
residence-service                          access-service
      │                                          │
      │ đăng ký cư dân / phương tiện             │
      ├──► PostgreSQL (nguồn chân lý)            │
      │                                          │
      └──► Kafka: resident.events ───────────────┤
                  vehicle.events                 │
                                                 ▼
                                    ┌──────────────────────────┐
                                    │  Bảng đọc cục bộ (local) │
                                    │  resident_id, họ tên,    │
                                    │  biển số, trạng thái,    │
                                    │  quyền vào khu vực       │
                                    └──────────────────────────┘
                                                 │
                                    tra cứu ~1ms · không gọi mạng
                                                 │
                                    ✅ residence ngừng → cổng vẫn chạy
```

#### Kết quả (đưa vào chương thực nghiệm)

| Tiêu chí | Gọi đồng bộ | Local read model |
|---|---|---|
| Thời gian tra cứu quyền | ~60–150ms | **~1ms** |
| Khi `residence-service` ngừng | ❌ Cổng ngừng | ✅ Cổng vẫn hoạt động |
| Mức độ coupling | Cứng (hard dependency) | Chỉ qua sự kiện |
| Tính nhất quán | Mạnh | Eventual (~< 100ms) |

> **Đánh đổi được chấp nhận:** Dữ liệu trên read model là eventual consistency. Nhóm chấp nhận vì độ trễ đồng bộ dưới 100ms và nghiệp vụ cổng cho phép. **Riêng dữ liệu tài chính luôn đọc trực tiếp từ `billing-service`, không dùng bản sao.**

### 5.3. Danh mục Kafka topic

| Topic | Publisher | Consumer | Ghi chú |
|---|---|---|---|
| `resident.events` | residence | access, billing, ai | registered / updated / deactivated |
| `vehicle.events` | residence | access, ai | registered / removed |
| `visitor.events` | residence | access | invited / checked-in / checked-out |
| `apartment.events` | residence | billing | created / occupancy-changed |
| `ai.recognition` ★ | ai-service | access | Kết quả nhận diện: resident_id, similarity, s3Key (nếu có) |
| `access.events` ★ | access | billing | entry / exit / denied — khối lượng lớn |
| `security.alerts` ★ | access | *(chưa có consumer ngoài — xem ghi chú dưới)* | unknown-person / unregistered-vehicle / unauthorized |
| `billing.events` | billing | access | invoice-issued / payment-received / overdue |

**Chi tiết nghiệp vụ đáng chú ý:** `billing.events → access` cho phép hạn chế quyền gửi xe với căn hộ nợ phí quá hạn. Đây là ràng buộc vận hành có thật trong chung cư, thể hiện nhóm hiểu nghiệp vụ chứ không chỉ ghép công nghệ.

> **Ghi chú về `security.alerts`:** module `notify` nằm trong `access-service` nên nhận cảnh báo qua **Spring event nội bộ**, không vòng qua Kafka. Topic vẫn được publish với hai mục đích: làm **seam để tách `notification-service`** về sau (chỉ cần đổi consumer, không sửa publisher) và phục vụ truy vết.
>
> **Đánh đổi cần biết:** cách này *không* đảm bảo gửi lại cảnh báo nếu SMTP lỗi. Nếu muốn at-least-once cho cảnh báo an ninh, chuyển `notify` sang consume chính topic này — đổi một annotation `@KafkaListener`, không ảnh hưởng phần còn lại. Quyết định lại điểm này nếu tuần 12 còn thời gian.

### 5.4. Cấu hình Kafka

| Tham số | Giá trị | Lý do |
|---|---|---|
| Chế độ | **KRaft** (không Zookeeper) | Giảm 1 container, giảm ~500MB RAM |
| Số broker | 1 | Đủ cho phạm vi 1 tòa nhà; nêu rõ trong phần giới hạn |
| Partitions | 1 (dev) | Đơn giản hóa; production sẽ tăng theo throughput |
| Replication factor | 1 | Single-node deployment |
| Định dạng message | JSON + trường `schemaVersion` | Không dùng Schema Registry để giảm hạ tầng |

### 5.5. Đảm bảo không mất sự kiện

Áp dụng **Transactional Outbox**: mỗi dịch vụ ghi sự kiện vào bảng `outbox` trong **cùng transaction** với dữ liệu nghiệp vụ, một tiến trình nền đọc bảng này và đẩy lên Kafka.

```
BEGIN;
  INSERT INTO resident (...);
  INSERT INTO outbox (topic, payload, created_at) VALUES ('resident.events', ..., now());
COMMIT;
        │
        └──► Outbox publisher (scheduled) ──► Kafka ──► đánh dấu đã gửi
```

Điều này loại bỏ trường hợp *"ghi DB thành công nhưng gửi Kafka thất bại"* — một lỗi kinh điển của kiến trúc event-driven và là câu hỏi hội đồng hay đặt ra.

---

## 6. Chiến lược dữ liệu

### 6.1. Phân vai các kho dữ liệu

| Kho | Vai trò | Vì sao chọn | Dữ liệu cụ thể |
|---|---|---|---|
| **PostgreSQL** | Nguồn chân lý nghiệp vụ | ACID, ràng buộc toàn vẹn, giao dịch tài chính | Cư dân, căn hộ, phương tiện, khách, hóa đơn, thanh toán, access_event |
| **PostgreSQL + pgvector** | Tìm kiếm khuôn mặt | kNN với index HNSW; embedding nằm cùng transaction với dữ liệu cư dân | Vector 512 chiều của khuôn mặt |
| **MongoDB** | **Nhật ký và sự kiện AI**<br>*(mô tả đề tài chỉ đích danh)* | Schema linh hoạt theo từng model, ghi nhiều, chỉ append, TTL index | Log inference, hội thoại AI Agent, audit log |
| **Redis** | **Dữ liệu truy cập thường xuyên**<br>*(mô tả đề tài chỉ đích danh)* | Độ trễ dưới mili-giây | Whitelist biển số, bộ đếm người/xe đang có mặt, jti blacklist, rate-limit, pub/sub WebSocket |
| **AWS S3** | Kho đối tượng<br>*(bổ sung ngoài mô tả)* | Ảnh nhị phân không nên nằm trong database; lifecycle policy và presigned URL có sẵn | Ảnh khuôn mặt, snapshot tại cổng, ảnh biển số, ảnh CCCD |

> **Ranh giới tuyệt đối:** PostgreSQL là nguồn chân lý. MongoDB chỉ ghi nhật ký, **không bao giờ** là nguồn chân lý cho dữ liệu nghiệp vụ.
>
> Trả lời câu hỏi *"sao không lưu hết vào MongoDB?"*: hóa đơn và thanh toán cần ACID cùng ràng buộc toàn vẹn; log inference thì không, và schema của nó thay đổi theo từng model.

### 6.2. Phân chia schema PostgreSQL

Mỗi dịch vụ sở hữu một schema riêng trên cùng một instance PostgreSQL (tiết kiệm tài nguyên nhưng vẫn giữ ranh giới dữ liệu):

```sql
CREATE SCHEMA identity;    -- users, roles, permissions, refresh_tokens
CREATE SCHEMA residence;   -- residents, apartments, vehicles, visitors
CREATE SCHEMA access;      -- access_events, gates, alerts, + bảng read model
CREATE SCHEMA billing;     -- invoices, invoice_items, payments, fee_schedules
CREATE SCHEMA ai;          -- face_embeddings (pgvector)
```

Mỗi dịch vụ dùng **user PostgreSQL riêng, chỉ có quyền trên schema của mình**. Ràng buộc này khiến việc vi phạm ranh giới dữ liệu thất bại ngay ở tầng database thay vì lọt qua code review.

### 6.3. Tìm kiếm khuôn mặt với pgvector

Nhận diện khuôn mặt về bản chất là tìm láng giềng gần nhất trong không gian embedding. Cách làm phổ biến (nạp toàn bộ embedding lên RAM rồi quét tuyến tính) có độ phức tạp O(n) và không mở rộng được.

```sql
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE ai.face_embedding (
    id           UUID PRIMARY KEY,
    resident_id  UUID NOT NULL,
    embedding    vector(512) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX ON ai.face_embedding
  USING hnsw (embedding vector_cosine_ops);

-- Truy vấn nhận diện
SELECT resident_id, 1 - (embedding <=> :query) AS similarity
FROM   ai.face_embedding
ORDER  BY embedding <=> :query
LIMIT  1;
```

**Lợi ích:**

- Embedding nằm cùng transaction với dữ liệu cư dân → không lệch dữ liệu khi xóa cư dân
- Cùng cơ chế phục vụ RAG cho AI Agent (tra cứu nội quy tòa nhà)
- Cho số liệu thực nghiệm đưa vào báo cáo:

| Số lượng embedding | Quét tuyến tính | HNSW index |
|---|---|---|
| 1.000 | ~35ms | ~5ms |
| 5.000 | ~180ms | ~8ms |
| 20.000 | ~720ms | ~12ms |

> *Bảng trên là ước lượng minh họa — nhóm phải tự benchmark trên máy thật và thay bằng số đo thực tế.*

### 6.4. Cấu trúc collection MongoDB

```javascript
// ai_inference_log — ghi mỗi lần nhận diện
{
  _id, timestamp, camera_id, gate_id,
  type: "face" | "plate",
  model: { name: "buffalo_l", version: "1.0" },
  detections: [ { bbox: [...], confidence: 0.94 } ],
  match: { resident_id, similarity: 0.87, threshold: 0.75 },
  decision: "ALLOW" | "DENY" | "UNKNOWN",
  latency_ms: { detect: 42, embed: 68, search: 9, total: 119 }   // ★ dữ liệu cho báo cáo
}

// agent_conversation — hội thoại AI Agent
{ _id, user_id, messages: [...], tool_calls: [...], created_at }

// audit_log — nhật ký thao tác người dùng
{ _id, actor_id, action, resource, before, after, ip, timestamp }
```

**Cách ghi — mỗi dịch vụ ghi thẳng, không qua Kafka:**

```
ai-service      ──► MongoDB   ai_inference_log · agent_conversation
access-service  ──► MongoDB   audit_log
billing-service ──► MongoDB   audit_log
```

Nhật ký là mối quan tâm cục bộ của từng dịch vụ: không dịch vụ nào khác cần tiêu thụ nó, nên đưa qua broker chỉ thêm độ trễ và một điểm lỗi. Hệ thống **không có `mongo-sink`** và **không có topic `ai.inference.log`**.

> **Đánh đổi đã chấp nhận:** ba dịch vụ cùng phụ thuộc MongoDB driver. Chấp nhận được vì đây là phụ thuộc một chiều, chỉ ghi, và không nằm trên đường đi của cổng. Nếu sau này cần tách, thay bằng một `log-sink-service` tiêu thụ Kafka mà không phải sửa nghiệp vụ. *(ADR-0011)*

**Hai điểm cần làm:**

1. **TTL index** cho `ai_inference_log` (giữ 90 ngày) để dữ liệu không phình vô hạn
2. Trường `latency_ms` là nguồn dữ liệu vẽ biểu đồ độ trễ trong chương kết quả — **đây là phần thực nghiệm mà nhiều khóa luận thiếu**

### 6.5. Redis — cấu trúc khóa

| Khóa | Kiểu | TTL | Mục đích |
|---|---|---|---|
| `plate:whitelist` | Set | — | Biển số đang hiệu lực (hot path tại cổng) |
| `occupancy:resident` | String (counter) | — | Số cư dân đang có mặt |
| `occupancy:vehicle` | String (counter) | — | Số xe trong bãi → tỷ lệ sử dụng bãi xe |
| `occupancy:visitor` | String (counter) | — | Số khách đang có mặt |
| `jwt:blacklist:{jti}` | String | = hạn token | Thu hồi token khi đăng xuất |
| `request_rate_limiter.{route.user:id}` · `{route.ip:addr}` | String | ngắn | Giới hạn tần suất tại gateway |
| `ws:broadcast` | Pub/Sub | — | Phát tán tới các instance WebSocket |

> Khóa rate-limit do `RedisRateLimiter` của Spring Cloud Gateway tự quản (thuật toán token bucket chạy bằng script Lua), nên tên khóa theo quy ước của thư viện chứ không phải do nhóm đặt. Khóa gồm **id định tuyến + chủ thể**: đã đăng nhập thì chủ thể là `user:{userId}`, chưa đăng nhập thì là `ip:{địa chỉ}`. Với `/auth/login`, giới hạn này trả `429` tạm thời khi request quá dồn; sai mật khẩu trả `401` và không khóa riêng tài khoản.

Ba khóa `occupancy:*` phục vụ đồng thời **AI Agent** (câu hỏi "đang có mặt bao nhiêu") và **Dashboard** (tỷ lệ sử dụng bãi xe) — một cơ chế, hai yêu cầu của mô tả đề tài.

### 6.6. Lưu trữ đối tượng — AWS S3

Ảnh khuôn mặt, ảnh chụp tại cổng và ảnh giấy tờ **không lưu trong PostgreSQL hay MongoDB** (BLOB làm phình database và chậm backup). Hệ thống dùng **AWS S3** làm kho đối tượng.

#### 6.6.1. Lý do chọn S3

| Lợi ích | Chi tiết |
|---|---|
| **Không tốn container** | Là dịch vụ ngoài → tổng container giữ nguyên 11, không tăng RAM máy dev |
| **Lifecycle policy sẵn có** | Tự động chuyển tầng lưu trữ và xóa ảnh hết hạn — thay cho cron job tự viết |
| **Presigned URL** | Browser upload/download **trực tiếp với S3**, không đi qua backend → giảm tải và băng thông dịch vụ |
| **Mã hóa mặc định** | SSE-S3 (AES-256) bật sẵn cho object mới |
| **Nhất quán với kế hoạch triển khai** | Hệ thống đã dự kiến chạy trên AWS |

> **MinIO đã được cân nhắc.** MinIO tương thích S3 API, nên `MediaStorage` ở [6.6.5](#665-trừu-tượng-hóa-và-môi-trường-phát-triển) chỉ cần đổi endpoint là chuyển được. Nhóm chọn S3 vì bớt một container phải vận hành và có sẵn lifecycle policy — hai thứ đáng giá với nhóm 2 người. Đây là nội dung của ADR-0009.

#### 6.6.2. Cấu trúc bucket

```
s3://srp-{env}-media/
├── faces/{resident_id}/{uuid}.jpg                    # ảnh đăng ký khuôn mặt
├── snapshots/{gate_id}/{yyyy}/{mm}/{dd}/{uuid}.jpg   # ảnh chụp tại cổng
├── plates/{gate_id}/{yyyy}/{mm}/{dd}/{uuid}.jpg      # ảnh biển số
└── documents/{resident_id}/{uuid}.jpg                # ảnh CCCD phục vụ OCR
```

`{env}` ∈ `dev` | `prod` — mỗi môi trường một bucket riêng, tránh dữ liệu thử nghiệm lẫn vào demo.

Prefix theo ngày (`{yyyy}/{mm}/{dd}`) cho phép áp lifecycle rule chính xác và liệt kê nhanh theo khoảng thời gian.

#### 6.6.3. Lifecycle policy

| Prefix | Chính sách | Lý do |
|---|---|---|
| `faces/` | Giữ đến khi cư dân bị xóa | Cần ảnh gốc để tái tạo embedding khi nâng cấp model |
| `snapshots/` | Chuyển Standard-IA sau 30 ngày, xóa sau 90 ngày | Khớp với TTL 90 ngày của `ai_inference_log` trong MongoDB |
| `plates/` | Xóa sau 90 ngày | Như trên |
| `documents/` | **Xóa sau 7 ngày** | Ảnh CCCD chỉ dùng để OCR; giảm thiểu lưu trữ dữ liệu định danh |

Dòng cuối là quyết định về quyền riêng tư, nên nêu rõ trong báo cáo: hệ thống **không lưu ảnh giấy tờ tùy thân lâu dài**, chỉ giữ dữ liệu đã trích xuất.

#### 6.6.4. Quy tắc chụp snapshot — giảm dung lượng và tôn trọng riêng tư

Hệ thống **không lưu ảnh cho mọi lượt ra vào**:

| Tình huống | Xử lý ảnh |
|---|---|
| ✅ Hợp lệ (nhận diện đúng, đủ quyền) | **Không lưu ảnh nào** |
| ⚠️ Người lạ (similarity < ngưỡng) | Upload snapshot mới lên `snapshots/` — cần cho điều tra an ninh |
| ⚠️ Người quen nhưng không đủ quyền | **Không upload** — tham chiếu ảnh đã có trong `faces/` |
| 🚗 Biển số không khớp | Upload ảnh biển số lên `plates/` |

Quy tắc này giảm khoảng **90% số lần ghi lên S3** so với việc lưu mọi frame, đồng thời tránh thu thập hình ảnh cư dân một cách không cần thiết.

#### 6.6.5. Trừu tượng hóa và môi trường phát triển

```java
public interface MediaStorage {
    PresignedUpload presignUpload(String key, Duration ttl);
    URI             presignDownload(String key, Duration ttl);
    byte[]          get(String key);
    void            delete(String key);
}
```

| Hiện thực | Dùng khi |
|---|---|
| `S3MediaStorage` | Mặc định — AWS SDK for Java v2 (`software.amazon.awssdk:s3`, lớp `S3Presigner`) |
| `InMemoryMediaStorage` | Unit test — không chạm mạng |

**Chiến lược cho môi trường phát triển:**

| Phương án | Ưu | Nhược | Khuyến nghị |
|---|---|---|---|
| **Bucket `srp-dev-media` trên S3 thật** | Giống production, không thêm container | Cần internet + credential | ✅ **Chọn** |
| LocalStack | Chạy offline hoàn toàn | +1 container ~500MB, còn sai khác nhỏ với S3 thật | Chỉ khi cần làm việc offline |
| Filesystem | Nhẹ nhất | Không kiểm chứng được luồng presigned URL | Chỉ cho unit test |

#### 6.6.6. Luồng truy cập bằng presigned URL

```
── Đăng ký khuôn mặt ────────────────────────────────────────────
Browser ──► residence-service : xin presigned PUT URL
        ◄── URL hiệu lực 5 phút
Browser ──────────────────────► S3   (upload trực tiếp, KHÔNG qua backend)
        ──► residence-service : xác nhận s3Key
                    │
                    └──► Kafka: resident.face.enrolled { s3Key }
                                        │
                                  ai-service tải ảnh → embedding → pgvector

── Xem ảnh trên dashboard ───────────────────────────────────────
Browser ──► access-service : xin presigned GET URL
                    │  (kiểm tra RBAC TRƯỚC khi cấp URL)
        ◄── URL hiệu lực 60 giây
Browser ──────────────────────► S3
```

**Nguyên tắc bắt buộc:** bucket ở chế độ **private tuyệt đối** (bật Block Public Access). Không object nào truy cập được nếu không có presigned URL, và backend luôn kiểm tra RBAC trước khi cấp URL.

#### 6.6.7. Quản lý credential

| Môi trường | Cách xác thực |
|---|---|
| Máy dev | AWS CLI profile hoặc biến môi trường nạp từ `.env` (**bắt buộc có trong `.gitignore`**) |
| EC2 (demo/prod) | **IAM Role gắn vào instance** — không có access key nào nằm trong mã nguồn hay file cấu hình |
| GitHub Actions | OIDC federation hoặc repository secret |

IAM policy giới hạn đúng ba quyền `s3:GetObject`, `s3:PutObject`, `s3:DeleteObject` trên đúng bucket của môi trường tương ứng — không dùng `s3:*`.

#### 6.6.8. Chi phí

| Hạng mục | Free tier (12 tháng đầu) | Ước tính cho khóa luận |
|---|---|---|
| Dung lượng lưu trữ | 5 GB | ~1–2 GB |
| Request PUT/POST | 2.000 / tháng | ~1.500 / tháng nhờ quy tắc ở [6.6.4](#664-quy-tắc-chụp-snapshot--giảm-dung-lượng-và-tôn-trọng-riêng-tư) |
| Request GET | 20.000 / tháng | Thấp |

> ⚠️ **Hai việc phải làm ngay khi tạo tài khoản:**
> 1. Kiểm tra lại hạn mức free tier hiện hành trên trang AWS — chính sách có thể thay đổi so với số liệu trên
> 2. **Đặt AWS Budget alert ở mức 1 USD.** Hạn mức 2.000 PUT/tháng khá chật nếu chạy demo liên tục; cảnh báo ngân sách giúp tránh hóa đơn bất ngờ

---

## 7. Luồng nghiệp vụ trọng tâm: Kiểm soát ra vào

### 7.1. Sơ đồ tuần tự

```mermaid
sequenceDiagram
    participant CAM as Camera (RTSP)
    participant AI as ai-service
    participant PG as pgvector
    participant S3 as AWS S3
    participant K as Kafka
    participant AC as access-service
    participant GATE as GateController
    participant WS as WebSocket
    participant MG as MongoDB

    CAM->>AI: Frame (1-2 fps)
    AI->>AI: Motion / face detection
    Note over AI: Không có đối tượng → bỏ frame

    AI->>AI: Trích xuất embedding (ONNX)
    AI->>PG: kNN search (HNSW)
    PG-->>AI: resident_id + similarity

    alt similarity < ngưỡng (người lạ)
        AI->>S3: Upload snapshot
        Note over AI,S3: Hợp lệ → KHÔNG upload ảnh
    end

    AI->>MG: Ghi ai_inference_log

    AI->>K: publish ai.recognition
    K->>AC: consume

    AC->>AC: Đối chiếu read model cục bộ (~1ms)
    Note over AC: Không gọi mạng sang dịch vụ khác

    alt Được phép
        AC->>GATE: open()
        AC->>AC: Ghi access_event (PostgreSQL)
        AC->>K: publish access.events
    else Từ chối / Người lạ
        AC->>K: publish security.alerts
    end

    AC->>WS: Đẩy realtime
    WS-->>AC: Dashboard cập nhật
```

### 7.2. Ngân sách độ trễ

Mục tiêu **end-to-end < 1000ms** từ lúc bắt frame đến khi dashboard cập nhật.

| Bước | Ngân sách | Ghi chú |
|---|---|---|
| Bắt frame + phát hiện đối tượng | ~50ms | Bộ lọc rẻ, loại sớm frame trống |
| Trích xuất embedding (ONNX, CPU) | ~30–80ms | Phụ thuộc model |
| kNN trên pgvector | ~10ms | Nhờ index HNSW |
| Kafka publish + consume | ~10–30ms | Single broker, cùng máy |
| Đối chiếu quyền (read model) | **~1ms** | ✅ Nhờ quyết định ở [5.2](#52-mẫu-local-read-model-cqrs-lite) |
| Ghi DB + mở cổng | ~20ms | |
| WebSocket đẩy về client | ~10ms | |
| **Tổng** | **~130–200ms** | Dư địa lớn so với mục tiêu 1s |

### 7.3. Hai điểm kỹ thuật quyết định thành bại

#### (a) Không decode RTSP liên tục cho mọi camera

**`ai-service` tự đọc RTSP**, không tách tiến trình thu hình riêng — ở quy mô vài camera, một worker riêng chỉ thêm một tiến trình phải vận hành mà không giải quyết được nút cổ chai (vốn nằm ở inference, không ở decode).

Đây là nguyên nhân thất bại phổ biến nhất của các đề tài dạng này. Decode liên tục N camera ở full framerate sẽ chiếm hết CPU và làm cả hệ thống giật.

**Chiến lược lọc theo tầng:**

```
Frame ở 1–2 fps  →  Motion detection (rẻ)  →  Không chuyển động? Dừng
                 →  Face/plate detector    →  Không có đối tượng? Dừng
                 →  Embedding + kNN        →  Chỉ chạy trên frame thực sự có đối tượng
```

#### (b) Chọn model phù hợp với CPU

Thư viện `face_recognition` (nền dlib) rất phổ biến trong đồ án nhưng **chậm trên CPU**. Nhóm nên đánh giá **InsightFace** với model ONNX (buffalo_l / MobileFaceNet) chạy qua `onnxruntime`, thường nhanh hơn đáng kể trên CPU — yếu tố quan trọng nếu triển khai trên EC2 không GPU.

> **Việc cần làm:** benchmark cả hai phương án trên máy thật và đưa bảng so sánh vào báo cáo. Đây là nội dung thực nghiệm có giá trị, không phải chỉ trích dẫn lại tài liệu.

### 7.4. Trừu tượng hóa điều khiển cổng

```java
public interface GateController {
    void open(String gateId, Duration holdTime);
    GateStatus status(String gateId);
}
```

| Hiện thực | Dùng khi |
|---|---|
| `SimulatedGateController` | Demo khóa luận — ghi log + phát WebSocket để UI hiển thị |
| `HttpRelayGateController` | Khi có phần cứng thật — gọi relay qua HTTP/MQTT |

Cách diễn đạt trong báo cáo: *"Hệ thống trừu tượng hóa bộ điều khiển cổng qua interface `GateController`; bản demo sử dụng hiện thực mô phỏng. Việc thay thế bằng driver điều khiển relay thật không đòi hỏi sửa đổi tầng nghiệp vụ."*

---

## 8. Thiết kế AI Agent

> Thiết kế chi tiết (quyết định đã chốt, bộ tool, luồng chat, RAG, lưu trữ, API, rủi ro): [`docs/superpowers/specs/2026-10-26-ai-agent-design.md`](superpowers/specs/2026-10-26-ai-agent-design.md). Mục này tóm tắt phần kiến trúc.

### 8.1. Dịch vụ và công nghệ

Trợ lý AI ("trợ lý SmartRes") là **`agent-service`**, một dịch vụ Spring Boot + Spring AI chạy cổng **8085**, nằm sau Gateway tại `/api/v1/agent/**`. Dịch vụ này thay cho `ai-service` Python trong bản thiết kế đầu; phần Computer Vision vẫn là một thành phần riêng.

| Thành phần | Vai trò |
|---|---|
| LLM (Gemini hoặc Grok) | Chọn tool, tham số và tổng hợp câu trả lời; đổi nhà cung cấp bằng biến môi trường `AGENT_LLM_*` |
| Mô hình phân loại nhỏ (`AGENT_CLASSIFIER_MODEL`) | Phân loại chủ đề để chặn câu hỏi ngoài lề với chi phí thấp |
| Embedding (Gemini) | Vector hóa nội quy cho RAG, luôn dùng Gemini |
| PostgreSQL schema `agent` + pgvector | Kho tri thức RAG (nội quy cắt theo tiêu đề `.md`) |
| MongoDB `agent_conversation`, `agent_message` | Lịch sử hội thoại, TTL 180 ngày |
| Redis | Đếm lượt chống lạm dụng (5 phút / ngày), khóa AI |

### 8.2. Nguyên tắc thiết kế

| Nguyên tắc | Chi tiết |
|---|---|
| **Không phải chatbot đa năng** | Câu hỏi ngoài lề bị phân loại và từ chối (`refused = true`), không gọi LLM chính |
| **Kế thừa quyền của người dùng** | Tool gọi API **qua Gateway bằng token của người đang đăng nhập**, không dùng service account |
| **Tool theo vai trò** | Mỗi vai trò chỉ được nạp bộ tool của mình; ADMIN có thêm toàn bộ tool của MANAGER và SECURITY |
| **Thao tác ghi cần xác nhận** | Các tool `soan_*` chỉ soạn nháp và trả thẻ xác nhận (`cards`); tên tiện ích, nhân viên, yêu cầu lấy từ hệ thống, không lấy từ LLM |
| **Chống lạm dụng và timeout** | Giới hạn độ dài, đếm lượt, timeout 30 giây mỗi lượt chat |
| **Ghi vết đầy đủ** | Mọi hội thoại, tool đã gọi (`toolsUsed`) và trích dẫn (`citations`) được lưu |

Bộ tool theo vai trò:

| Vai trò | Tool |
|---|---|
| RESIDENT | `hoa_don_cua_toi`, `can_ho_cua_toi`, `khach_cua_toi`, `don_hang_cua_toi`, `yeu_cau_cua_toi`, `thong_bao_cua_toi`, `lich_bao_tri`, `tien_ich`, `soan_dang_ky_khach`, `soan_yeu_cau_sua_chua`, `soan_dat_tien_ich` |
| SECURITY | `dang_co_mat`, `lich_su_ra_vao`, `su_kien_an_ninh`, `khach_theo_can`, `don_hang_cho_giao`, `tra_cuu_cu_dan`, `soan_su_co` |
| MANAGER | `dang_co_mat`, `lich_su_ra_vao`, `su_kien_an_ninh`, `khach_theo_can`, `don_hang_cho_giao`, `can_ho_chua_thanh_toan`, `doanh_thu`, `yeu_cau_dang_mo`, `danh_sach_nhan_vien`, `soan_phan_cong`, `viec_cho_duyet`, `hop_dong_sap_het_han`, `soan_thong_bao` |
| ADMIN | Toàn bộ tool của MANAGER và SECURITY, cộng `thong_ke_tai_khoan`, `tra_nhat_ky` |
| Mọi vai trò | `tra_noi_quy` (RAG trên nội quy) |

> **Điểm bảo mật đáng nhấn mạnh khi bảo vệ:** vì tool dùng chính token của người dùng và bộ tool được cắt theo vai trò, nhân viên bảo vệ hỏi về doanh thu sẽ **không** nhận được câu trả lời — tool không được nạp và Gateway vẫn chặn ở tầng RBAC. Phân quyền không bị AI Agent vượt mặt.

### 8.3. Luồng xử lý

```
Người dùng ──► Gateway (xác thực JWT) ──► agent-service POST /api/v1/agent/chat
                                              │
                          kiểm khóa AI, giới hạn lượt, phân loại chủ đề
                          (ngoài lề ──► từ chối, refused = true)
                                              │
                          LLM + bộ tool theo vai trò chọn tool và tham số
                                              │
                          gọi lại Gateway kèm token của người dùng
                                              │
                      ┌───────────────────────┼───────────────────────┐
                      ▼                       ▼                       ▼
              access / billing /      tra_noi_quy: tìm           soan_*: soạn nháp,
              residence / identity    pgvector (RAG)             trả thẻ xác nhận
                      └───────────────────────┼───────────────────────┘
                                              ▼
                                LLM tổng hợp câu trả lời (timeout 30s)
                                              │
                          Ghi MongoDB + trả {reply, cards, citations, toolsUsed, refused}
```

### 8.4. Đánh giá chất lượng

Bộ 40 câu hỏi mẫu nằm ở `tools/agent-eval/cau-hoi.json`; script `tools/agent-eval/chay-danh-gia.sh [provider]` đăng nhập 4 tài khoản thử, gọi `POST /api/v1/agent/chat` cho từng câu và ghi `ket-qua-<provider>-<ngày>.md` với tỷ lệ chọn đúng tool, tỷ lệ chặn đúng câu ngoài lề và thời gian trung bình. Nội quy mẫu để nạp vào RAG: [`docs/noi-quy-mau.md`](noi-quy-mau.md).

---

### 8.5. Ánh xạ trực tiếp từ mô tả đề tài

Mô tả đề tài liệt kê sẵn 5 nhóm truy vấn. Mỗi nhóm có đúng một tool tương ứng (đánh dấu ★ trong danh mục tool), các tool còn lại là phần mở rộng theo vai trò.

| Yêu cầu trong mô tả | Tool | Dịch vụ được gọi |
|---|---|---|
| "cư dân, phương tiện, khách **đang có mặt**" | `dang_co_mat` | access |
| "căn hộ **chưa thanh toán phí**" | `can_ho_chua_thanh_toan` | billing |
| "**tổng hợp doanh thu** dịch vụ" | `doanh_thu` | billing |
| "kiểm tra **lịch sử ra vào**" | `lich_su_ra_vao` | access |
| "**phân tích sự kiện an ninh** trong khoảng thời gian" | `su_kien_an_ninh` | access |

## 9. Bảo mật

### 9.1. Xác thực và phân quyền

| Cơ chế | Chi tiết |
|---|---|
| **Access token** | JWT ký RS256, hiệu lực 15 phút |
| **Refresh token** | Lưu Redis, có xoay vòng (rotation), hiệu lực 7 ngày |
| **Thu hồi token** | Blacklist `jti` trong Redis khi đăng xuất — xử lý điểm yếu cố hữu của JWT |
| **Xác thực tại biên** | Gateway verify JWT một lần, chuyển claims xuống qua header `X-User-Id`, `X-Roles` |
| **Dịch vụ nội bộ** | Không expose port ra ngoài; chỉ Gateway nằm trên mạng public của Docker |

### 9.2. Phân quyền theo vai trò

| Vai trò | Quyền |
|---|---|
| `ADMIN` | Toàn quyền |
| `MANAGER` | Cư dân, căn hộ, hóa đơn, doanh thu, cảnh báo, dashboard |
| `SECURITY` | Kiểm soát ra vào, cảnh báo, lịch sử — **không** xem dữ liệu tài chính |
| `RESIDENT` | Chỉ dữ liệu của chính mình |

**Nơi thực thi.** Phân quyền được chặn ở hai tầng, không phải một:

| Tầng | Chặn theo | Ví dụ |
|---|---|---|
| **Gateway** | Đường dẫn | `SECURITY` gọi `/api/v1/billing/**` → `403` trước khi request rời gateway |
| **Dịch vụ** | Bản ghi | `RESIDENT` chỉ đọc được hóa đơn của căn hộ mình — gateway không biết bản ghi thuộc về ai nên không chặn được |

Token mang claim `roles`; gateway cấu hình `JwtGrantedAuthoritiesConverter` đọc claim này với tiền tố `ROLE_` để `hasRole()` hoạt động. Tầng thứ hai làm cùng lúc với từng endpoint nghiệp vụ, không làm trước.

### 9.3. Bảo vệ dữ liệu sinh trắc học

| Biện pháp | Chi tiết |
|---|---|
| Embedding không thể đảo ngược | Vector 512 chiều, không khôi phục được ảnh gốc |
| **Bucket S3 private tuyệt đối** | Bật Block Public Access; truy cập chỉ qua presigned URL hiệu lực ≤ 60 giây, cấp sau khi kiểm tra RBAC |
| **Mã hóa khi lưu trữ** | SSE-S3 (AES-256) bật mặc định cho toàn bộ object |
| **Không lưu ảnh lượt ra vào hợp lệ** | Chỉ chụp snapshot khi phát hiện người lạ ([6.6.4](#664-quy-tắc-chụp-snapshot--giảm-dung-lượng-và-tôn-trọng-riêng-tư)) |
| **Ảnh CCCD xóa sau 7 ngày** | S3 lifecycle rule trên prefix `documents/`; chỉ giữ dữ liệu đã trích xuất |
| Snapshot tự hết hạn | Lifecycle xóa sau 90 ngày, khớp TTL của `ai_inference_log` |
| Ghi vết truy cập | Mọi thao tác đọc dữ liệu sinh trắc đều vào `audit_log` |
| Đồng ý của cư dân | Có bước xác nhận khi đăng ký khuôn mặt |
| Quyền tối thiểu | IAM policy chỉ cho `GetObject`/`PutObject`/`DeleteObject` trên đúng bucket |

> Đây là nội dung nên có một mục riêng trong báo cáo. Dữ liệu sinh trắc học thuộc nhóm dữ liệu cá nhân nhạy cảm, và hội đồng thường đánh giá cao khi nhóm chủ động đề cập.

---

## 10. Hạ tầng và triển khai

### 10.1. Danh sách container

| # | Container | RAM ước tính |
|---|---|---|
| 1 | nginx | ~10 MB |
| 2 | api-gateway | ~400 MB |
| 3 | identity-service | ~350 MB |
| 4 | residence-service | ~400 MB |
| 5 | access-service | ~400 MB |
| 6 | billing-service | ~350 MB |
| 7 | ai-service (đã nạp model) | ~1.5–2.0 GB |
| 8 | postgres | ~250 MB |
| 9 | mongodb | ~300 MB |
| 10 | redis | ~50 MB |
| 11 | kafka (KRaft) | ~1.0 GB |
| | **Tổng** | **~5.5–6.5 GB** |

**Phụ thuộc ngoài (không phải container):**

| Dịch vụ | Vai trò | Ghi chú |
|---|---|---|
| **AWS S3** | Lưu ảnh khuôn mặt, snapshot, biển số, CCCD | Không chiếm RAM máy dev. Cần tài khoản AWS + kết nối internet khi phát triển ([6.6.5](#665-trừu-tượng-hóa-và-môi-trường-phát-triển)) |

### 10.2. ⚠️ Yêu cầu máy phát triển

Cộng thêm hệ điều hành, IDE và trình duyệt → **cần máy tối thiểu 16GB RAM**.

Nếu thành viên nào dùng máy 8GB, bắt buộc áp dụng từ tuần 1:

| Biện pháp | Chi tiết |
|---|---|
| Tách compose file | `docker-compose.infra.yml` chỉ chạy Postgres/Mongo/Redis/Kafka; service Java chạy từ IDE |
| Giới hạn heap | `-Xmx256m -XX:+UseSerialGC` cho mọi service Java |
| Chạy chọn lọc | Chỉ khởi động dịch vụ đang phát triển, không chạy cả 5 |

### 10.3. Cấu hình môi trường

| Môi trường | Cấu hình | Bucket S3 | Xác thực AWS |
|---|---|---|---|
| **Local dev** | `docker-compose.infra.yml` + chạy service từ IDE; React trên Vite dev server | `srp-dev-media` | AWS CLI profile / `.env` |
| **Local full** | `docker-compose.yml` — toàn bộ 11 container | `srp-dev-media` | Biến môi trường |
| **Demo / AWS** | 1 EC2 `t3.large` (2 vCPU / 8GB) chạy docker compose + RDS free tier tùy chọn | `srp-prod-media` | **IAM Role gắn vào instance** |

> Lưu ý: inference chạy CPU trên instance nhỏ sẽ chậm — đây chính là lý do phải chọn model ONNX nhẹ ở [Mục 7.3](#73-hai-điểm-kỹ-thuật-quyết-định-thành-bại).

### 10.4. CI/CD

GitHub Actions với **path filter** — chỉ build lại dịch vụ có thay đổi:

```yaml
on: [push, pull_request]
jobs:
  changes:
    runs-on: ubuntu-latest
    outputs:
      identity:  ${{ steps.filter.outputs.identity }}
      residence: ${{ steps.filter.outputs.residence }}
      access:    ${{ steps.filter.outputs.access }}
      billing:   ${{ steps.filter.outputs.billing }}
      ai:        ${{ steps.filter.outputs.ai }}
    steps:
      - uses: actions/checkout@v4
      - uses: dorny/paths-filter@v3
        id: filter
        with:
          filters: |
            identity:  ['backend/identity-service/**']
            residence: ['backend/residence-service/**']
            access:    ['backend/access-service/**']
            billing:   ['backend/billing-service/**']
            ai:        ['ai-service/**']
```

---

## 11. Lộ trình thực hiện

### 11.1. Kế hoạch 16 tuần

| Tuần | Mục tiêu | Chốt chặn |
|---|---|---|
| **1–2** | Nền móng: 5 service skeleton + gateway + Kafka + đủ 4 DB chạy `docker compose up`. CI xanh. Identity + JWT hoàn chỉnh | Hết tuần 2 phải gọi được xuyên gateway tới cả 5 dịch vụ |
| **3–5** | `residence-service` đầy đủ (cư dân, căn hộ, phương tiện, khách) + publish Kafka. `access-service` consume và dựng read model | Hết tuần 5: đăng ký cư dân ở `residence` → dữ liệu xuất hiện ở `access` |
| **6–9** | ⭐ **Trọng tâm**: pipeline CV end-to-end. Nhận diện khuôn mặt + biển số → quyết định → mở cổng → sự kiện → WebSocket → dashboard. Cảnh báo người lạ | 🚨 **Hết tuần 9 chưa chạy end-to-end → cắt Digital Twin ngay** |
| **10–11** | `billing-service`: hóa đơn, thanh toán, công nợ, doanh thu. Dashboard thu phí + tỷ lệ bãi xe | Trễ → gộp billing vào residence ([4.3](#43-van-xả-tiến-độ)) |
| **12–13** | AI Agent 5 tool. Hoàn thiện dashboard. MongoDB logging + biểu đồ độ trễ | |
| **14–16** | Triển khai, kiểm thử, **viết báo cáo**, dựng kịch bản demo | Tuần 16 dự phòng và tập bảo vệ |

> **Digital Twin không nằm trong kế hoạch.** Chỉ thực hiện nếu tuần 13 hoàn thành sớm. Tính năng này không có trong mô tả đề tài.

### 11.2. Phân công đề xuất

| Thành viên | Mảng chính |
|---|---|
| **A** | Backend Java: gateway, identity, residence, billing + Kafka + PostgreSQL |
| **B** | AI service (Python), pipeline CV, AI Agent + Frontend React |
| **Chung** | `access-service` (giao điểm hai mảng), dashboard, docker-compose, CI, báo cáo |

`access-service` là nơi hai mảng gặp nhau — nên làm chung ở tuần 6–9 để tránh hiểu sai hợp đồng dữ liệu.

---

## 12. Quản lý rủi ro và giới hạn phạm vi

### 12.1. Rủi ro chính

| Rủi ro | Mức độ | Giảm thiểu |
|---|---|---|
| **Phạm vi quá lớn so với 2 người/4 tháng** | 🔴 Cao | Chốt chặn tuần 9; danh sách cắt đã chuẩn bị sẵn ([12.2](#122-quyết-định-cắt-giảm-chốt-từ-đầu)) |
| Pipeline CV không đạt độ trễ mục tiêu | 🟡 Trung bình | Lọc theo tầng; model ONNX; giảm fps |
| Máy dev không đủ RAM cho 11 container | 🟡 Trung bình | Tách compose file; giới hạn heap ([10.2](#102--yêu-cầu-máy-phát-triển)) |
| Độ chính xác nhận diện thấp trong điều kiện thực | 🟡 Trung bình | Ngưỡng similarity có thể cấu hình; cơ chế xác nhận thủ công dự phòng |
| Kafka/read model gây lệch dữ liệu khó debug | 🟢 Thấp | Transactional outbox; log đầy đủ; endpoint kiểm tra độ lệch |
| Viết báo cáo bị dồn vào cuối | 🔴 Cao | Viết song song từ tuần 1: ADR + tài liệu này chính là chương kiến trúc |

### 12.2. Quyết định cắt giảm — chốt từ đầu

| Hạng mục | Quyết định | Diễn đạt trong báo cáo |
|---|---|---|
| Mở cổng vật lý | **Mô phỏng** qua interface + đèn báo trên UI | "Trừu tượng hóa qua `GateController`, hiện thực mô phỏng; thay bằng driver relay thật không cần sửa nghiệp vụ" |
| Cổng thanh toán trực tuyến | **Không tích hợp** — ghi nhận thanh toán thủ công | Mô tả đề tài chỉ yêu cầu *quản lý* hóa đơn, không yêu cầu *thu tiền trực tuyến* |
| Số camera | **Demo 2**, thiết kế cho N | Nêu rõ trong phần giới hạn |
| Model AI | **Pretrained**, không tự huấn luyện | Trọng tâm đề tài là tích hợp hệ thống |
| Digital Twin | **Bonus** — làm sau cùng | Không nhắc nếu không thực hiện |
| Multi-tenant | **Không làm** | Phạm vi 1 tòa nhà |

> **Điểm đáng lưu ý về cổng thanh toán:** đọc lại mô tả đề tài — *"quản lý ... hóa đơn dịch vụ"*, *"tra cứu các căn hộ chưa thanh toán phí"*, *"tổng hợp doanh thu dịch vụ"*. Không có yêu cầu nào về thanh toán trực tuyến. Đây là khoảng 1 tuần tiết kiệm được một cách hoàn toàn chính đáng.

---

## 13. Chuẩn bị bảo vệ

### 13.1. Câu hỏi dự kiến và hướng trả lời

| Câu hỏi | Hướng trả lời |
|---|---|
| **"Sao chỉ 5 dịch vụ mà gọi là Microservices?"** | Số lượng dịch vụ phải xuất phát từ bounded context, không phải từ một con số định trước. Mỗi ranh giới trong hệ thống đều có lý do: khác đặc tính tải, khác vòng đời, hoặc khác hệ sinh thái. Tách nhỏ hơn sẽ sinh join xuyên dịch vụ — đó mới là distributed monolith. |
| **"Sao dùng cả PostgreSQL lẫn MongoDB?"** | Polyglot persistence theo tính chất dữ liệu: hóa đơn và thanh toán cần ACID → PostgreSQL; log inference có schema thay đổi theo model, chỉ append, khối lượng lớn → MongoDB với TTL index. |
| **"Kafka để làm gì, REST không đủ sao?"** | Cổng có ngân sách độ trễ dưới 1 giây và phải hoạt động kể cả khi dịch vụ quản lý ngừng. Gọi đồng bộ vi phạm cả hai yêu cầu. Kafka nuôi local read model → tra cứu 1ms và cách ly lỗi. *(Trình bày bảng so sánh ở [5.2](#kết-quả-đưa-vào-chương-thực-nghiệm))* |
| **"Dữ liệu giữa các dịch vụ có bị lệch không?"** | Có — đây là eventual consistency. Nhóm chấp nhận vì độ trễ đồng bộ dưới 100ms và nghiệp vụ cổng cho phép. Dùng transactional outbox để không mất sự kiện. **Riêng dữ liệu tài chính luôn đọc trực tiếp từ billing-service, không dùng bản sao.** |
| **"Độ chính xác nhận diện bao nhiêu?"** | *(Điền số đo thực tế)* — kèm ma trận nhầm lẫn, ngưỡng similarity đã chọn và lý do. |
| **"Hệ thống chịu được bao nhiêu camera?"** | *(Điền số đo thực tế)* — kèm phân tích nút cổ chai và hướng mở rộng theo chiều ngang của ai-service. |

> Câu hỏi thứ tư đặc biệt quan trọng. **Chủ động nêu ra điểm yếu của chính kiến trúc mình** là dấu hiệu rõ nhất của người thật sự hiểu hệ thống đang xây dựng.

### 13.2. Kịch bản demo đề xuất (10–12 phút)

| # | Nội dung | Thời lượng |
|---|---|---|
| 1 | Đăng nhập, tổng quan dashboard | 1 phút |
| 2 | Đăng ký cư dân mới + đăng ký khuôn mặt + đăng ký phương tiện | 2 phút |
| 3 | ⭐ Cư dân đến cổng → nhận diện → mở cổng → dashboard cập nhật realtime | 2 phút |
| 4 | ⭐ Người lạ đến cổng → từ chối → cảnh báo hiện lên ngay | 2 phút |
| 5 | Nhận diện biển số xe → kiểm tra quyền gửi xe | 1 phút |
| 6 | AI Agent: "Hiện có bao nhiêu khách trong tòa nhà?" · "Căn hộ nào chưa đóng phí tháng này?" | 2 phút |
| 7 | Dashboard: tỷ lệ bãi xe, tình hình thu phí, biểu đồ độ trễ nhận diện | 1 phút |

Mục 3 và 4 là phần tạo ấn tượng mạnh nhất — nên chuẩn bị kỹ và tập nhiều lần.

---

## 14. Phụ lục

### 14.1. Cấu trúc repository (monorepo)

```
smart-residence-platform/
├── backend/                      # Maven multi-module (Java 21, Spring Boot 3.5.16)
│   ├── api-gateway/
│   ├── identity-service/
│   ├── residence-service/
│   ├── access-service/
│   ├── billing-service/          # mỗi dịch vụ có Dockerfile riêng, context build là backend/
│   ├── common-lib/               # DTO sự kiện, Transactional Outbox dùng chung
│   ├── pom.xml                   # POM cha: quản lý version + danh sách module
│   └── mvnw, mvnw.cmd            # Maven Wrapper (script-only, không kèm .jar)
│
├── ai-service/
│   ├── app/
│   │   ├── face/                 # detection + embedding + kNN
│   │   ├── ocr/                  # biển số + CCCD
│   │   ├── agent/                # LLM tool-calling
│   │   └── main.py
│   └── pyproject.toml
│
├── frontend/                     # React + TypeScript + Tailwind
│
├── infra/
│   ├── nginx/
│   ├── postgres/init.sql
│   ├── kafka/
│   └── aws/
│
├── docs/
│   ├── kien-truc-he-thong.md     # ← tài liệu này
│   ├── adr/                      # Architecture Decision Records
│   ├── diagrams/
│   └── thesis/
│
├── .github/workflows/ci.yml
├── docker-compose.yml
├── docker-compose.infra.yml
└── README.md
```

**Lý do chọn monorepo cho nhóm 2 người:**

| Tình huống | Monorepo | Đa repo |
|---|---|---|
| Đổi một field trong DTO sự kiện | 1 commit sửa cả publisher lẫn consumer | Nhiều PR, dễ lệch phiên bản |
| `common-lib` thay đổi | Maven module dependency trong cùng reactor, tức thì | Publish package → bump version → rebuild |
| Chạy toàn hệ thống | `docker compose up` từ thư mục gốc | Clone nhiều repo, tự ghép |
| Rollback về trạng thái chạy được | 1 commit hash | Đối chiếu nhiều lịch sử commit |

Điểm cuối cùng đặc biệt quan trọng trong giai đoạn gần ngày bảo vệ.

### 14.2. Danh sách ADR cần viết

Đặt tại `docs/adr/`. Mỗi ADR theo cấu trúc: **Bối cảnh → Các phương án đã cân nhắc → Quyết định → Hệ quả**.

| Mã | Tiêu đề |
|---|---|
| ADR-0001 | Kiến trúc Microservices — phân rã thành 5 dịch vụ |
| ADR-0002 | Tách ai-service bằng Python |
| ADR-0003 | Kafka và mẫu local read model cho đường đi của cổng |
| ADR-0004 | Phân vai bốn kho dữ liệu (PostgreSQL / MongoDB / Redis / pgvector) |
| ADR-0005 | Xác thực tập trung tại Gateway với JWT RS256 |
| ADR-0006 | Monorepo thay vì đa repository |
| ADR-0007 | Transactional Outbox đảm bảo không mất sự kiện |
| ADR-0008 | Trừu tượng hóa điều khiển cổng qua interface |
| ADR-0009 | AWS S3 cho lưu trữ đối tượng thay vì MinIO |
| ADR-0010 | Thông báo là module trong access-service, không tách dịch vụ |
| ADR-0011 | Ghi nhật ký MongoDB trực tiếp, không qua Kafka sink |

Toàn bộ bộ ADR này chính là **chương "Phân tích và Lựa chọn kiến trúc"** của báo cáo. Khi hội đồng hỏi *"sao em không dùng X?"*, mở đúng file tương ứng.

### 14.3. Ma trận đối chiếu mô tả đề tài ↔ thiết kế

Bảng này dùng để tự kiểm tra không bỏ sót cam kết nào trong mô tả.

| Yêu cầu trong mô tả | Thành phần đáp ứng | Mục |
|---|---|---|
| Quản lý cư dân, căn hộ, phương tiện, khách | `residence-service` | [4.1](#41-quyết-định-5-dịch-vụ--gateway) |
| Quản lý hóa đơn dịch vụ | `billing-service` | [4.1](#41-quyết-định-5-dịch-vụ--gateway) |
| Nhận diện khuôn mặt | `ai-service` + pgvector | [6.3](#63-tìm-kiếm-khuôn-mặt-với-pgvector) |
| Nhận diện biển số xe | `ai-service` (OCR) | [7.1](#71-sơ-đồ-tuần-tự) |
| Đối chiếu quyền truy cập | `access-service` + read model | [5.2](#52-mẫu-local-read-model-cqrs-lite) |
| Tự động mở cổng | `GateController` | [7.4](#74-trừu-tượng-hóa-điều-khiển-cổng) |
| Ghi nhận lịch sử ra vào | `access_events` (PostgreSQL) | [6.2](#62-phân-chia-schema-postgresql) |
| Cảnh báo người lạ / xe chưa đăng ký | topic `security.alerts` | [5.3](#53-danh-mục-kafka-topic) |
| AI Agent — 5 nhóm truy vấn | 5 tool ★ trong agent-service | [8.5](#85-ánh-xạ-trực-tiếp-từ-mô-tả-đề-tài) |
| Dashboard vận hành | `access-service` + WebSocket | [3.1](#31-sơ-đồ-tổng-quan) |
| Tỷ lệ sử dụng bãi xe | `occupancy:vehicle` (Redis) | [6.5](#65-redis--cấu-trúc-khóa) |
| Tình hình thu phí | `billing-service` | [4.1](#41-quyết-định-5-dịch-vụ--gateway) |
| Kiến trúc Microservices | 5 dịch vụ + gateway | [4](#4-phân-rã-dịch-vụ) |
| PostgreSQL — dữ liệu nghiệp vụ | 5 schema | [6.2](#62-phân-chia-schema-postgresql) |
| MongoDB — nhật ký và sự kiện AI | 3 collection | [6.4](#64-cấu-trúc-collection-mongodb) |
| Redis — dữ liệu truy cập thường xuyên | 7 nhóm khóa | [6.5](#65-redis--cấu-trúc-khóa) |
| Kafka — sự kiện giữa dịch vụ | 8 topic | [5.3](#53-danh-mục-kafka-topic) |

**Đối chiếu đầy đủ — không có yêu cầu nào trong mô tả đề tài bị bỏ sót.**

---

## Lịch sử thay đổi

| Phiên bản | Ngày | Nội dung |
|---|---|---|
| 1.0 | 2026-08-03 | Bản đầu tiên, lập sau khi mô tả đề tài được chốt |
| 1.1 | 2026-08-03 | Thay MinIO bằng **AWS S3** cho lưu trữ đối tượng. Bổ sung mục [6.6](#66-lưu-trữ-đối-tượng--aws-s3) (bucket, lifecycle, presigned URL, credential, chi phí), quy tắc chỉ chụp snapshot khi phát hiện người lạ, cập nhật mục 3.1 · 6.1 · 7.1 · 9.3 · 10.1 · 10.3 và thêm ADR-0009 |
| **2.0** | 2026-08-03 | ✅ **CHỐT KIẾN TRÚC.** Khép 4 lỗ hổng: `notification` → module `notify` trong access-service (ADR-0010); `mongo-sink` → mỗi dịch vụ ghi thẳng MongoDB (ADR-0011); bổ sung topic `ai.recognition` vào danh mục 5.3; thống nhất nginx chạy ở cả local full lẫn prod. Chốt thêm: WebSocket đi qua Gateway, `ai-service` tự đọc RTSP. Thêm [Bảng chốt kiến trúc](#-bảng-chốt-kiến-trúc) |

**Cập nhật sau chốt kiến trúc:**

- 2026-09-04 · ADR 0012 · thêm thanh toán MoMo sandbox vào billing-service.

---

## Việc cần xác nhận

- [ ] **Mô tả đề tài đã chốt hẳn chưa?** Nếu còn sửa được, nên bổ sung tên 5 dịch vụ vào câu cuối để khóa phạm vi: *"...theo kiến trúc Microservices gồm các dịch vụ: định danh, quản lý cư trú, kiểm soát ra vào, hóa đơn dịch vụ và xử lý AI"*
- [ ] **RAM máy của từng thành viên** — quyết định cách cấu hình docker-compose ([10.2](#102--yêu-cầu-máy-phát-triển))
- [ ] **GVHD có yêu cầu riêng về công nghệ hay tài liệu không?**
- [ ] **Nguồn dữ liệu camera khi demo** — webcam, file video, hay camera IP thật?
- [ ] **Tài khoản AWS** — đã có chưa, còn trong 12 tháng free tier không? Ai đứng tên (rủi ro nếu chỉ một người giữ credential)
- [ ] **Đã đặt AWS Budget alert 1 USD chưa?** ([6.6.8](#668-chi-phí))
- [ ] **Nhóm có cần làm việc offline không?** Nếu có, chuẩn bị sẵn LocalStack ([6.6.5](#665-trừu-tượng-hóa-và-môi-trường-phát-triển))
