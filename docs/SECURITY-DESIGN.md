# Thiết kế bảo mật Phase 2

Spring Security Resource Server dùng Nimbus để kiểm tra JWT HS256, issuer, audience, token_use=access, subject và sid dạng UUID, iat và exp. Mỗi access chứa jti, không mang hồ sơ hoặc quyền. TTL mặc định 15 phút. Khóa Base64 tối thiểu 32 byte ngẫu nhiên, cung cấp qua JWT_SECRET, dùng chung giữa instance trong cùng môi trường, tách riêng dev/prod. Thay khóa hiện làm mất hiệu lực tất cả JWT đang lưu. Nếu triển khai xoay khóa không gián đoạn, cần bổ sung key ring và kid trước rollout. [Spring Security JWT](https://docs.spring.io/spring-security/reference/6.5/servlet/oauth2/resource-server/jwt.html)

Mỗi lần login tạo một family với hạn tuyệt đối 7 ngày. Refresh có 256 bit entropy từ SecureRandom, chỉ lưu SHA-256 digest. Khóa row user đồng bộ login, rotation, revoke, lock và đổi mật khẩu. Unique index giới hạn một refresh chưa dùng mỗi family. Reuse còn trong family live thu hồi ngay cả access đã cấp. Database là nguồn trạng thái chung giữa các instance.

BCrypt cost 12. Mật khẩu mới có ít nhất 12 ký tự Unicode và tối đa 72 byte UTF-8; cho phép khoảng trắng trong passphrase. Mật khẩu cũ được kiểm trước khi đổi. Hash, refresh, bearer, cookie, CSRF và mật khẩu không đưa vào response hồ sơ hoặc audit. TLS bắt buộc ở biên production. Không bật HTTP body/header logging của reverse proxy cho đường dẫn auth.

### Cookie, CORS và CSRF

Production dùng cookie HttpOnly, Secure, host-only, Path=/ và prefix __Host-. Cả refresh và CSRF cookie dùng SameSite=Lax mặc định. GET /api/v1/auth/csrf trả masked token, POST login/refresh/logout cần cookie và header X-XSRF-TOKEN. Các lệnh chỉ nhận Bearer không dùng cookie để xác thực. Credentialed CORS chỉ chấp nhận danh sách origin tường minh. CORS kiểm soát trình duyệt và không thay thế xác thực. [Spring Security CSRF](https://docs.spring.io/spring-security/reference/6.5/servlet/exploits/csrf.html)

Ưu tiên reverse proxy cùng origin hoặc hai subdomain HTTPS cùng site, ví dụ cafe.example.vn và api.example.vn. Với hai origin dùng credentials include, CORS_ORIGINS phải khớp cả scheme và port; JavaScript đọc token CSRF từ body. Nếu Cloudflare Pages và Cloud Run dùng hai site mặc định khác nhau, cần SameSite=None + Secure và browser có thể chặn third-party cookie. Đưa chúng về domain cùng site trước khi tích hợp production.

### Throttling và audit

Hai bucket cố định 10 phút trên PostgreSQL. Tối đa 10 lần login mỗi username chuẩn hóa và 120 lần mỗi địa chỉ kết nối trực tiếp, kể cả login đúng. Upsert nguyên tử, chỉ lưu hash tên bucket; fail-closed khi database hỏng. Dọn theo batch những bucket hết hạn khi có traffic. Ứng dụng bỏ qua forwarded headers. Sau proxy nhiều người có thể dùng chung bucket peer; xác nhận ngưỡng khi thử tải, bổ sung bảo vệ biên và quy tắc proxy tin cậy trước rollout.

audit_logs ghi sự kiện, actor/target, thời gian, request ID và result. Login lỗi không lưu username nhập vào, tránh lộ tài khoản. Login bị từ chối, sai mật khẩu cũ và reuse được commit cùng quyết định từ chối bằng chính sách rollback riêng cho lỗi xác thực. Các thay đổi thành công và audit cùng transaction. Row roles.ADMIN làm khóa chung cho bootstrap và thao tác Admin, tránh race khi đếm Admin cuối.

Bootstrap tắt mặc định. Khi bật, instance lấy khóa, kiểm tra đã có ADMIN (kể cả khóa) và chỉ băm/insert nếu chưa có. Khởi động lại không thay hash. Sau bootstrap, tắt flag và thu hồi secret khởi tạo khỏi cấu hình. Chỉ bootstrap trên database được chỉ định cho đúng môi trường.


## Phase 7A

Client Phase 7A dùng Web Locks cho refresh cookie dùng chung, Access JWT trong memory và BroadcastChannel cho logout. Xem FRONTEND-AUTHENTICATION.md và PHASE-7-TEST-REPORT.md.
