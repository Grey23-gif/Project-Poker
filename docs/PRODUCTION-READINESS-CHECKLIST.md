# Điều kiện nghiệm thu trước triển khai

Mọi hạng mục cloud bên dưới mới ở mức thiết kế. Bằng chứng local dùng Chrome, Vite preview, Spring profile prod và PostgreSQL Compose.

| Hạng mục | Bằng chứng cần có trong Phase 8 |
|---|---|
| Cloudflare, DNS, domain, TLS | Deep link trả SPA; asset hash cache dài; index revalidate; chứng chỉ hợp lệ; kiểm tra đổi phiên bản khi tab cũ còn mở |
| Origin và cookie | Chốt same-origin proxy hoặc domain API; kiểm tra CORS chính xác, CSRF, Secure/HttpOnly/SameSite, logout và refresh trên domain thật |
| Cloud Run và reverse proxy | Xác định proxy đáng tin; kiểm tra địa chỉ client mà LoginThrottle nhận. Đo throttle nhiều instance và giới hạn scale |
| Cloud Run concurrency và Hikari | Chọn số instance tối đa × pool mỗi instance trong ngân sách kết nối PostgreSQL, giữ chỗ cho migration và quản trị; benchmark tải nghiệp vụ |
| Managed PostgreSQL, Flyway | Một tác nhân chịu trách nhiệm migrate; kiểm tra validate, quyền DB tối thiểu, bảo toàn lịch sử; diễn tập thay đổi tương thích ngược |
| Secret management | JWT, DB, bootstrap cấp từ secret manager, tắt bootstrap sau provisioning, kiểm tra rotation và revocation |
| Backup, restore | Chốt RPO/RTO; khôi phục vào DB độc lập rồi đối soát hóa đơn, tồn kho, ledger và migration |
| CI/CD và rollback | Chạy Maven, npm ci, build, lint, unit, E2E và scan; lưu image digest; diễn tập rollback app và tương thích schema |
| Logging, monitoring, health | Request ID, lọc dữ liệu cá nhân, thời hạn log, cảnh báo lỗi/latency/pool, health check; cấm Swagger và endpoint quản trị công khai |
| Chi phí | Chọn vùng, giới hạn instance, DB/storage, log retention, budget alerts; ước tính với lưu lượng thực |

Spring đọc DB_POOL_SIZE từ environment của tiến trình. Compose hiện dùng mặc định 10; dự kiến cấu hình biến trực tiếp cho service Cloud Run sau khi tính ngân sách kết nối. LoginThrottle dùng PostgreSQL chung; cần đo ảnh hưởng khi nhiều client đi qua cùng địa chỉ reverse proxy. Xem thêm hai advisory Spring MVC còn được scanner nhận diện trong SECURITY-REVIEW-FINAL.md.
