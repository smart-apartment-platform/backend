# Nội dung sửa cho Báo cáo Khóa luận

Mỗi mục dưới đây ghi rõ **thay cho đoạn nào** trong file Word, rồi đến văn bản thay thế dán thẳng vào được.
Nội dung đối chiếu với mã nguồn trên `main` ngày 19/11/2026.

> **Giả định:** nhận dạng biển số xe **bị bỏ khỏi phạm vi**, vì hệ thống chưa có. Nếu nhóm định làm kịp trước
> khi nộp thì giữ nguyên các đoạn về biển số và bỏ qua phần A.

---

## A. Gỡ "nhận dạng biển số" khỏi các đoạn đã viết

Tìm và sửa ở từng chỗ sau (không cần viết lại cả đoạn):

| Vị trí | Sửa thành |
|---|---|
| Abstract, đoạn 2 | "…Computer Vision modules for resident face recognition with liveness detection and ID-card (CCCD) OCR at registration." Bỏ "license plate recognition", "unregistered vehicles", "parking utilization". |
| Abstract, Keywords | Bỏ "License Plate Recognition"; thêm "Liveness Detection", "IoT Door Control". |
| Lời mở đầu mục 1, đoạn 2 | "…Computer Vision ngày càng được ứng dụng trong nhận diện khuôn mặt và trích xuất thông tin giấy tờ…" |
| 1.1 đoạn 2 và 3; 1.2 đoạn 2; 1.3.2 gạch "Nhận diện tại cổng" | Thay "nhận diện khuôn mặt và (nhận dạng) biển số xe/phương tiện" bằng "nhận diện khuôn mặt cư dân và khách đã đăng ký". Thay "phương tiện chưa đăng ký" bằng "khuôn mặt nghi giả mạo hoặc mã khách không hợp lệ". |
| 1.3.2 gạch "Dashboard"; 1.2 đoạn 3 | Bỏ "tỷ lệ sử dụng bãi xe". |
| 1.3.5 đoạn 1 | Bỏ "nhận dạng biển số". |
| 1.4.3 | "…xem kết quả nhận diện khuôn mặt theo thời gian gần thực. Khi hệ thống phát hiện người lạ, khuôn mặt nghi giả mạo hoặc trường hợp không đủ quyền…" |
| 2.5.1 đoạn 2 | "…để phát hiện khuôn mặt, kiểm tra người thật và tạo dữ liệu phục vụ kiểm tra quyền truy cập." |

Phương tiện vẫn là một phân hệ **quản lý** (cư dân đăng ký xe, Ban quản lý duyệt, bảo vệ tra cứu theo biển số nhập tay) — giữ nguyên các câu nói về "quản lý phương tiện".

---

## B. Mục 1.3.2 — hai gạch đầu dòng cần thay

**Thay gạch "Tài khoản và phân quyền":**

> Tài khoản và phân quyền: đăng ký, đăng nhập, quản lý phiên, đặt lại mật khẩu và phân quyền theo bốn vai trò (quản trị viên, Ban quản lý, bảo vệ, cư dân); ngoài vai trò, quản trị viên có thể cấp hoặc thu hồi từng quyền riêng cho một tài khoản.

**Thay gạch "Phần mở rộng có điều kiện"** bằng hai gạch:

> Các chức năng mở rộng đã hiện thực: thanh toán hóa đơn trực tuyến qua cổng MoMo (môi trường thử nghiệm); điều khiển cửa tự động bằng vi điều khiển ESP32 qua giao thức MQTT; đọc luồng camera IP (RTSP) để nhận diện tự động; cổng thông tin cư dân trên web; ứng dụng di động; đặt tiện ích chung; tiếp nhận và xử lý phản ánh cư dân; quản lý bưu kiện, hợp đồng thuê, tạm trú; báo khẩn cấp; tuần tra và bàn giao ca bảo vệ.
>
> Hướng phát triển tiếp theo: nhận dạng biển số phương tiện, kiểm soát thang máy, giám sát camera toàn tòa nhà và triển khai trên hạ tầng đám mây.

Mục **1.3.5** đoạn cuối và mục **1.4.4** đoạn cuối sửa theo cùng nội dung: bỏ câu "ứng dụng di động riêng được xem là chức năng mở rộng", thay bằng "Chức năng dành cho cư dân được cung cấp trên cả giao diện web và ứng dụng di động."

Mục **1.3.5** đoạn 3 thay bằng:

> Việc điều khiển cửa được hiện thực ở mức nguyên mẫu: một mạch ESP32 điều khiển relay, còi và màn hình LCD, nhận lệnh qua MQTT. Hệ thống cũng có chế độ mô phỏng thiết bị để kiểm thử khi không có phần cứng. Việc tích hợp với barrier và khóa công nghiệp tại tòa nhà thực tế nằm ngoài phạm vi khóa luận.

---

## C. Mục 1.3.3 — Công nghệ sử dụng (thay toàn bộ)

> Hệ thống được xây dựng bằng các công nghệ sau:
>
> - **Giao diện web:** React 19, TypeScript và Vite, định tuyến bằng React Router.
> - **Ứng dụng di động:** React Native trên nền Expo, dùng chung API với giao diện web.
> - **Dịch vụ nghiệp vụ:** Java 21 và Spring Boot 3.5, tổ chức thành năm dịch vụ (identity, residence, access, billing, agent) đứng sau một API Gateway xây bằng Spring Cloud Gateway.
> - **Dịch vụ thị giác máy tính:** Python với FastAPI; InsightFace (bộ mô hình buffalo_l gồm SCRFD để phát hiện khuôn mặt và ArcFace để trích xuất đặc trưng) chạy trên ONNX Runtime; một mô hình chống giả mạo khuôn mặt; PaddleOCR để đọc căn cước công dân; OpenCV để xử lý ảnh và đọc luồng camera RTSP.
> - **AI Agent:** Spring AI kết nối mô hình ngôn ngữ lớn (Gemini hoặc Grok, có cơ chế chuyển dự phòng), mô hình embedding của Gemini cho kho tri thức.
> - **Dữ liệu:** PostgreSQL 17 với phần mở rộng pgvector cho dữ liệu nghiệp vụ và vector đặc trưng, truy cập qua JPA/Hibernate, quản lý thay đổi lược đồ bằng Flyway; MongoDB cho nhật ký kiểm toán và lịch sử hội thoại của AI Agent; Redis cho phiên đăng nhập, giới hạn tần suất và kênh phát tin thời gian thực; Apache Kafka cho trao đổi sự kiện giữa các dịch vụ.
> - **Thiết bị:** vi điều khiển ESP32 điều khiển cửa, giao tiếp qua MQTT (Mosquitto); go2rtc làm trung gian luồng camera.
> - **Tích hợp bên ngoài:** cổng thanh toán MoMo.
> - **Triển khai và quy trình:** Docker và Docker Compose, Nginx làm cổng vào; Git/GitHub quản lý mã nguồn; GitHub Actions chạy biên dịch và kiểm thử tự động cho phần backend.
>
> Cấu trúc này tách biệt giao diện, các dịch vụ nghiệp vụ, mô-đun nhận diện và tầng dữ liệu, đồng thời cho phép xử lý sự kiện theo thời gian thực.

---

## D. Mục 1.3.4 — đoạn 2 về phương tiện (thay)

> Khi đăng ký, hệ thống yêu cầu ảnh khuôn mặt ở nhiều góc, kiểm tra chất lượng ảnh và kiểm tra người thật (liveness) trước khi lưu vector đặc trưng. Tại cổng, kết quả so khớp được chia thành ba mức theo ngưỡng độ tương đồng: cho phép, chuyển bảo vệ xác minh, hoặc từ chối. Trường hợp người lạ hoặc ảnh nghi giả mạo được ghi nhận, tạo cảnh báo cho nhân viên bảo vệ và có thể kích hoạt còi báo tại cửa. Ngoài ra, hệ thống dùng nhận dạng ký tự quang học (OCR) để đọc thông tin trên căn cước công dân, giúp giảm nhập liệu thủ công khi xác minh hồ sơ cư dân.

Đoạn 3 (AI Agent) thêm một câu cuối:

> Ngoài tra cứu, AI Agent có thể hỗ trợ thực hiện một số thao tác nghiệp vụ theo quyền của người dùng; mọi thao tác làm thay đổi dữ liệu đều hiển thị thẻ xác nhận và chỉ được thực hiện sau khi người dùng đồng ý. Agent cũng trả lời câu hỏi về nội quy tòa nhà dựa trên kho tri thức do Ban quản lý nạp vào, kèm trích dẫn nguồn.

---

## E. Mục 2.2 — đoạn liệt kê dịch vụ (thay đoạn 2 và 3)

> Trong hệ thống của đề tài, các nghiệp vụ được chia thành năm dịch vụ theo ranh giới dữ liệu: **identity-service** quản lý tài khoản, xác thực và phân quyền; **residence-service** quản lý cư dân, căn hộ, hộ gia đình, phương tiện, khách thăm và các dịch vụ cộng đồng; **access-service** xử lý kiểm soát ra vào, điều khiển cửa, cảnh báo an ninh và tuần tra; **billing-service** quản lý loại phí, hóa đơn và thanh toán; **agent-service** hiện thực trợ lý AI. Bên cạnh đó, **ai-service** viết bằng Python đảm nhận các tác vụ thị giác máy tính, và một **API Gateway** là điểm vào duy nhất cho mọi yêu cầu từ bên ngoài.
>
> Nhóm lựa chọn số lượng dịch vụ vừa phải thay vì tách mỗi thực thể thành một dịch vụ, nhằm giữ chi phí vận hành phù hợp với quy mô nhóm. Mỗi dịch vụ sở hữu một lược đồ (schema) riêng trong PostgreSQL với tài khoản cơ sở dữ liệu riêng, nên một dịch vụ không thể đọc hay ghi trực tiếp vào dữ liệu của dịch vụ khác. Khi cần dữ liệu của nhau, các dịch vụ trao đổi qua API hoặc qua sự kiện; ví dụ, access-service duy trì một bản sao chỉ đọc của thông tin khách thăm, được cập nhật từ sự kiện do residence-service phát ra.

---

## F. Mục 2.4 — đoạn cuối (thay)

> Trong đề tài, Kafka được dùng cho các sự kiện như thay đổi hồ sơ cư dân và căn hộ, đăng ký khách thăm, kết quả nhận diện khuôn mặt từ camera, cảnh báo an ninh, tín hiệu khẩn cấp và thay đổi trạng thái hóa đơn. Để tránh mất sự kiện khi một dịch vụ gặp sự cố giữa chừng, nhóm áp dụng mẫu Transactional Outbox: sự kiện được ghi vào một bảng trong cùng giao dịch với dữ liệu nghiệp vụ, sau đó một tiến trình nền đọc bảng này và gửi lên Kafka.

---

## G. Mục 2.5.3 — sửa tiêu đề và đoạn 3

Tiêu đề: **2.5.3. Face Embedding và ArcFace**. Giữ đoạn 1; ở đoạn 2 bỏ các câu về FaceNet hoặc rút còn một câu so sánh. Thay đoạn 3:

> Trong đề tài, nhóm sử dụng mô hình ArcFace đã huấn luyện sẵn trong bộ InsightFace buffalo_l, cho ra vector đặc trưng 512 chiều. Các vector được lưu trong PostgreSQL bằng phần mở rộng pgvector và so khớp theo độ tương đồng Cosine. Ngưỡng quyết định không lấy theo giá trị mặc định mà được chọn bằng cách đo tỷ lệ chấp nhận sai (FAR) và từ chối sai (FRR) trên bộ ảnh thử nghiệm do nhóm thu thập.

---

## H. Mục 2.5.4 — thay toàn bộ (bỏ YOLO)

**2.5.4. Phát hiện khuôn mặt, chống giả mạo và OCR**

> Trước khi trích xuất đặc trưng, hệ thống cần xác định vị trí khuôn mặt trong ảnh. Nhóm sử dụng SCRFD, một mô hình phát hiện khuôn mặt một giai đoạn, trả về hộp giới hạn, điểm tin cậy và năm điểm mốc (hai mắt, mũi, hai khóe miệng). Các điểm mốc được dùng để căn chỉnh khuôn mặt và ước lượng góc quay đầu, từ đó kiểm tra người dùng đã cung cấp đủ ảnh chính diện và ảnh nghiêng khi đăng ký.
>
> Nhận diện khuôn mặt bằng ảnh tĩnh có thể bị đánh lừa bằng ảnh in hoặc màn hình điện thoại. Vì vậy hệ thống bổ sung bước kiểm tra người thật (liveness detection) bằng một mô hình phân loại riêng, cho ra điểm số thể hiện khả năng khuôn mặt trước camera là người thật. Ảnh có điểm thấp hơn ngưỡng bị từ chối và sinh cảnh báo, kể cả khi vector đặc trưng khớp với một cư dân.
>
> Đối với giấy tờ, nhận dạng ký tự quang học (OCR) gồm hai bước: phát hiện các vùng chứa chữ và nhận dạng chuỗi ký tự trong từng vùng. Nhóm dùng PaddleOCR để đọc căn cước công dân, sau đó áp dụng các quy tắc hậu xử lý cho tiếng Việt để tách các trường như số căn cước, họ tên và ngày sinh. Kết quả OCR luôn được hiển thị để người dùng đối chiếu và xác nhận, không được lưu tự động.
>
> Để đánh giá, nhóm sử dụng FAR và FRR cho nhận diện khuôn mặt, tỷ lệ phát hiện đúng ảnh giả cho bước chống giả mạo, và thời gian xử lý trung bình trên mỗi ảnh. Với kiểm soát cổng, ngưỡng được chọn theo hướng ưu tiên giảm chấp nhận sai, các trường hợp không chắc chắn được chuyển cho bảo vệ xác minh.

---

## I. Mục 2.8 — sửa tiêu đề và thay hai đoạn cuối (bỏ Prisma)

Tiêu đề: **2.8. PostgreSQL, pgvector và tầng truy cập dữ liệu**. Giữ đoạn 1 và 2, thay đoạn 3 và 4:

> Tầng truy cập dữ liệu của các dịch vụ được xây dựng bằng JPA với Hibernate. Mỗi bảng được ánh xạ thành một lớp thực thể, các truy vấn thường dùng được khai báo qua Spring Data. Việc dùng ORM giảm thao tác SQL thủ công nhưng không thay thế việc thiết kế lược đồ, tối ưu truy vấn và kiểm tra bảo mật.
>
> Thay đổi cấu trúc cơ sở dữ liệu được quản lý bằng Flyway: mỗi thay đổi là một tệp SQL có đánh số phiên bản, được áp dụng tự động theo thứ tự khi dịch vụ khởi động. Hibernate chỉ được cấu hình để đối chiếu lược đồ, không tự sửa cấu trúc bảng. Mỗi dịch vụ quản lý lược đồ riêng của mình, và thông tin kết nối được cấp qua biến môi trường.
>
> Ngoài dữ liệu quan hệ, PostgreSQL còn lưu vector đặc trưng thông qua phần mở rộng pgvector. Phần mở rộng này bổ sung kiểu dữ liệu vector, các phép đo khoảng cách và chỉ mục tìm kiếm lân cận gần đúng (HNSW). Hệ thống dùng pgvector cho hai mục đích: so khớp khuôn mặt và tìm đoạn văn bản liên quan trong kho tri thức của AI Agent. Nhờ đó không cần vận hành thêm một cơ sở dữ liệu vector chuyên dụng.

---

## J. Mục 2.9 — đoạn 2 (thay)

> Trong hệ thống, MongoDB được dùng cho hai loại dữ liệu có cấu trúc linh hoạt và chủ yếu chỉ ghi thêm. Thứ nhất là nhật ký kiểm toán: API Gateway ghi lại các thao tác làm thay đổi dữ liệu kèm người thực hiện, thời điểm và kết quả. Thứ hai là lịch sử hội thoại của AI Agent, gồm câu hỏi, câu trả lời, các công cụ đã gọi và phản hồi đánh giá của người dùng, phục vụ thống kê và cải thiện chất lượng. Kết quả nhận diện tại cổng và lịch sử ra vào cần liên kết chặt với dữ liệu nghiệp vụ nên được lưu ở PostgreSQL.

---

## K. Mục 2.10 — đoạn 2 và 3 (thay)

> Trong hệ thống, Redis đảm nhận các dữ liệu ngắn hạn cần truy cập nhanh và tự hết hạn. Refresh token được lưu trong Redis để có thể thu hồi tức thì; khi người dùng đăng xuất, mã định danh của access token được đưa vào danh sách chặn với thời gian sống bằng đúng thời hạn còn lại của token. API Gateway dùng Redis để giới hạn tần suất yêu cầu theo thuật toán token bucket, nên nhiều bản chạy của gateway chia sẻ chung một hạn mức. AI Agent lưu các thao tác đang chờ người dùng xác nhận và bộ đếm chống lạm dụng trong Redis.
>
> Redis còn được dùng làm kênh phát tin (publish/subscribe): cảnh báo an ninh, trạng thái cửa và kết quả nhận diện được phát qua Redis rồi đẩy đến trình duyệt bằng WebSocket. Hệ thống không coi Redis là nguồn dữ liệu nghiệp vụ; mọi dữ liệu cần lưu lâu dài đều nằm ở PostgreSQL.

---

## L. Mục 2.11 — sửa tiêu đề và thay đoạn 2 (bỏ Next.js)

Tiêu đề: **2.11. React, TypeScript, Vite và React Native**. Giữ đoạn 1, 3, 4; thay đoạn 2:

> Vite là công cụ xây dựng và máy chủ phát triển cho ứng dụng web hiện đại. Giao diện quản trị của đề tài là ứng dụng một trang (Single Page Application), toàn bộ việc kết xuất diễn ra ở trình duyệt và dữ liệu được lấy qua API, nên nhóm không cần kết xuất phía máy chủ. Việc điều hướng giữa các màn hình do React Router đảm nhận, kèm kiểm tra vai trò để ẩn các trang người dùng không có quyền.
>
> Ứng dụng di động được xây dựng bằng React Native trên nền Expo. Do cùng dùng React và TypeScript, phần định nghĩa kiểu dữ liệu và cách gọi API được tổ chức tương tự giao diện web, giúp giảm công sức phát triển hai nền tảng.

---

## M. Mục 2.12 — thay toàn bộ (bỏ NestJS)

**2.12. Spring Boot và Spring Cloud Gateway**

> Spring Boot là framework phát triển ứng dụng phía máy chủ trên nền tảng Java, cung cấp cấu hình tự động và hệ sinh thái thư viện cho truy cập dữ liệu, bảo mật, nhắn tin và giám sát. Mã nguồn mỗi dịch vụ được tổ chức theo các lớp: controller tiếp nhận yêu cầu HTTP và trả phản hồi, service thực hiện logic nghiệp vụ, repository làm việc với cơ sở dữ liệu.
>
> Spring Cloud Gateway được dùng làm API Gateway, là điểm vào duy nhất của hệ thống. Gateway định tuyến yêu cầu đến dịch vụ tương ứng, xác thực JWT một lần tại biên, kiểm tra quyền theo đường dẫn, giới hạn tần suất và ghi nhật ký kiểm toán. Sau khi xác thực, gateway chuyển định danh và vai trò của người dùng xuống dịch vụ phía sau qua header nội bộ; các header cùng tên do phía client tự gửi đều bị xóa để chống giả mạo.
>
> Các API kiểm tra dữ liệu đầu vào, xử lý ngoại lệ và trả lỗi theo một định dạng thống nhất (RFC 7807). Với các thao tác có thể tạo dữ liệu trùng khi gửi lại, chẳng hạn ghi nhận thanh toán, hệ thống dùng khóa chống xử lý lặp (idempotency key). Lời gọi đến dịch vụ phía sau có giới hạn thời gian chờ và cơ chế ngắt mạch, để một dịch vụ gặp sự cố không kéo theo toàn hệ thống.
>
> Giao tiếp đồng bộ giữa các thành phần dùng HTTP; giao tiếp bất đồng bộ dùng Kafka như trình bày ở mục 2.4. Riêng trợ lý AI được xây dựng bằng Spring AI, cho phép khai báo các công cụ nghiệp vụ dưới dạng phương thức Java để mô hình ngôn ngữ lựa chọn và gọi.

---

## N. Mục 2.14 — đoạn 3 (thay)

> RBAC (Role-Based Access Control) là mô hình phân quyền dựa trên vai trò. Hệ thống có bốn vai trò: quản trị viên, Ban quản lý, nhân viên bảo vệ và cư dân. Mỗi vai trò được gán tập quyền phù hợp với nhiệm vụ. Ví dụ, bảo vệ theo dõi sự kiện ra vào nhưng không xem được dữ liệu tài chính; cư dân không truy cập được nghiệp vụ kiểm soát ra vào. Ngoài vai trò, quản trị viên có thể cấp hoặc thu hồi từng quyền riêng cho một tài khoản khi cần điều chỉnh chi tiết hơn.

Ở đoạn 2, thêm một câu: "Hệ thống ký access token bằng thuật toán RS256; gateway lấy khóa công khai từ dịch vụ xác thực qua JWKS."

Ở đoạn 4, thay câu cuối: "Refresh token là chuỗi ngẫu nhiên lưu trong Redis và được xoay vòng: mỗi lần làm mới, token cũ bị vô hiệu ngay."

---

## O. Mục 2.15 — đoạn 3 (thay)

> Trong đề tài, mã nguồn được chia thành hai kho trên GitHub: một kho cho backend, dịch vụ AI, ứng dụng di động và firmware, một kho cho giao diện web. Mỗi chức năng được phát triển trên một nhánh riêng và hợp nhất qua pull request. GitHub Actions tự động biên dịch và chạy toàn bộ kiểm thử của backend mỗi khi có thay đổi, và chỉ chạy lại cho phần mã nguồn bị ảnh hưởng. Kiểm thử của dịch vụ AI và kiểm tra giao diện hiện được chạy thủ công trên máy phát triển.

---

## P. Mục 1.2 — câu về triển khai và đánh giá (thay)

Trong đoạn 4 mục 1.2 và gạch "Triển khai và đánh giá" mục 1.3.2, thay "triển khai trên môi trường chạy thử (staging)… phiên dùng thử với Ban quản lý" bằng:

> Hệ thống được đóng gói bằng Docker và chạy thử trên một máy chủ đặt trong mạng nội bộ cùng camera và thiết bị cửa. Việc đánh giá dựa trên kiểm thử tự động, bộ kịch bản kiểm thử chức năng đầu-cuối theo từng vai trò, đo độ chính xác nhận diện khuôn mặt và bộ câu hỏi đánh giá AI Agent.

*(Nếu nhóm đã có buổi dùng thử thật với Ban quản lý thì giữ ý đó và bổ sung bằng chứng ở Chương 4.)*

---

## Q. Chương 3 — các chỗ lệch nhỏ

- **UC05, bước 7:** đổi "ALLOWED, ASK_GUARD hoặc DENIED" thành "cho phép, hỏi bảo vệ hoặc từ chối". Thêm vào mô tả sơ lược: "Camera tại cổng cũng có thể tự động gửi khung hình để nhận diện mà không cần thao tác của bảo vệ."
- **UC09, Actor phụ:** đổi "Access Service, Patrol Service" thành "Access Service".
- **UC02:** thêm bước 7–8 vào luồng chính: "7. Chờ kết quả lưu. / 8. Lưu dữ liệu, phát sự kiện thay đổi cho các dịch vụ liên quan và hiển thị thông báo thành công."
- **Tên use case:** dùng một tên duy nhất ở bảng danh sách và phần chi tiết cho UC06, UC08, UC09, UC10.
- **Bảng tác nhân, dòng "AI Service":** bỏ "cung cấp dữ liệu cho trợ lý AI" (trợ lý AI là agent-service, không dùng AI Service); đổi "Dịch vụ bên ngoài" thành "Dịch vụ thị giác máy tính của hệ thống".

## R. Lỗi hình thức

- Lời cảm ơn: "Trong Trong" → "Trong".
- Xóa dòng chỉ có dấu "." sau mục 1.3.1.
- Thống nhất một tên tiếng Anh cho đề tài ở bìa và Abstract.
- Đánh số hình Chương 3 theo dạng "Hình 3.x" như Chương 2.
- Cập nhật tháng trên bìa và ngày ở Lời cảm ơn theo thời điểm nộp.
