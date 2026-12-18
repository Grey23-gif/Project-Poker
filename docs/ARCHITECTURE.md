# Kiến trúc backend PJ-Poker

Một ứng dụng Spring MVC, một PostgreSQL và một đơn vị triển khai. Backend chạy bằng Java 21. Spring Boot 3.5.16 quản lý Hibernate, JDBC, Flyway, Spring Security, Mockito, JUnit Jupiter và Testcontainers qua BOM. Springdoc 2.8.17 thuộc dòng tương thích với Boot 3.5. [Yêu cầu hệ thống](https://docs.spring.io/spring-boot/3.5/system-requirements.html) · [Ma trận springdoc](https://springdoc.org/#what-is-the-compatibility-matrix-of-springdoc-openapi-with-spring-boot)

## Phạm vi module

- `com.pokercafe.common` định nghĩa lỗi HTTP, lỗi nghiệp vụ và correlation ID. `security` quản lý chính sách truy cập và CORS. `permission.Role` ánh xạ danh mục vai trò để Hibernate xác minh kiểu cột khi khởi động.
- `Application` khởi động ứng dụng. Các profile ở resources chứa cấu hình triển khai. Flyway sở hữu DDL. Bảng chưa có entity được kiểm tra bằng migration và integration test.
- Các gói auth, user, player, product, inventory, table, pos, payment, shift, tournament, point, report, audit sẽ xuất hiện khi có use case. Controller nhận DTO và xác thực đầu vào. Service sở hữu giao dịch, kiểm tra quyền và trạng thái. Repository truy cập dữ liệu trong cùng module. Chỉ thêm mapper khi DTO và entity có cấu trúc khác nhau.
- Checkout phối hợp POS, tồn kho và thanh toán trong cùng transaction. Duyệt TOP phối hợp phiên giải, hội viên, sổ điểm và audit. Báo cáo dùng truy vấn chỉ đọc với DTO tổng hợp.

Frontend hiện hoạt động độc lập. Luồng hiện tại đi từ React qua Zustand tới localStorage hoặc IndexedDB. Trong Phase 2, backend sẽ lấy danh tính từ security context, xử lý lệnh và trả snapshot đã commit. Lựa chọn phiên để hiển thị, chế độ TV, theme và giỏ hàng chưa thanh toán vẫn là trạng thái của thiết bị.
