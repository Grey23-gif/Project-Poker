# Phase 8A — kết quả kiểm chứng 28/11/2026

Đã hoàn tất chuẩn bị và kiểm chứng local. Chưa tạo tài nguyên hoặc triển khai cloud. Khả năng đáp ứng tải/ngân sách còn các giới hạn trong LOAD-TEST-REPORT.md và CLOUD-COST-ESTIMATION.md; kết quả 8A không phải phê duyệt release.

| Bộ kiểm thử mới chạy trên source sau UAT và nâng cấp | Passed | Failed | Skipped |
|---|---:|---:|---:|
| Maven Wrapper clean verify, PostgreSQL 17 Testcontainers | 55 | 0 | 0 |
| Frontend unit | 7 | 0 | 0 |
| Pages proxy protocol | 2 | 0 | 0 |
| Chrome auth/core | 9 | 0 | 0 |
| Chrome POS | 4 | 0 | 0 |
| Chrome tournament/points/UAT | 5 | 0 | 0 |
| Chrome reports/dashboard | 8 | 0 | 0 |
| Tổng regression tự động | **90** | **0** | **0** |

Typecheck ứng dụng và Function, production build và Oxlint --deny-warnings đạt. Không dùng kết quả 82/82 cũ thay cho lượt này. Các bài Chrome giải đấu bao gồm phân ghế/tranh chấp/chuyển bàn, kéo thả PointerEvents trên desktop và touch mô phỏng, Loại/Re-buy, hủy đăng ký mềm và thống kê. Touch mô phỏng không thay cho nghiệm thu thiết bị cảm ứng thật.

## Production simulation riêng

Image pj-poker:phase8, prod profile, HTTPS localhost:15200, PostgreSQL riêng, hai instance 1 CPU/1 GiB. Gateway sử dụng chính Function chuẩn bị cho Pages, chọn luân phiên hai origin (54 request mỗi origin trong smoke đầu).

- Hai origin chặn API không ký; health công khai không lộ chi tiết. Swagger/OpenAPI/Actuator nhạy cảm không truy cập trực tiếp được.
- CSRF thiếu bị 403; đăng nhập HTTPS nhận refresh cookie Secure/HttpOnly/SameSite Lax với tiền tố __Host.
- Retry nhập kho và checkout chỉ có một hiệu ứng ledger/payment; SQL đối chiếu tồn kho 8 và một payment.
- Tranh ghế giữa hai instance cho 201/409; duyệt điểm đồng thời tạo đúng một ledger, số dư 12.34.
- CSV qua proxy giữ BOM và Content-Disposition.
- Restart một Backend giữ clock RUNNING, version và thời gian trôi đúng.
- Chrome đăng nhập bằng production dist; /accounts, /pos, /tours, /reports, /profile và reload/deep link hoạt động.
- Kiểm tra riêng throttle chung PostgreSQL: 10 lần 401, lần 11 là 429, request đi qua cả hai instance. IP do gateway sở hữu, không tin header từ client.
- Restore QA khởi chạy thành công với runtime login không sở hữu schema và migration login riêng. Runtime bị chặn DDL, đọc Flyway history và sửa inventory ledger; Flyway validate vẫn thành công với identity migration.

Các nhóm smoke/role/restore là kiểm chứng bổ sung, không cộng số assertion vào 90 bài regression.

## Security scan

OSV gate cuối: 160 coordinates, 103 runtime JARs, 0 finding. npm audit: 0 vulnerability. Trivy 0.76.2 cho image: 0 HIGH, 0 CRITICAL; 106 MEDIUM và 27 LOW trên Ubuntu 22.04. Gate HIGH/CRITICAL thực sự trả exit code 0; không dùng ignorefile hoặc chấp thuận exception. Còn cảnh báo cấp thấp hơn cần theo dõi/vá base image khi có bản sửa. Lượt tải Java DB đầu bị timeout; lượt cached tăng timeout đã hoàn tất, không đánh dấu lượt lỗi là pass.

## Phạm vi source/config

Nâng cấp đồng bộ pom và các import Jackson/MockMvc/Testcontainers; thêm ProxyAuthenticationFilter/ProxyAuthenticationTest. Bổ sung cấu hình prod/Flyway identity, env template, JVM container limits, Pages Function và static headers/routes, Cloud Run template, database grants, hai workflow, simulator và scripts benchmark/restore. Không đổi UI, endpoint, nghiệp vụ, V1–V12 hoặc dữ liệu demo. Hiện có **127 API, 27 bảng nghiệp vụ, 12 migration**; migration tiếp theo V13.

Bằng chứng thô được giữ ở Backend/.local/phase8: maven-final.log, chrome-regression.log, osv-final.json, npm-audit.json, container-scan.json, trivy-gate.log và thư mục pj8qa4b80a9f8. Thư mục này bị Git ignore và chứa secret QA; không upload nguyên thư mục làm CI artifact. Simulator dùng certificate tự ký riêng, không cài trust lên máy.

Managed TLS/direct/session pooling, domain thật, IAM/WIF, Functions CPU quota, actual Cloud Run startup/queueing và chi phí chỉ được xác minh khi có ủy quyền Phase 8C.
