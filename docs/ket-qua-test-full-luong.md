# Kết quả test full luồng — 09/11/2026

| | |
|---|---|
| **Phạm vi** | 16 luồng trong [`kich-ban-test-full-luong.md`](kich-ban-test-full-luong.md), 4 vai trò, gọi API thật qua gateway `:8080` |
| **Mã nguồn** | `backend` nhánh `feat/ai-agent` @ `76af0c0` (đã gồm bản sửa Gemini `thought_signature`) |
| **Cách chạy** | Script e2e theo từng mảng + đọc code đối chiếu logic; WebSocket thật cho bảo vệ/QL; ca âm cho mọi luồng |
| **AI** | chat `gemini-3.1-flash-lite`, phân loại `gemini-3.5-flash-lite`, embedding `gemini-embedding-001` (768 chiều) |

## 1. Tổng hợp

| Mảng | Luồng | Bước | PASS | FAIL | BLOCKED |
|---|---|---|---|---|---|
| Cư trú & phân quyền | 1, 2, 3, 4, 5, 14 | 246 | 225 | 19 | 2 |
| Cộng đồng & thu phí | 6, 7, 8, 9 | 91 | 86 | 4 | 0 (1 INFO) |
| An ninh | 10, 11, 12, 13, 16 | 123 | 116 | 5 | 2 |
| Trợ lý AI | 15 | ~41 | ~38 | 3 | 1 |

BLOCKED: đăng ký/quét khuôn mặt và OCR CCCD cần ai-service (cổng 8000, không chạy ở dev mode) — đường dự phòng "chuyển sang kiểm tra tay" đã kiểm và đúng; 1 câu chống lạm dụng AI chưa chạy lại.

**Phần chạy đúng (tiêu biểu):** chặn giả mạo header `X-User-Id/X-Roles`; cư dân không đọc/sửa/thanh toán được bản ghi của người khác (404/403); chuyển trạng thái sai thứ tự đều 409 (phản ánh, SOS, bàn giao, bưu kiện); logout thu hồi token; reset mật khẩu qua Mailpit dùng 1 lần; bảo vệ ngoài ca chỉ xem; đặt tiện ích trùng bị chặn; `Idempotency-Key` chặn ghi tiền 2 lần; MoMo sandbox tạo `payUrl`; PDF/Excel đúng định dạng; QR khách dùng lại bị từ chối và mã giả sinh cảnh báo; audit chỉ ADMIN xem.

**AI:** RAG trên pgvector (`vector(768)`, HNSW cosine) trả đúng đoạn, có trích dẫn, câu ngoài kho không bịa; 22 tool đọc khớp ToolCatalog theo vai trò, dùng token của chính người hỏi; số liệu AI trả khớp API gốc (nợ, thông báo, doanh thu, khách chờ duyệt, phản ánh mở); thẻ ghi (đăng ký khách, phản ánh) confirm tạo bản ghi thật, cancel không tạo, confirm lần 2 → 410, thẻ người khác → 403; hội thoại nhiều lượt hiểu ngữ cảnh; stream SSE đúng thứ tự `start → tool → delta → done`; chặn NGOAI_LE/VUOT_QUYEN/SPAM, tin >1000 ký tự 400, >10 câu/5 phút 429.

## 2. Lỗi cần sửa — theo mức độ

### Cao — **đã sửa cả 4** (kiểm lại qua gateway: 6/6 PASS)
- C1: thu tay > phần còn nợ → 400, hóa đơn giữ nguyên trạng thái.
- C2: `flush()` sau khi xóa thành viên cũ, rồi mới thêm mới → PATCH 200.
- C3: access-service `EmergencyRelay` nghe `emergency.events`, đẩy `emergency.raised/acknowledged/resolved/cancelled` lên WS (khung `{type, data}`, `data.id` = mã ca). Web/mobile cần tự nghe các type này để bỏ poll.
- C4: hồ sơ chưa đăng ký mặt thì xóa vector kiểu "cố gắng", ai-service chết không chặn; đã đăng ký mặt thì vẫn 503 như cũ (an toàn).

| # | Lỗi | Tái hiện | Chỗ sửa |
|---|---|---|---|
| C1 | Thu tay **vượt tổng hóa đơn** vẫn nhận, hóa đơn PAID, tổng thu bị đội | `POST /billing/invoices/{id}/payments` 1.646.750 trên hóa đơn 646.750 → 201 | `billing/PaymentService.java:109`, `dto/RecordPaymentRequest.java` (chỉ `@Positive`, không so phần còn nợ) |
| C2 | QL **không sửa được thành viên hộ** — mọi PATCH kèm `members` → 409 | PATCH `/households/{id}` gửi lại y nguyên danh sách | `residence/HouseholdService.java:100-108`: `clearMembers()` + `addMember()` cùng transaction, Hibernate INSERT chủ hộ mới trước DELETE cũ → đụng unique "1 chủ hộ/hộ" (V18) |
| C3 | **SOS không đẩy realtime** — `emergency.events` không có ai nghe | Cư dân bấm SOS, WS bảo vệ/QL không nhận bản tin nào trong 6 s (vẫn nhận `canh-bao.*`) | `residence/EmergencyEvent.java`, `common/event/Topics.java:15`; web chỉ thấy nhờ poll 3 s, mobile/tab nền không có |
| C4 | Xóa hộ / chuyển đi / xóa thành viên **trả 503 khi ai-service tắt**, kể cả người chưa đăng ký mặt | Xóa thành viên có hồ sơ ở dev | `residence/HouseholdPortalService.java:176-183` (`loaiKhoiSoHo` luôn gọi xóa vector) |

### Trung bình
| # | Lỗi | Chỗ sửa |
|---|---|---|
| T1 | Cư dân tự **xác thực CCCD không cần ảnh**: `confirm-cccd` không kiểm đã qua OCR → `VERIFIED`, đủ điều kiện tạm trú | `residence/ResidentService.java:237` |
| T2 | `PATCH /residents/me` đổi thẳng họ tên/SĐT/email — **bỏ qua luồng duyệt** đổi thông tin | `ResidentService.java:109-123` |
| T3 | Đăng ký với **mã mời sai/đã dùng vẫn 201**, tạo tài khoản RESIDENT xem được danh sách căn | `identity/AuthService.java:94-133`, `IdentityEventListener.java:63-75` |
| T4 | Sinh hóa đơn theo danh sách căn chỉ định vẫn tạo cho **căn trống**; tạo tay cũng không kiểm | `billing/InvoiceService.java:220-228`, `:100` |
| T5 | Tổng nợ cư dân cộng nguyên tiền hóa đơn, **không trừ phần đã thu một phần** | `InvoiceRepository.java:78-81`, `InvoiceService.java:189` |
| T6 | **Mở cửa tay bị đếm là lượt vào** (IN + ALLOWED) → dashboard `entriesToday`, `activePeople` tăng | `access/AccessEvent.java:124-126`, `AccessSecurityService.java:66-69,82-84` |
| T7 | **Ca đã tắt vẫn tính "đang trong ca"** (không lọc `dangDung`) | `access/patrol/TrongCaService.java:36-43`, `PatrolGuardService`, `BanGiaoService` |
| T8 | Xóa căn còn hộ/hợp đồng vẫn được; tạo lại cùng mã thì hợp đồng cũ hiện lại; hợp đồng nhận cư dân căn khác; lý do từ chối xe không lưu trên bản ghi xe | `ApartmentService`, `LeaseService`, `ResidentPortalService` (chi tiết trong báo cáo cư trú) |
| T9 | AI: ngưỡng RAG `0.55` quá thấp — câu ngoài kho vẫn kèm 5 trích dẫn nhiễu (0.58–0.63) | `agent-service/application.yml:79`, `KnowledgeService.java:97` → nâng ~0.65 |
| T10 | AI: **CCCD đầy đủ gửi sang LLM** trong kết quả tool tra cư dân/khách | `agent/tools/SecurityTools.java:89-99` → che số |
| T11 | AI: lượt có tool mất 11–28 s, một lượt 30,1 s chạm `timeout-seconds: 30` | gói Gemini free; cân nhắc timeout/stream sớm |

### Thấp
- Kỳ `2026-13` lọt qua (regex không giới hạn tháng) — `GenerateRequest.java:24`, `CreateInvoiceRequest.java:8`.
- Đặt tiện ích khung giờ đã qua trong ngày vẫn 201 — `ResidentPortalService.java:535`.
- Phân công phản ánh chỉ có `assigneeName` trả 200 nhưng bỏ tên; mỗi lần gọi ghi đè hạn — `ResidentServiceRequest.java:58`.
- Khách không qua đêm không giới hạn thời lượng, nhận khoảng đã qua; BV tạo khách cho căn không tồn tại.
- Biển số không chuẩn hóa (`59T1-xxx` ≠ `59T1 xxx`).
- Sự cố nhận `severity` tùy ý, RESOLVED mở lại được, không có lịch sử trạng thái.
- Gateway nhớ kết quả trong-ca 30 s (`TrongCaClient.java:23`).
- `activePeople` chỉ tính 100 sự kiện gần nhất; phân công tuần tra không kiểm người nhận là SECURITY.
- AI: request có `conversationId` sai vẫn trừ lượt; bộ phân loại không biết vai trò người hỏi (bảo vệ hỏi CCCD bị chặn nhầm NGOAI_LE); tin rỗng báo lỗi tiếng Anh; admin chưa có tool đếm cư dân.

### Ghi chú vận hành
- **Gemini free tier:** `gemini-3-flash-preview` chỉ **20 request/ngày/project** — hết sau ~7–10 câu có tool. Đang dùng `gemini-3.1-flash-lite` (hạn mức riêng, chạy ổn). Demo thật nên dùng key trả phí hoặc có model dự phòng khi gặp 429; hiện người dùng vẫn bị trừ lượt và chỉ thấy câu lỗi chung.
- Hóa đơn chỉ chuyển OVERDUE lúc job 01:00 — trong ngày `summary.overdueInvoices` vẫn 0 dù web hiển thị quá hạn.
- Số tiền hóa đơn lấy `monthlyFee` của căn; diện tích/đơn giá loại phí không tham gia.

## 3. Seed

`node tools/seed/index.mjs` — chạy lại không tạo thêm (đã kiểm: lần 2 tạo 0 bản ghi, không lỗi).

| Module | Tạo |
|---|---|
| `core` | 5 căn S1/S2, 6 tài khoản `seed.*` (QL đủ quyền chi tiết), hồ sơ cư dân qua Kafka |
| `cu-tru` | 3 hộ + thành viên, 4 xe (2 duyệt / 1 từ chối / 1 chờ), 1 hợp đồng thuê, 3 khách, 3 bưu kiện, 1 đề nghị đổi thông tin |
| `cong-dong` | 3 tiện ích, 3 đặt chỗ, 5 phản ánh nhiều trạng thái (có đánh giá), 3 thông báo, 2 lịch bảo trì |
| `thu-phi` | Hóa đơn 2026-10/11: CD-A còn nợ kỳ này, CD-B trả hết, CD-C nợ có quá hạn |
| `an-ninh` | Cổng "Hầm xe" + camera go2rtc, khu "Tòa S" 4 checkpoint, ca 06:00–22:00 hôm nay cho `seed.baove1` (tính theo giờ VN), ca hôm qua cho `seed.baove2`, 2 sự cố |
| `tri-thuc` | Nạp `noi-quy-mau.md` vào kho tri thức AI nếu kho trống |

Dữ liệu test còn sót (mang tiền tố `E2E`/`[TEST cu-tru]`): căn `S2-305`, `S2-306` + 2 tài khoản `cutru.*` (không gỡ được vì lỗi C2/C4), vài khách/bưu kiện/hợp đồng/sự cố test (hệ thống không có API xóa), hóa đơn test trên `S2-302`/`S1-102`.
