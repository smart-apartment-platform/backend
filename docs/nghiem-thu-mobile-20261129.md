# Nghiệm thu Mobile — 29/11/2026

Phạm vi theo yêu cầu mới: chỉ Mobile và Backend/API cần cho Mobile. Web chỉ đọc để đối chiếu. Nhận diện tại cổng, RTSP, go2rtc, ESP32 và điều khiển cổng thuộc Web, ngoài phạm vi triển khai Mobile lần này.

Baseline: frontend `e65b4ca119ca67c050e87e35882b4b8a1f942487`; backend `1159be1b71b211959fc4a89081ad2d6baabe12ad`. Hai working tree sạch khi bắt đầu. Không hoàn tác thay đổi có sẵn, không sửa dữ liệu production, không chuyển tiền thật.

Các bằng chứng lịch sử ở [checklist-mobile-e2e.md](checklist-mobile-e2e.md) không có nghĩa đã chạy lại trong đợt này. PASS chỉ áp dụng cho đúng tầng và ca kiểm thử được ghi nhận; test provider giả lập không chứng minh dịch vụ thật hoạt động.

| Thứ tự | Role / chức năng | Phát hiện / công việc | Trạng thái đợt này | Bằng chứng / điều kiện còn thiếu |
|---|---|---|---|---|
| 1 | Cư dân / CCCD | Sửa gửi byte ảnh trên Expo 58, timeout, rollback trạng thái lỗi, chọn ảnh, form chỉnh sửa/validate và lưu giới tính; đồng bộ đổi tên qua outbox | PASS (serializer/API/DB) / BLOCKED (FPT thật) | Residence 490 test; Gateway 152 test; FPT key và ảnh CCCD hợp lệ chưa có |
| 2 | Cư dân / đăng ký khuôn mặt | Mobile bật strictRegistration: chống giả mạo, ảnh tối/mờ, không trộn vector nhiều người; retry tải trạng thái | PASS (API/model/DB) / NOT TESTED (chụp điện thoại) | OCR/face 70 passed, 3 skipped; test model thật dùng ảnh mẫu công khai, không thay thế kiểm thử chụp ba góc |
| 3 | Đồng bộ khuôn mặt với Web | Giữ endpoint/JSON, vector 512 chiều L2, schema ai.face_embedding và mặc định Web cũ | PASS (contract + model/DB) | Đăng ký bằng model thật, đọc lại 3 vector từ PostgreSQL rồi API identify hiện có nhận đúng resident_id, similarity > 0.95. Chưa nghiệm thu với camera Web thật |
| 4 | Thanh toán | Thêm ảnh minh chứng riêng tư cho khoản chờ; chỉ căn hộ sở hữu được gửi; quản lý xem; cấm đổi ảnh sau xử lý | PASS (API/DB) / NOT TESTED (UI gửi ảnh) / BLOCKED (merchant thật) | 264 billing test; ảnh QA 34.341 byte cùng SHA-256 khi đọc lại, căn hộ khác 404. Yêu cầu QA FAILED, hóa đơn QA CANCELLED; không chuyển tiền thật |
| 5 | Bảo vệ / QR khách | Camera decode → API → event DB; lặp quét, vào/ra, phân quyền | NOT TESTED | Camera điện thoại thật chưa kết nối |
| 6 | Quản lý/Admin / Excel & PDF | Native lưu file nay đọc lại toàn bộ nội dung để so khớp trước khi share | PASS (PDF native, XLSX API) / NOT TESTED (XLSX native đợt này) | PDF đúng INV-2026-0006/S2-301/11-2026/3.600.000đ; XLSX 5.358 byte đọc đủ 3 sheet, tháng 11 phát hành 11,7 triệu/đã thu 8 triệu/còn nợ 3,7 triệu khớp API; import có test DB |
| 7 | AI / 4 role | Gemini embedding probe 200/768 chiều; kiểm vector lỗi bảo toàn kho; sửa classifier cho nghiệp vụ | PASS (nội bộ/probe) / BLOCKED (gửi corpus/dữ liệu seed ra Gemini) | 164 agent test; 12 preset nằm trong 133 kiểm tra local đều pass. Bộ duyệt tự động yêu cầu đồng ý cụ thể trước khi gửi nội quy/dữ liệu seed ra Google. Kho hoạt động vẫn LOCAL/10 chunk |
| 8 | Cư dân / toàn bộ nghiệp vụ | API đọc, đăng nhập/đăng xuất, yêu cầu QA và SOS liên vai trò | PASS (các ca API trong log) / NOT TESTED (mọi nút/form UI) | 133/133 regression local; không suy rộng thành toàn bộ CRUD/màn hình đã pass |
| 8 | Quản lý / toàn bộ nghiệp vụ | API hàng chờ/yêu cầu/hợp đồng/hóa đơn; đối chiếu minh chứng | PASS (các ca API trong log) / NOT TESTED (mọi nút/form UI) | Như trên; pending proof API và phân quyền đã test thật |
| 8 | Bảo vệ / toàn bộ nghiệp vụ | API khách, giao hàng, tuần tra, bàn giao, sự cố, ca trực; xử lý SOS QA | PASS (các ca API trong log) / NOT TESTED (mọi nút/form UI) | Như trên; QR camera điện thoại chưa test |
| 8 | Admin / toàn bộ nghiệp vụ | API tài khoản/audit/quota/knowledge/thu phí và quyền chéo | PASS (các ca API trong log) / NOT TESTED (mọi nút/form UI) | Như trên; không gọi Gemini bằng corpus khi chưa được đồng ý |
| 9 | APK Release | Sửa cấu hình HTTP riêng API host, Ninja đường dẫn dài/RAM và thêm script build tái sử dụng; cài/chạy độc lập trên BlueStacks | PASS (build/signature/package, đăng nhập 4 role và các luồng UI ghi dưới đây) / NOT TESTED (mọi CRUD, điện thoại vật lý) | Build cuối SUCCESSFUL 2m17s; arm64-v8a, 43.157.595 byte, debug signing; [APK](../../artifacts/mobile/20261129/SmartRes-1.0.0-arm64-release-20261129.apk), [kiểm tra và danh sách bằng chứng](../../artifacts/mobile/20261129/verification.json) |
| 10 | Không sửa Web / API tương thích | Git diff/untracked chỉ có Mobile trong frontend; AST thuật toán nhận diện giữ nguyên; không thấy giá trị secret trong file thay đổi | PASS (kiểm tra source) | [scope](../../tmp/mobile-scope-verification-20261129.json), [manifest file](../../tmp/mobile-changed-files-20261129.json) |

## Nhật ký

- Chạy APK theo yêu cầu tiếp tục ngày 29/11: ADB install trả `Connect error for write: closed`, sau đó cài thành công bằng Install APK của BlueStacks. Icon SmartRes mở bản APK độc lập, không qua Expo Go. Công cụ điều khiển Windows đã hoạt động trở lại; đưa cửa sổ BlueStacks vào màn hình và phóng lớn trước khi thao tác. Blocker hộp thoại của lần trước đã phục hồi, không còn chặn kiểm tra đăng nhập 4 role.
- APK Cư dân `seed.cudan.c`: đăng nhập, dashboard S2-301/công nợ 7.200.000đ; trợ lý câu có sẵn trả kỳ 2026-11 còn 3.600.000đ/1 hóa đơn; tab Phí có từng kỳ 3.600.000đ; mở QR MB và MoMo; tải trạng thái chưa đăng ký khuôn mặt; đăng xuất thành công. MB hiển thị 0585631533, chủ Trần Đoàn Khỏe, hóa đơn INV-2026-0006/3.600.000đ; MoMo hiển thị PSP2602516500000522 cùng chủ tài khoản. Không bấm báo đã chuyển và không chuyển tiền trong lần chạy APK này.
- APK Quản lý `seed.quanly`: đăng nhập và dashboard thật; nhập thủ công `Doanh thu kỳ này thế nào?`, nhận kỳ 2026-11, phát hành 11.700.000đ/đã thu 8.000.000đ/còn phải thu 3.700.000đ, 4 hóa đơn (2 đã thu, 1 chưa thu, 1 quá hạn); đăng xuất thành công. APK Bảo vệ `seed.baove1`: đăng nhập, dashboard và câu có sẵn thống kê vào/ra trả hôm nay 0 vào/1 ra/0 đang có mặt; đăng xuất thành công. APK Admin `admin`: đăng nhập, dashboard 14 tài khoản/8 cư dân/5 căn đang ở/công nợ toàn kỳ 7.300.000đ, câu doanh thu có sẵn trả cùng số liệu kỳ 2026-11 như Quản lý. Giữ APK mở ở câu trả lời doanh thu của Admin để người dùng xem.
- Các câu trợ lý trên APK dùng intent nghiệp vụ nội bộ (`hoa_don_cua_toi`, `doanh_thu`, `dang_co_mat`) trước LLM; không gửi corpus hay dữ liệu tài khoản ra Google để vượt blocker đồng ý. Việc nhập và gửi câu doanh thu thủ công không chứng minh đã gọi Gemini.
- Quan sát chưa chốt: mouse-wheel và kéo cuộn không làm hồ sơ cư dân di chuyển rõ ràng khi dùng công cụ trên BlueStacks; chưa xác định do ánh xạ input hay giao diện, không đánh dấu cuộn PASS. Đã dùng tab Bảo mật để tiếp cận nút đăng xuất. Bàn phím che vùng soạn chat được đóng bằng Escape trước khi gửi. Không thay source chỉ dựa trên kết quả input chưa chắc chắn.
- Ảnh APK: [Cư dân tổng quan](../../tmp/mobile-apk-resident-dashboard-20261129.png), [Cư dân trợ lý](../../tmp/mobile-apk-resident-ai-20261129.png), [MB QR](../../tmp/mobile-apk-mb-qr-20261129.png), [MoMo QR](../../tmp/mobile-apk-momo-qr-20261129.png), [Quản lý tổng quan](../../tmp/mobile-apk-manager-dashboard-20261129.png), [Quản lý doanh thu](../../tmp/mobile-apk-manager-revenue-20261129.png), [Bảo vệ tổng quan](../../tmp/mobile-apk-security-dashboard-20261129.png), [Bảo vệ trợ lý](../../tmp/mobile-apk-security-ai-20261129.png), [Admin tổng quan](../../tmp/mobile-apk-admin-dashboard-20261129.png), [Admin doanh thu](../../tmp/mobile-apk-admin-revenue-20261129.png). Chỉ nghiệm thu các ca đã nêu; không chuyển mọi chức năng trong bảng thành PASS.
- Khởi động: đã đọc yêu cầu đính kèm; xác nhận Git baseline sạch ở hai repo. Mọi kết luận tích hợp thật sẽ tách khỏi test hợp đồng/sandbox.
- UI đã kiểm: cư dân seed.cudan.c đăng nhập; CCCD chưa xác thực, form hai mặt; trạng thái khuôn mặt gặp lỗi tải rồi nút Thử lại trả đúng chưa đăng ký; trợ lý preset kỳ 2026-11 trả đúng 3.600.000đ; khoản phí tổng 7.200.000đ; xuất PDF → share → Save on File Manager → Saved Files. Không đánh dấu camera enrollment/QR decode pass.
- Lịch sử trước khi chạy APK: công cụ điều khiển Windows bị chặn ở hộp thoại Choose a folder: `failed to activate captured window`, đã khôi phục window và thử Raise nhưng vẫn lỗi, nên dừng UI ở thời điểm đó. Đã phục hồi trong lần chạy APK ghi bên trên; các ca chưa thực hiện vẫn NOT TESTED.
- Nguồn quy trình UI: [computer-use SKILL.md](C:/Users/PC/.codex/plugins/cache/openai-bundled/computer-use/26.1120.50957/skills/computer-use/SKILL.md), hướng dẫn Recovery: “Refresh the app/window selection and retry once; report the exact error if recovery fails.” Đã thử phục hồi nhưng lỗi kích hoạt còn lặp; không coi thao tác chưa biết kết quả là PASS.
- Bộ duyệt tự động đã từ chối script gửi toàn bộ docs/noi-quy-mau.md và câu hỏi dùng dữ liệu seed sang Google Gemini. Script chưa chạy; không thực hiện bằng đường UI hay đường khác. Câu hỏi đồng ý đang chờ trả lời. Probe embedding riêng chỉ gửi một câu QA không có dữ liệu tài khoản, trả HTTP 200, 768 chiều hữu hạn.
- QA chuyển khoản: invoice `d2171238-c5c3-4954-a9dd-c3a82e44968f` / INV-2026-0008 / kỳ 2026-09 / S2-301 / 1.000đ; payment `b209448a-9cce-4ee4-998c-00f14519bfda`. Ảnh ghi rõ QA TEST ONLY - NO PAYMENT. API chủ căn/Quản lý 200; căn khác 404; SHA-256 `3701992d1039650e0dd5c58cc0f5f713582ef905112cec04cde91be508965bc5`. DB: payment FAILED, invoice CANCELLED, ảnh PNG 34.341 byte. Không ghi SUCCEEDED, không ghi nhận doanh thu.
- PDF native: [tệp đã lấy từ luồng Android](../../tmp/mobile-native-export-20261129/hoa-don-S2-301-2026-11.pdf), [render đã xem](../../tmp/mobile-native-export-20261129/invoice-render.png), [nội dung trích xuất](../../tmp/mobile-native-export-20261129/pdf-readback.txt). SHA-256 PDF `09694ca1df75683f4f78a3fb70b693c34b26d0281efe317ab8868f71500e17ff`.
- XLSX API: [đối chiếu cả 3 sheet](../../tmp/mobile-native-export-20261129/revenue-api-2026-11.verified.json). Trình kiểm tra đọc ZIP/XML, số tiền cả dạng scientific notation của Excel; không suy diễn bước chia sẻ native XLSX đã pass.
- OCR âm tính trên gateway local: ảnh QA không phải CCCD bị từ chối 422; đọc lại hồ sơ xác nhận `VERIFICATION_FAILED`, tên giữ nguyên; confirm sau thất bại bị từ chối 409. Hồ sơ seed `cc6435f2-51be-4850-b2f9-8f21797b0849` ban đầu NOT_VERIFIED, hiện VERIFICATION_FAILED do ca thử này; không thay thông tin CCCD. Face strict với ảnh không có mặt trả ok=false/faces=0. [log](../../tmp/mobile-local-boundaries-20261129.json).
- Sửa Gateway: POST OCR/check/enroll có timeout 60 giây và circuit breaker riêng; GET/route thường giữ giới hạn cũ. Backend giả lập độ trễ 11 giây được dùng để kiểm ngân sách timeout, không tính là OCR FPT thật. 152/152 test Gateway pass; JAR/image QA đã chạy trên Docker local.
- Sửa multipart Mobile theo [Expo 58 FileSystem](https://docs.expo.dev/versions/v58.0.0/sdk/filesystem/#uploading-files-using-expofetch): bộ `convertFormDataAsync` trong SDK đã cài từ chối phần chỉ có URI. CCCD/check/enroll nay đọc byte bằng File.arrayBuffer, gửi Blob có filename/MIME; kiểm kích thước thực, ảnh rỗng, ảnh không đọc được. Test dùng chính serializer SDK kiểm byte nhị phân và các phần lặp; phần đọc file native được thay bằng fixture trong test, chưa thay thế ca camera thật.
- Sửa giữ phiên: mất mạng hoặc refresh HTTP 429/500/503 không xóa token; refresh 401/403 vẫn kết thúc phiên. Ca phục hồi sau 503 xác nhận có thể thử lại không phải đăng nhập mới. Không tự phát lại thao tác ghi đã lỗi.
- Dọn đúng 3 container PostgreSQL/Mongo/Redis test riêng sau khi test xong; không xóa container/volume của stack local chính. Bằng chứng log được giữ trong workspace.
- Kiểm tra cuối Gateway 4 role: 16/16 PASS; câu doanh thu nội bộ của Quản lý/Admin khớp đúng kỳ 2026-11 và 3 số tiền từ Billing; Cư dân/Bảo vệ bị từ chối xem doanh thu. [log](../../tmp/mobile-local-smoke-final-20261129.jsonl). Lần đầu test tự đặt kỳ vọng 403 cho `/residents/me/faces` của Quản lý/Admin, nhưng contract hiện có cho staff đọc hồ sơ cư dân và tài khoản này không gắn cư dân nên trả 404. Đã đối chiếu lại contract, kiểm thông báo không có hồ sơ thay vì sửa API để ép test pass; [log kỳ vọng ban đầu](../../tmp/mobile-local-smoke-initial-contract-20261129.jsonl) được giữ.
- APK: lần build đầy đủ 24m36s thành công, lần build cuối sau sửa multipart/giữ phiên bằng script mới 2m17s thành công. `apksigner verify` xác nhận chữ ký v2 hợp lệ, signer Android Debug; manifest không bật debuggable. Min SDK 24, target SDK 36, chỉ ABI arm64-v8a. Bundle trong APK khớp toàn bộ byte với bundle cuối được Gradle sinh ra. API LAN `192.168.1.8`, chỉ host này được phép HTTP, các HTTP host khác bị chặn; không tìm thấy giá trị secret backend trong bundle, không đóng gói `.env`/keystore.
- SHA-256 APK: `29b0ad0a2ed7f72d8c33e9107b041de9e607aae7f0fafd30ffcbe72a2e08fc8b`. [Build log](../../tmp/mobile-apk-release-final-20261129.log), [chữ ký](../../tmp/mobile-apk-signature-20261129.log), [manifest](../../tmp/mobile-apk-manifest-20261129.log), [network security](../../tmp/mobile-apk-network-20261129.log). Build đã qua Android lintVital; cảnh báo deprecation của thư viện/Gradle vẫn có trong log, không bị tắt để che lỗi.

## Bằng chứng tự động

| Bộ kiểm tra | Kết quả đã chạy | Log |
|---|---|---|
| Mobile typecheck + Vitest | PASS; 80/80, 20 file test | [typecheck](../../tmp/mobile-typecheck-final-20261129.log), [Vitest](../../tmp/mobile-vitest-final-20261129.log) |
| ESLint src + plugins | PASS, exit 0, max-warnings=0 | [log](../../tmp/mobile-eslint-final-20261129.log); chạy binary trực tiếp, không tắt rule |
| Residence đầy đủ sau thêm opt-in tương thích | PASS 490/490 | [log](../../tmp/mobile-residence-compatible-final-20261129.log) |
| Billing đầy đủ sau minh chứng | PASS 264/264 | [log](../../tmp/mobile-final-backend-20261129.log) |
| Agent đầy đủ, Mongo/Redis/PostgreSQL tách biệt | PASS 164/164 | [log](../../tmp/mobile-agent-full-final-20261129.log) |
| Gateway đầy đủ sau sửa timeout | PASS 152/152 | [log](../../tmp/mobile-gateway-final-20261129.log) |
| Identity / Access, không thay code trong đợt này | PASS 108/108 và 423/423 | [log hồi quy](../../tmp/mobile-backend-regression-20261129.log); không cộng đè các module đã chạy lại |
| AI toàn bộ sau sửa policy/model | PASS 134, SKIPPED 10 | [log + lý do skip](../../tmp/mobile-ai-full-final-20261129.log) |
| AI OCR/face/policy/real-model sau sửa | PASS 70, SKIPPED 3 | [log](../../tmp/mobile-ai-real-model-final-20261129.log) |
| API nhiều role local | PASS 133/133 | [log](../../tmp/mobile-regression-new-request-20261129.jsonl) |
| Gateway + doanh thu nội bộ sau triển khai | PASS 16/16 | [log](../../tmp/mobile-local-smoke-final-20261129.jsonl) |
| APK Release mới nhất | PASS build, ký/ABI/bundle/manifest; PASS cài/chạy trên BlueStacks, đăng nhập 4 role và các ca UI ghi trong Nhật ký; điện thoại vật lý NOT TESTED | [log](../../tmp/mobile-apk-release-final-20261129.log), [verification + ảnh](../../artifacts/mobile/20261129/verification.json) |
| Minh chứng API live local | PASS chủ căn + quản lý, 404 căn khác; hash đúng | [log](../../tmp/mobile-proof-live-20261129.jsonl) |
| Dọn nghiệp vụ QA | FAILED/CANCELLED đúng dự kiến | [log](../../tmp/mobile-proof-cleanup-20261129.jsonl) |

## Checklist theo role để tiếp tục

Các dòng dưới là phạm vi source Mobile đang có. “PASS đọc” chỉ có nghĩa API đọc đã được gọi và kiểm tra ở đợt này; không đồng nghĩa CRUD, tìm kiếm, từng nút hay validation UI đã được nghiệm thu. Bằng chứng UI của các phiên trước được giữ nguyên trong checklist lịch sử, không chuyển thành PASS mới.

| Role / nghiệp vụ | Source Mobile chính (dưới `mobile/src/`) | Kết quả đợt này / phần còn phải kiểm |
|---|---|---|
| Chung: đăng nhập/đăng xuất, đúng role | `auth/`, `api/client.ts` | PASS API cho 7 tài khoản seed; APK BlueStacks đăng nhập Cư dân C/Quản lý/Bảo vệ 1/Admin; đăng xuất 3 role đầu, Admin giữ mở để xem. Không suy rộng mọi tài khoản/trạng thái lỗi |
| Chung: hiện mật khẩu, đổi mật khẩu, hồ sơ | `app/(app)/(tabs)/tai-khoan.tsx`, `features/ca-nhan/` | Giữ hiện mật khẩu hiện có; sửa giữ phiên khi mạng/refresh lỗi. NOT TESTED toàn bộ form cá nhân trên mọi role |
| Cư dân: tổng quan/căn hộ | `features/tong-quan/`, `app/(app)/can-ho.tsx` | PASS API đọc 3 cư dân; NOT TESTED mọi trạng thái UI |
| Cư dân: hộ gia đình/thành viên | `app/(app)/ho-gia-dinh/` | PASS API đọc; thêm/sửa/xóa/thêm tài khoản/đồng ý sinh trắc UI NOT TESTED đợt này |
| Cư dân: phương tiện | `app/(app)/phuong-tien.tsx` | Source được đối chiếu, CRUD UI NOT TESTED đợt này |
| Cư dân: CCCD | `features/ca-nhan/XacThucCccd.tsx`, `api/residents.ts`, `api/anhMultipart.ts` | PASS serializer, API lỗi và DB lưu failure; FPT thật/ảnh hợp lệ BLOCKED |
| Cư dân/thành viên: khuôn mặt | `components/DangKyKhuonMat.tsx`, `api/faces.ts`, `api/anhMultipart.ts` | PASS retry UI/serializer/model/DB/contract; camera ba góc trên điện thoại NOT TESTED |
| Cư dân: khách thăm/QR/hủy khách | `app/(app)/khach.tsx` | PASS API đọc; CRUD/QR chia sẻ UI NOT TESTED đợt này |
| Cư dân: hàng gửi/xác nhận nhận | `app/(app)/hang-gui.tsx` | PASS API đọc; xác nhận nhận xuyên role UI NOT TESTED đợt này |
| Cư dân: phản ánh/yêu cầu/đính kèm | `app/(app)/phan-anh.tsx`, `features/ca-nhan/PhanAnh.tsx` | PASS API tạo → quản lý thấy → cư dân đọc → hủy QA; UI đính kèm/lọc NOT TESTED đợt này |
| Cư dân: tiện ích/đặt/hủy | `app/(app)/tien-ich.tsx` | PASS API đọc danh mục/booking; form đặt/hủy và duyệt xuyên role UI NOT TESTED đợt này |
| Cư dân: thông báo/lịch | `app/(app)/thong-bao.tsx`, `features/tong-quan/LichSapToi.tsx` | PASS API đọc; đánh dấu đã đọc/chi tiết UI NOT TESTED đợt này |
| Cư dân: SOS | `features/tong-quan/ResidentSosPanel.tsx` | PASS API tạo NEW → bảo vệ nhận/giải quyết → cư dân đọc RESOLVED và rời queue; UI các loại SOS chưa chạy lại |
| Cư dân: phí/công nợ/PDF | `app/(app)/(tabs)/phi.tsx`, `api/luuFile.ts` | PASS UI hiển thị 7,2 triệu, từng kỳ 3,6 triệu; PDF native đọc/render đúng; trạng thái mạng/nhấn lặp có test helper |
| Cư dân: QR MB/MoMo và báo đã chuyển | `features/phi/ChuyenKhoanModal.tsx` | PASS APK mở QR MB/MoMo và đúng người nhận theo cấu hình; PASS API báo PENDING trên hóa đơn QA trước đó, không chuyển tiền. Lần chạy APK không bấm báo đã chuyển; quét bằng app ngân hàng/MoMo thật NOT TESTED |
| Cư dân/Quản lý: minh chứng | `features/phi/MinhChungChuyenKhoan.tsx`, `api/minhChungChuyenKhoan.ts` | PASS API owner upload → manager đọc → hash/DB khớp, căn khác 404; chọn/gửi ảnh native UI NOT TESTED |
| Quản lý: tổng quan/yêu cầu/giao việc | `features/van-hanh/`, `app/(app)/operations/` | PASS API tổng quan/queue và thấy yêu cầu QA; chuyển trạng thái/giao việc/tìm kiếm UI NOT TESTED đợt này |
| Quản lý: duyệt xe | `app/(app)/vehicles/index.tsx` | PASS API đọc queue; duyệt/từ chối UI NOT TESTED đợt này |
| Quản lý: duyệt khách/tiện ích | `app/(app)/operations/khach.tsx`, `operations/dat-cho.tsx` | PASS API đọc booking; các quyết định duyệt/từ chối UI NOT TESTED đợt này |
| Quản lý: bảo trì/thông báo/đổi thông tin | `app/(app)/operations/` | PASS API đọc schedules; tạo/hủy/phát hành/duyệt UI NOT TESTED đợt này |
| Quản lý/Admin: cư dân/căn hộ/hộ/hợp đồng | `app/(app)/residents/`, `apartments/`, `households/`, `leases/` | Contract giữ nguyên, residence 490 test; API đọc hợp đồng pass. Toàn bộ CRUD UI/biên dữ liệu chưa chạy lại |
| Quản lý/Admin: hóa đơn/thu phí/đối soát | `app/(app)/billing/`, `features/thu-phi/` | Billing 264 test PASS; tạo hóa đơn QA → PENDING → reject → CANCELLED và DB thật đã đối chiếu. Không ghi nhận thanh toán thật; UI duyệt mọi nhánh chưa chạy lại |
| Quản lý/Admin: Excel import/export | `features/can-ho-ql/MeterImportModal.tsx`, `features/thu-phi/ReportModal.tsx` | PASS test import/DB hiện có và 3 sheet XLSX API; Android import/chia sẻ rồi mở XLSX chưa chạy lại |
| Quản lý/Admin: ca trực/báo cáo | `app/(app)/patrol-admin.tsx`, `patrol-reports.tsx` | Access 423 test PASS; CRUD ca/phân công/báo cáo UI NOT TESTED đợt này |
| Bảo vệ: dashboard/lịch sử/cảnh báo/sự cố | `app/(app)/security/` | PASS API đọc; tạo/chuyển/đóng sự cố, lọc lịch sử UI NOT TESTED đợt này |
| Bảo vệ: khách/duyệt/từ chối/QR vào ra | `security/khach.tsx`, `features/bao-ve/QuetQrCamera.tsx` | PASS API đọc; ghi IN/OUT có bằng chứng lịch sử; camera decode thật NOT TESTED |
| Bảo vệ: giao hàng/bàn giao đơn | `security/giao-hang.tsx` | PASS API đọc; tạo/nhận/giao UI xuyên role chưa chạy lại |
| Bảo vệ: tuần tra/nhận/bàn giao ca | `security/tuan-tra.tsx`, `features/tuan-tra/` | PASS API current/handovers; chụp ảnh điểm/nhận bàn giao UI chưa chạy lại |
| Bảo vệ: SOS | `components/EmergencyAlertBar.tsx` | PASS API nhận và xử lý SOS QA đến RESOLVED, queue cập nhật; UI banner chưa chạy lại |
| Admin: tài khoản/role/quyền | `app/(app)/accounts/`, `features/quan-tri/` | PASS đọc tài khoản và API role chéo 403; CRUD/cấp quyền/quota UI chưa chạy lại |
| Admin: audit | `app/(app)/audit.tsx` | PASS API actions/log; bộ lọc/từng bản ghi UI chưa chạy lại |
| Admin: AI knowledge/history/quota/stats | `app/(app)/agent-*.tsx` | PASS API đọc được liệt kê trong log; 164 agent test pass; UI quản trị/tái lập chỉ mục từ xa đang BLOCKED theo quyền gửi dữ liệu |
| AI: preset 4 role | `app/(app)/(tabs)/tro-ly.tsx` | PASS API 12 preset/tool tương ứng; APK Cư dân câu nợ kỳ 11 đúng 3,6 triệu, Bảo vệ câu vào/ra đúng 0/1, Admin câu doanh thu đúng kỳ 11. Quản lý nhập tay câu doanh thu cùng intent cũng pass. Không suy ra mọi câu tự nhập/Gemini đã đúng |
| AI: tự nhập/Gemini/embedding/RAG | Cùng màn trợ lý và backend agent | PASS probe 768 chiều, kiểm vector đầu vào và phân quyền nội bộ; corpus + dữ liệu seed ra Gemini BLOCKED, chưa thực hiện script bị từ chối |
| Thiết bị/cổng/nhận diện cũ | Các route hiện có `cameras`, `quet-mat`, `xem-anh`, `security/cua` | Giữ nguyên source; ngoài phạm vi triển khai mới theo yêu cầu, không thêm nhận diện/mở cổng vào Mobile |

## Điều kiện còn thiếu

- FPT OCR thật: `FPT_AI_API_KEY` có quyền Reader/IDR và quota; ảnh CCCD hai mặt được phép sử dụng, khớp CCCD của tài khoản test. Không cần đưa key vào Mobile hay Git.
- MoMo for Business: `MOMO_PARTNER_CODE`, `MOMO_ACCESS_KEY`, `MOMO_SECRET_KEY`, `MOMO_REDIRECT_URL`, `MOMO_IPN_URL` HTTPS nhận được callback; tài khoản sandbox/merchant được MoMo cấp. Số ví/QR cá nhân không thay thế credential merchant.
- Camera Mobile: điện thoại có Expo Go/development build cùng mạng, quyền camera, người test đồng ý chụp ba góc và QR khách thật. Cần hiệu chỉnh ngưỡng sáng/nét/yaw/liveness trên máy thật; test ảnh mẫu công khai không chứng minh mọi camera đều đạt.
- AI dữ liệu nghiệp vụ tự do/RAG từ xa: đồng ý cụ thể việc gửi nội dung mẫu và dữ liệu seed sang Google Gemini. Key hiện tại đã probe embedding thành công; chưa được phép tái lập chỉ mục corpus bằng đường khác.
- UI Windows đã phục hồi và chạy APK đủ 4 role; còn các luồng UI/CRUD chưa chạy và nguyên nhân thao tác cuộn hồ sơ không có kết quả rõ ràng khi điều khiển BlueStacks. Không còn coi lỗi hộp thoại cũ là blocker hiện tại.
- APK production: bản build local dùng signing debug của Expo template; cần keystore/alias/password và API HTTPS production nếu phát hành thực tế. Chưa coi bản test nội bộ là bản phát hành production.

## Tương thích và phạm vi

- Không đổi contract JSON/URI Web đang dùng. `strictRegistration` là multipart parameter tùy chọn, mặc định false; Mobile gửi true. Web cũ không gửi cờ giữ policy cũ; các test legacy được giữ và bổ sung.
- Không sửa thuật toán/endpoint identify, camera worker, RTSP/go2rtc/ESP32 hay source Web. Test identify chỉ dùng API hiện có để xác minh dữ liệu đăng ký tương thích, không triển khai nhận diện/mở cổng trên Mobile.
- Migration V12 chỉ tạo bảng minh chứng bổ sung, không sửa/xóa cột hay dữ liệu hóa đơn/thanh toán hiện có.
- `.env` chứa key và thông tin nhận tiền vẫn bị Git ignore. Embedding local tham chiếu key Gemini sẵn có trong `.env`, không hardcode key vào code.
- Kết luận hiện tại: có các phần đã sửa và có bằng chứng ở từng tầng; chưa đủ bằng chứng để tuyên bố Mobile hoàn thiện 100%.

## Danh sách file thay đổi của đợt này

Danh sách theo Git, không gồm `.env`, cache/build Android hay artifact trong `tmp`. Chưa commit/push thay đổi của đợt này.

### Mobile (frontend) - 25 file

- [mobile/app.json](<../../frontend/mobile/app.json>)
- [mobile/plugins/withApiNetworkSecurity.js](<../../frontend/mobile/plugins/withApiNetworkSecurity.js>)
- [mobile/scripts/README.md](<../../frontend/mobile/scripts/README.md>)
- [mobile/scripts/android-low-memory.gradle](<../../frontend/mobile/scripts/android-low-memory.gradle>)
- [mobile/scripts/build-android-release.ps1](<../../frontend/mobile/scripts/build-android-release.ps1>)
- [mobile/src/api/anhMultipart.test.ts](<../../frontend/mobile/src/api/anhMultipart.test.ts>)
- [mobile/src/api/anhMultipart.ts](<../../frontend/mobile/src/api/anhMultipart.ts>)
- [mobile/src/api/client.test.ts](<../../frontend/mobile/src/api/client.test.ts>)
- [mobile/src/api/client.ts](<../../frontend/mobile/src/api/client.ts>)
- [mobile/src/api/faces.test.ts](<../../frontend/mobile/src/api/faces.test.ts>)
- [mobile/src/api/faces.ts](<../../frontend/mobile/src/api/faces.ts>)
- [mobile/src/api/luuFile.test.ts](<../../frontend/mobile/src/api/luuFile.test.ts>)
- [mobile/src/api/luuFile.ts](<../../frontend/mobile/src/api/luuFile.ts>)
- [mobile/src/api/minhChungChuyenKhoan.test.ts](<../../frontend/mobile/src/api/minhChungChuyenKhoan.test.ts>)
- [mobile/src/api/minhChungChuyenKhoan.ts](<../../frontend/mobile/src/api/minhChungChuyenKhoan.ts>)
- [mobile/src/api/residents.ts](<../../frontend/mobile/src/api/residents.ts>)
- [mobile/src/app/(app)/(tabs)/phi.tsx](<../../frontend/mobile/src/app/(app)/(tabs)/phi.tsx>)
- [mobile/src/app/(app)/billing/index.tsx](<../../frontend/mobile/src/app/(app)/billing/index.tsx>)
- [mobile/src/components/DangKyKhuonMat.tsx](<../../frontend/mobile/src/components/DangKyKhuonMat.tsx>)
- [mobile/src/features/ca-nhan/ProfileCccd.tsx](<../../frontend/mobile/src/features/ca-nhan/ProfileCccd.tsx>)
- [mobile/src/features/ca-nhan/XacThucCccd.tsx](<../../frontend/mobile/src/features/ca-nhan/XacThucCccd.tsx>)
- [mobile/src/features/ca-nhan/profileCccdHelpers.test.ts](<../../frontend/mobile/src/features/ca-nhan/profileCccdHelpers.test.ts>)
- [mobile/src/features/ca-nhan/profileCccdHelpers.ts](<../../frontend/mobile/src/features/ca-nhan/profileCccdHelpers.ts>)
- [mobile/src/features/phi/MinhChungChuyenKhoan.tsx](<../../frontend/mobile/src/features/phi/MinhChungChuyenKhoan.tsx>)
- [mobile/src/features/thu-phi/InvoiceDetail.tsx](<../../frontend/mobile/src/features/thu-phi/InvoiceDetail.tsx>)

### Backend/API/config/docs - 31 file

- [.env.example](<../../backend/.env.example>)
- [ai-service/face_routes.py](<../../backend/ai-service/face_routes.py>)
- [ai-service/main.py](<../../backend/ai-service/main.py>)
- [ai-service/ocr_service.py](<../../backend/ai-service/ocr_service.py>)
- [ai-service/tests/test_face_routes.py](<../../backend/ai-service/tests/test_face_routes.py>)
- [ai-service/tests/test_mobile_face_real_model.py](<../../backend/ai-service/tests/test_mobile_face_real_model.py>)
- [ai-service/tests/test_ocr_service.py](<../../backend/ai-service/tests/test_ocr_service.py>)
- [backend/agent-service/src/main/java/vn/edu/srp/agent/config/AiBeans.java](<../../backend/backend/agent-service/src/main/java/vn/edu/srp/agent/config/AiBeans.java>)
- [backend/agent-service/src/main/java/vn/edu/srp/agent/knowledge/KnowledgeService.java](<../../backend/backend/agent-service/src/main/java/vn/edu/srp/agent/knowledge/KnowledgeService.java>)
- [backend/agent-service/src/test/java/vn/edu/srp/agent/knowledge/KnowledgeServiceTest.java](<../../backend/backend/agent-service/src/test/java/vn/edu/srp/agent/knowledge/KnowledgeServiceTest.java>)
- [backend/api-gateway/src/main/resources/application.yml](<../../backend/backend/api-gateway/src/main/resources/application.yml>)
- [backend/api-gateway/src/test/java/vn/edu/srp/gateway/ResidenceRegistrationTimeoutTest.java](<../../backend/backend/api-gateway/src/test/java/vn/edu/srp/gateway/ResidenceRegistrationTimeoutTest.java>)
- [backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProof.java](<../../backend/backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProof.java>)
- [backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofController.java](<../../backend/backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofController.java>)
- [backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofRepository.java](<../../backend/backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofRepository.java>)
- [backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofService.java](<../../backend/backend/billing-service/src/main/java/vn/edu/srp/billing/BankTransferProofService.java>)
- [backend/billing-service/src/main/resources/db/migration/V12__bank_transfer_proof.sql](<../../backend/backend/billing-service/src/main/resources/db/migration/V12__bank_transfer_proof.sql>)
- [backend/billing-service/src/test/java/vn/edu/srp/billing/BankTransferProofPersistenceTest.java](<../../backend/backend/billing-service/src/test/java/vn/edu/srp/billing/BankTransferProofPersistenceTest.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/FaceEnrollService.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/FaceEnrollService.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdPortalController.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdPortalController.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdPortalService.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/HouseholdPortalService.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/OcrService.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/OcrService.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentController.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentController.java>)
- [backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java](<../../backend/backend/residence-service/src/main/java/vn/edu/srp/residence/ResidentService.java>)
- [backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollServiceTest.java](<../../backend/backend/residence-service/src/test/java/vn/edu/srp/residence/FaceEnrollServiceTest.java>)
- [backend/residence-service/src/test/java/vn/edu/srp/residence/OcrServiceTest.java](<../../backend/backend/residence-service/src/test/java/vn/edu/srp/residence/OcrServiceTest.java>)
- [backend/residence-service/src/test/java/vn/edu/srp/residence/P1ResidencePersistenceTest.java](<../../backend/backend/residence-service/src/test/java/vn/edu/srp/residence/P1ResidencePersistenceTest.java>)
- [backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentServiceTest.java](<../../backend/backend/residence-service/src/test/java/vn/edu/srp/residence/ResidentServiceTest.java>)
- [docker-compose.yml](<../../backend/docker-compose.yml>)
- [docs/checklist-mobile-e2e.md](<../../backend/docs/checklist-mobile-e2e.md>)
- [docs/nghiem-thu-mobile-20261129.md](<../../backend/docs/nghiem-thu-mobile-20261129.md>)
