# Báo cáo kiểm thử bảo mật Phase 2

Ngày chạy 26/11/2026, Windows, JDK 21.0.7, Maven Wrapper 3.9.9, PostgreSQL 17 qua Testcontainers. Lệnh cuối cùng `.\mvnw.cmd clean verify` trả BUILD SUCCESS và tạo target/pokercafe-0.1.0.jar.

| Bộ kiểm thử | Đạt | Lỗi | Bỏ qua | Phạm vi |
|---|---:|---:|---:|---|
| FoundationTest | 4 | 0 | 0 | Context, PostgreSQL, V1–V6, ràng buộc nghiệp vụ Phase 1, health, Swagger và deny-by-default |
| ExceptionHandlerTest | 2 | 0 | 0 | Validation và lỗi resource |
| AuthIntegrationTest | 15 | 0 | 0 | JWT, BCrypt, sessions, phân quyền, audit, bootstrap và cookie |
| Tổng | 21 | 0 | 0 | Báo cáo Maven nằm trong Backend/target/surefire-reports |

### Các tình huống đã chạy

- Login đúng, sai mật khẩu, username lạ hoặc bị khóa. Bootstrap lại giữ nguyên hash. Passphrase quá 72 byte bị từ chối. DTO không chấp nhận thêm role vào login.
- JWT hết hạn, sai issuer/audience, sai chữ ký, thay đổi chữ ký hoặc sai token_use đều nhận 401. Ba role truy cập me theo subject. CASHIER và PLAYER bị từ chối tại endpoint quản trị.
- Refresh một lần cấp cookie mới. Gửi lại cookie cũ thu hồi cả family. Hai thread dùng CyclicBarrier gửi hai yêu cầu thật qua Spring MVC với cùng digest trên PostgreSQL. Kết quả là một 200, một 401, hai bản ghi token và access token trong family bị thu hồi.
- Kiểm tra refresh hết hạn, logout một phiên, logout mọi phiên, đổi/reset mật khẩu, khóa/mở tài khoản, thay đổi quyền có hiệu lực trên access đang dùng, đổi role và bảo vệ Admin hoạt động cuối cùng.
- Kiểm tra HttpOnly/Secure/SameSite, CORS credentialed cho origin hợp lệ, chặn origin lạ/thiếu CSRF, và phản hồi 429 khi vượt giới hạn tài khoản. Audit lưu cả login thất bại và reuse. Kiểm tra request ID, actor, target, result cho logout-all.

### HTTP và Docker Compose

Chạy image qua Compose trong project và volume thử riêng. Cả app và db đều healthy ở dev và prod. Dùng HTTP client có cookie jar trên loopback, đăng nhập bằng password bootstrap, đọc me và roles đều 200, refresh 200, logout 204, dùng lại access sau logout nhận 401. Admin vẫn đăng nhập bằng mật khẩu cũ sau khi đổi giá trị secret bootstrap và tạo lại app trên cùng database. Health trả 200. OpenAPI dev trả 200; Swagger UI và OpenAPI prod đều trả 403. Đã thu hồi container, network, volume và image app thử.

Lần kiểm đầu phát hiện Bearer GET xóa CSRF cookie. Sau khi sửa, test hồi quy kiểm tra giữ CSRF cookie của phiên sau login qua GET /me và dùng tiếp để refresh. Đã chạy lại cả clean verify và kiểm tra HTTP.

### Giới hạn kiểm chứng

Test đồng thời dùng hai request trên một tiến trình với PostgreSQL thật; chưa thử tải nhiều instance Cloud Run. Smoke test prod dùng HTTP loopback với client chuyển cookie tường minh, chưa kiểm hành vi third-party cookie của trình duyệt trên domain triển khai thật. Không có triển khai cloud. Khi tích hợp frontend cần kiểm tra chính sách trình duyệt, TLS, origin và đồng bộ refresh nhiều tab.
