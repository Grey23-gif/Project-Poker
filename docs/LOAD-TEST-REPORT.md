# Load test local — 28/11/2026

Đã đo, không kết luận mọi kịch bản đạt yêu cầu release. Có một kịch bản authentication thất bại ở 50 đăng nhập đồng thời. Các bài regression chức năng vẫn 90/90 đạt; không gộp lỗi tải vào báo cáo pass của regression.

## Phương pháp

Image pj-poker:phase8, prod, Java 21, Docker NanoCpus=1.000.000.000, memory=1.073.741.824 bytes, cgroup cpu.max=100000/100000. Hikari 5, acquisition timeout 10 giây. HTTPS gateway chạy Function thực, chế độ một upstream app:18099; counter app2 bằng 0 trong benchmark. Đây là tải Docker, chưa có hàng đợi/admission của Cloud Run concurrency=20. Máy Docker Desktop dùng chung với các container khác nên kết quả không phải benchmark phần cứng độc lập.

Database tải có lịch sử 36 kỳ, khoảng 43.200 hóa đơn/108.000 entry. Mỗi mức concurrency chạy 30 giây cùng phần workflow đầu: catalog/kho/bàn/clock/dashboard/reports, receipt, CASH checkout + replay cùng key, gán/chuyển/giải phóng ghế, Buy-in/Loại/Re-entry, cashier gửi điểm và admin duyệt. Client thật tạo request HTTPS; không mock repository. Workload closed-loop không có think time, nhiều thao tác hơn nhịp sử dụng bình thường. Dùng một admin và một cashier cho API nghiệp vụ, mỗi người dùng ảo có hội viên riêng; authentication được đo bằng các tài khoản PLAYER riêng, BCrypt 12 thật.

## Nghiệp vụ, latency ms

| Người dùng | Request | p50 | p95 | p99 | req/s | Lỗi ngoài dự kiến | 409 dự kiến |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 5 | 316 | 208,21 | 1.878,31 | 2.347,09 | 10,28 | 0 | 2 |
| 10 | 683 | 215,44 | 2.026,75 | 2.390,85 | 21,98 | 0 | 8 |
| 20 | 805 | 420,84 | 3.173,63 | 4.753,86 | 25,22 | 0 | 17 |
| 50 | 784 | 1.113,50 | 7.567,41 | 12.506,20 | 24,48 | 0 | 67 |

Các 409 là tranh chấp ghế/giới hạn 27 người còn trong giải và được tách khỏi lỗi hạ tầng. Không tuyên bố chúng là HTTP 2xx. Các request tạo fixture phiên và authentication không nằm trong latency nghiệp vụ của bảng.

## Authentication

| Đồng thời | p50 ms | p95 ms | p99 ms | Kết quả |
|---:|---:|---:|---:|---|
| 5 | 2.513 | 3.857 | 3.857 | 5/5 HTTP 200 |
| 10 | 3.005 | 5.148 | 5.148 | 10/10 HTTP 200 |
| 20 | 4.381 | 8.993 | 9.601 | 20/20 HTTP 200 |
| 50 | 10.268 | 11.798 | 12.446 | 28 HTTP 200, **22 HTTP 500 (44%)** |

Đợt 50 ban đầu bị fail-fast; sau đó đo lại toàn bộ 50 response bằng benchmark-auth-burst.mjs, lưu authentication-50.json. Kịch bản nghiệp vụ 50/polling được chạy tiếp độc lập; không đổi kết quả lỗi authentication thành pass. Thời gian đợt 50 login 12,88 giây, throughput 3,88 req/s; percentile gồm cả response lỗi nên không phải percentile của 50 login thành công.

Log cho thấy CannotCreateTransactionException/Hikari không lấy được connection sau 10 giây; pool đạt active 5 và waiting 45. Transaction login giữ tài nguyên trong lúc kiểm tra BCrypt dưới 1 CPU. Không tự hạ BCrypt, đổi kiến trúc auth, tăng pool vượt kế hoạch hoặc kéo timeout để che kết quả. Cần kiểm chứng admission concurrency 20 và hàng đợi Cloud Run; nếu 50-login burst là yêu cầu release thì phải sửa có kiểm thử cơ chế admission/overload hoặc thu hẹp transaction, rồi chạy lại regression và benchmark. UI hiện timeout 15 giây nên còn phải đánh giá hàng đợi đầu cuối.

## Tài nguyên

- Startup app bị giới hạn 1 CPU: Spring ghi **64,82 giây**, process chạy **71,14 giây** khi ready. Restore app với runtime/migration login riêng đạt Docker healthy sau **73,75 giây**. Tổng khởi tạo stack hai instance tuần tự là 162,50 giây. Không gọi đây là cold start Cloud Run; startup CPU boost chưa đo trên cloud.
- Sau tải, memory.current idle mẫu cuối **391,59 MiB**, RSS **386,12 MiB**; peak cgroup **394,71 MiB**, peak RSS mẫu **387,54 MiB**, chưa OOM.
- Heap max **595,5 MiB**, heap used peak **86,35 MiB**, mẫu idle cuối **65,85 MiB**. JMX ghi 25 GC tăng thêm, tổng CollectionTime tăng **4.763 ms** qua hai đoạn quan sát; không phải tổng stop-the-world pause.
- CPU cgroup trung bình **27,83%** trên cửa sổ gồm load và polling/idle, peak mẫu khoảng **101,38%** do lấy mẫu/ranh giới quota. Quota kernel đã xác minh 1 CPU. Docker stats tức thời báo peak 130,74%; không dùng giá trị đó như CPU bền vững hoặc công suất >1 CPU.
- Hikari active tối đa 5, waiting tối đa 45 trong login burst. Polling idle không ghi nhận chờ pool. Pool wait timeout thực tế 10 giây qua lỗi ứng dụng; chưa có histogram connection-acquisition riêng.

JMX đọc bằng JDK sidecar cùng PID/network và volume /tmp chẩn đoán, đúng UID/GID, không mở cổng quản trị public. GC log/NMT chỉ cấu hình trên QA. Evidence runtime-summary.json, jvm*.jsonl, native.jsonl, container-stats.jsonl.

## Clock polling

Mỗi kịch bản chạy lịch cố định trong 21 giây (request đầu ở t=0). SQL đo qua pg_stat_statements trên QA riêng; query thống kê bị loại khỏi đếm. Mỗi request có đúng **1 SELECT clock** và **1 SELECT xác minh user/session**; clock GET không UPDATE DB. Payload JSON khoảng **552 bytes**, không gồm header/TLS/DB protocol.

| Interval s | Thiết bị | Request quan sát | p50 ms | p95 ms | p99 ms | Lỗi |
|---:|---:|---:|---:|---:|---:|---:|
| 4 | 1 | 6 | 30,2 | 108,8 | 108,8 | 0 |
| 4 | 3 | 18 | 17,4 | 165,9 | 165,9 | 0 |
| 4 | 5 | 30 | 17,6 | 54,6 | 59,7 | 0 |
| 4 | 10 | 60 | 32,4 | 46,5 | 50,4 | 0 |
| 5 | 1 | 5 | 11,5 | 138,6 | 138,6 | 0 |
| 5 | 3 | 15 | 15,0 | 19,8 | 19,8 | 0 |
| 5 | 5 | 25 | 21,6 | 36,3 | 37,4 | 0 |
| 5 | 10 | 50 | 36,2 | 125,8 | 145,6 | 0 |
| 10 | 1 | 3 | 21,7 | 22,9 | 22,9 | 0 |
| 10 | 3 | 9 | 29,7 | 52,6 | 52,6 | 0 |
| 10 | 5 | 15 | 44,2 | 57,7 | 57,7 | 0 |
| 10 | 10 | 30 | 78,7 | 150,8 | 151,0 | 0 |

Với mẫu nhỏ và batch đồng bộ, một số percentile trùng giá trị lớn nhất; không suy ra tail-latency production từ vài chục request. Clock-only request/giờ = devices × 3600/interval. Toàn UI có các query nền khác; CLOUD-COST-ESTIMATION.md tính riêng.

## Đối soát PostgreSQL sau tải

43.286 orders, 43.286 payments. Không sai subtotal/payment, không lệch tồn kho/ledger hoặc balance/point ledger, không trùng ghế hay hội viên đang chiếm ghế. Các mutation retry không nhân đôi tác dụng. Database capacity cuối dùng cohort mới với cả kiểm tra không chồng lấn ghế lịch sử đạt 0. Không dùng HTTP 200 đơn thuần để kết luận dữ liệu đúng.

Tái lập: verify-production.ps1 -KeepRunning; benchmark-capacity.ps1 trên database QA mới; benchmark-runtime.ps1; benchmark-auth-burst.mjs sau khi đảm bảo cửa sổ throttle hợp lệ; verify-backup-restore.ps1 và verify-database-roles.ps1. Không tự xóa login limits để tạo kết quả đẹp. Mọi fixture/evidence chứa secret chỉ nằm trong .local, không đưa lên production.
