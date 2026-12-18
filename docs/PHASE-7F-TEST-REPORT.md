# Kết quả kiểm thử Phase 7F · 27/11/2026

| Bộ kiểm thử trên bản cuối | Đạt | Lỗi | Bỏ qua |
|---|---:|---:|---:|
| Maven Wrapper clean verify, PostgreSQL 17 Testcontainers | 51 | 0 | 0 |
| Node unit | 7 | 0 | 0 |
| Chrome auth/core | 9 | 0 | 0 |
| Chrome POS | 4 | 0 | 0 |
| Chrome tournament/points | 3 | 0 | 0 |
| Chrome reports/dashboard | 8 | 0 | 0 |
| Tổng | 82 | 0 | 0 |

Chrome gồm 23 bài cũ và một bài mới kiểm tra thiếu Web Locks. Bốn suite trong verify-phase7.ps1 hoàn thành trong một lượt all. TypeScript, Oxlint (0 warning), production build và npm ci trong thư mục trống đều đạt. Bản build sạch và bản dùng cho QA có SHA-256 khớp trên 39 tệp.

### Đối soát luồng nghiệp vụ

| Kịch bản | Bằng chứng đã chạy |
|---|---|
| A · Phiên đăng nhập | Đăng nhập, refresh song song, nhiều tab, thay mật khẩu, khóa tài khoản, thu hồi quyền, logout một/mọi thiết bị. Thiếu Web Locks hiển thị lỗi trước khi gửi login |
| B · Cafe | Tạo sản phẩm, nhập kho, mở ca, giỏ, CASH, BANK_TRANSFER chờ xác nhận thủ công, hóa đơn, tồn kho, đóng ca. Hai đơn đầu gross 200.000, giảm 15.000, net 185.000 VND, AOV 92.500, cash 135.000, bank 50.000 |
| C · Giải và điểm | Template/snapshot, session, đăng ký/check-in, pause/resume, update đồng thời, restart, loại người chơi, hoàn tất giải và yêu cầu thưởng. Hai thiết bị ghi nhận lệch đồng hồ 0 giây ở điểm đo. Ledger và balance cùng 12,34 điểm |
| D · Lỗi mạng | Mất response sau commit, retry cùng key, mất kết nối/backend restart, timeout báo cáo, kết quả đến sai thứ tự, stale clock version, tranh chấp approve và logout nhiều tab trong khi truy vấn. Kiểm tra rollback và số giao dịch trong PostgreSQL |
| E · Báo cáo | Đối soát kỳ/ngày Việt Nam, tập rỗng, 4 CSV, BOM/escape, kiểm tra quyền, export kho trên 100 dòng và từ chối vượt 10.000 |
| F · Liên module | Checkout cập nhật kho; chuyển khoản xác nhận và đóng ca cập nhật báo cáo trên thiết bị khác. Đếm két 635.000 VND. Sau checkout CASH tiếp theo dashboard/báo cáo cùng trả 260.000 VND, 4 đơn; số dư, ledger, leaderboard và dashboard hội viên đọc dữ liệu server |

### Hợp đồng, dữ liệu và runtime

Swagger dev được đọc trực tiếp. So khớp toàn bộ method/path với 127 dòng matrix, gồm 123 tích hợp UI và 4 phân ghế kiểm thử trực tiếp. PostgreSQL trong prod QA có 11 Flyway migration thành công và 27 bảng nghiệp vụ. EXPLAIN cho tám đường đọc nằm trong PERFORMANCE-OPTIMIZATION-REPORT.md.

Compose dev/prod và PostgreSQL đạt health check. Trong prod, /v3/api-docs, /swagger-ui/index.html và /actuator/env đều trả 403. Trình duyệt sử dụng Vite preview, secure cookie, deep link và refresh. Artifacts cục bộ ở Backend/.local/7f-visual; Maven ở 7f-final-maven.log, Chrome ở 7f-e2e.log. Runner chỉ dừng container/mạng của project QA vừa tạo và giữ volume.

### Lượt chưa đạt và giới hạn

Lần Maven đầu trong sandbox không kết nối được Docker. Lượt có quyền truy cập Docker đã chạy đầy đủ. Lượt Chrome baseline dừng ở tournament sau 3 lỗi 401, nên reports chưa chạy trong lượt đó. Lượt hồi quy trung gian có 1 lỗi chờ chuyển tới portal trong giai đoạn sửa cấu hình Vite. Bộ chụp ảnh ban đầu gặp 403 do origin QA và lỗi Performance API do giả lập thời gian. Đã sửa harness và chạy lại từ DB riêng. Các lượt lỗi này không tính vào bảng kết quả cuối.

Chưa thực hiện benchmark tải production, kiểm thử cloud đa instance, TLS trên domain thật hoặc đánh giá WCAG toàn diện. Quyết định còn lại để phát hành ở PRODUCTION-READINESS-CHECKLIST.md và SECURITY-REVIEW-FINAL.md.
