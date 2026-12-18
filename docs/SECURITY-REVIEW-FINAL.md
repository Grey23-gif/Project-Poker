# Rà soát bảo mật · Phase 7F

| Mức | Phát hiện | Xử lý và trạng thái |
|---|---|---|
| CRITICAL/HIGH | OSV ánh xạ advisory vào Tomcat 10.1.55, Jackson 2.21.4 và pgJDBC 42.7.11 trong JAR runtime | Đã vá Tomcat 10.1.62, Jackson BOM 2.21.9 và PostgreSQL JDBC 42.7.15. Scan lại không còn trả advisory cho các bản này. Maven đạt 51/51 |
| MEDIUM | log4j-api 2.24.3 và commons-lang3 3.17.0 ở runtime, commons-compress 1.24.0 ở test | Đã vá lần lượt 2.25.5, 3.18.0, 1.28.0. Scan lại không còn finding trên ba package |
| CRITICAL theo database advisory | Spring MVC 6.2.19, GHSA-j9f9-w8pj-32f8 và GHSA-pc63-qcmh-9cmg | Vẫn xuất hiện khi quét artifact. Code hiện tại dùng REST JSON/CSV, không khai báo SSE với view fragments hoặc XsltView. Không tìm thấy đường thực thi đòi hỏi bởi hai advisory. Trước deploy cần quyết định bản Spring được hỗ trợ hoặc chấp thuận kết quả đánh giá khả năng ảnh hưởng. Rà soát lại nếu bổ sung view rendering |
| LOW | Thiếu Web Locks từng làm sessionLock ném TypeError | Đã trả thông báo tiếng Việt trước thao tác cookie. Kiểm thử Chrome mô phỏng thiếu API và đếm số lần gửi login. Không hạ bảo vệ rotation |
| INFORMATIONAL | Reverse proxy và hạn mức đăng nhập phân tán | Hạ tầng đích cần xác minh IP client đáng tin và throttle nhiều instance. Trình duyệt dùng access token trong memory, cookie refresh Secure/HttpOnly/SameSite và CSRF |

Nguồn về điều kiện ảnh hưởng Spring MVC: [CVE-2026-47890](https://spring.io/security/cve-2026-47890), [CVE-2026-47884](https://spring.io/security/cve-2026-47884).

**Phạm vi quét.** npm audit kiểm tra cả prod/dev trên lockfile baseline và trả 0 advisory. OSV baseline kiểm tra 136 tọa độ Maven từ classpath kiểm thử. Sau vá, scripts/audit-classpath.py đối chiếu cả JAR đã đóng gói và helper Spring Boot, tổng 140 tọa độ, 88 JAR đóng gói, còn đúng hai advisory Spring MVC. Công cụ này gửi tên package và version công khai. OSV và npm audit không đánh giá CVE của hệ điều hành base image.

**Authentication và authorization.** AccessTokens ràng buộc HS256, issuer, audience, token_use và expiry. Revocation, rotation/reuse, logout-all, password change, khóa tài khoản và last admin có kiểm thử ở Maven và Chrome. API có kiểm tra quyền sở hữu ở server; Spring Security giới hạn path và method security kiểm tra quyền. Các suite core, POS, tournament, reports có request thực với tài khoản khác quyền. API client hủy query, chặn replay khi generation thay đổi và xóa cache khi kết thúc phiên. Khi quyền đổi, cache core và reports của user bị loại.

**Dữ liệu và trình duyệt.** Truy vấn JDBC dùng tham số, sort/groupBy qua danh sách cho phép; giới hạn page và export áp dụng ở Backend. CSV kiểm tra BOM, quoting, formula, giới hạn và tên tệp. Jackson từ chối field ngoài DTO. Rà soát đường render trực tiếp trong src không thấy dangerouslySetInnerHTML. CORS chỉ cho phép origin cấu hình. Kiểm thử prod loopback giữ Secure cookies; TLS và cookie trên domain thực thuộc Phase 8.

**Secrets.** Kiểm tra mẫu private key, access-key AWS, GitHub token và live key trên 56 blob index kho cha, 255 blob index Frontend, src, docs, dist và BOOT-INF/classes cho kết quả 0 khớp. Chỉ thấy .env.example tại các thư mục chạy app. Dockerfile dùng build riêng và copy JAR vào runtime, Compose cấp secret tại runtime. Mẫu nhận diện không chứng minh mọi chuỗi ngẫu nhiên đều an toàn. Không công bố token, cookie, mật khẩu hay nội dung log chứa dữ liệu QA.

Image QA prod được kiểm tra qua docker image inspect và docker history với ba credential QA sinh tại runtime. Đọc 230 resource ứng dụng từ chính JAR trong container chỉ đọc; không khớp mẫu private key, provider token hoặc JWT. Xác nhận JAR trong image chứa Tomcat 10.1.62 và Jackson Databind 2.21.9. Dockerfile, Compose, hai env.example và log 7F được kiểm tra cùng bộ mẫu.

Trên lockfile cuối, npm audit báo 0 critical/high/moderate/low, tổng 225 dependency theo metadata của npm. Hai advisory Spring MVC tiếp tục được ghi nhận khi đánh giá release.

**LOW · Máy trạm dùng chung.** Một checkout chưa rõ kết quả giữ method, amountReceived nếu trả tiền mặt, và idempotency key theo user/order/action trong localStorage. Nhập kho giữ productId, quantity, reason và key trong sessionStorage của tab để retry. Cache React Query bị xóa khi logout; các ý định retry vẫn cần được bảo vệ bằng chính sách máy trạm. Backend kiểm quyền và đối soát kết quả thật khi phục hồi.
