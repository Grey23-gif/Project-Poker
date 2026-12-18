# Kết luận capacity và readiness

Phase 8A local production preparation/regression đã hoàn tất. Phase 8B đã thực hiện capacity, load, polling và restore drill; **chưa đạt điều kiện release cho mọi kịch bản tải/ngân sách**. Phase 8C chưa bắt đầu.

## Cấu hình đề xuất và giới hạn

Giữ cấu hình khởi điểm Cloud Run Singapore 1 CPU/1 GiB/min0/max1/concurrency20/request billing/startup boost; Hikari 5/minIdle0. RAM local peak 394,71 MiB còn khoảng trống, nhưng CPU/login là giới hạn trước RAM. Nghiệp vụ 5–10 người đồng thời có latency tốt hơn 20/50; 50 user closed-loop đã bão hòa quanh 24–25 req/s và p95 7,57 giây. Đợt 50 login có 22/50 HTTP 500. Không tăng max instance, pool hoặc hạ BCrypt khi chưa có quyết định và kiểm thử phù hợp.

Cold start local 64,82 giây vượt timeout API browser 15 giây; Cloud Run startup boost có thể khác nhưng chưa đo. Cần xác minh request đầu, queueing và UX khôi phục an toàn, không giả định số local là latency cloud hoặc tự bật min1 để tránh cold start và phát sinh chi phí.

## Database và provider

Database 1/6/12/24/36 tháng lần lượt 19,73/66,21/123,52/231,40/344,39 MiB. Đối soát cohort cuối đạt 0 sai lệch ở sáu nhóm. Audit là phần tăng trưởng lớn nhất; giữ lịch sử và cộng reserve, không purge để đạt Free Tier.

Đề xuất **Neon Free cho khởi điểm 8 giờ/ngày**, sau khi kiểm chứng region/PostgreSQL/TLS và compute/transfer thực tế: 1 GB storage phù hợp hơn khoảng ba năm fixture, 0.25 CU × 240 giờ = 60 CU-hours/tháng. 12 giờ là 90 CU-hours, cần reserve cho hoạt động ngoài giờ; 16 giờ là 120 và không phù hợp 100 CU-hours Free. Neon public transfer Free hiện 5 GB/project/tháng, nên phải đo cả DB snapshot traffic, không chỉ 552-byte clock JSON.

Nếu thực sự cần 16 giờ/ngày và ngân sách tuyệt đối 0, xem **Supabase Free** như phương án có điều kiện: storage 500 MB/shared compute/egress allowance cần theo dõi; ba năm fixture cộng overhead/reserve có thể không phù hợp. Chưa benchmark database hosted nào; đây là lựa chọn cần kiểm chứng, không cam kết cả hai provider đáp ứng production. Cấu hình direct/session pooler, TLS CA, IPv4/IPv6 và tổng kết nối phải xác nhận trên account thật. Migration dùng direct, không transaction pooler.

## Backup/restore đã chạy

pg_dump custom format, mã hóa CMS AES-256-GCM bằng certificate QA, giải mã có SHA-256 trùng và restore vào database mới phase8restore_fe43f6a9. File mã hóa khoảng 61.961.306 bytes. Bản backup bị lật một byte đã bị authentication tag từ chối. Đối chiếu số orders/payments/participants/audit/point ledger, tổng stock/balance và digest Flyway history trùng nguồn. App restored healthy với runtime login bị cấm DDL/đọc Flyway/sửa inventory ledger, trong khi migration identity riêng validate được V1–V12.

Không restore đè demo/production, không --clean/DROP/volume delete. RTO toàn bộ dump→encrypt→restore chưa có stopwatch đầy đủ; không gọi startup 73,75 giây là RTO restore. Trước production cần chốt RPO/RTO, backup schedule, retention, nơi cất ciphertext và private key tách biệt/offline; không phụ thuộc Free-plan managed backup chưa được cam kết. Artifacts plaintext/private key còn trong ignored QA evidence để review, không dùng cách lưu cùng nhau này làm chính sách backup production.

## Các gate trước 8C/release

1. Chốt SLO/concurrency thực tế và xử lý/giới hạn login burst; đo lại timeout/admission, không chấp thuận HTTP 500 khi yêu cầu 50 login đồng thời.
2. Chốt cách giữ Pages Functions dưới 100.000 request/ngày. Kịch bản bốn màn điều hành + một POS ở 8 giờ đã khoảng 242.880 request/ngày; giữ toàn bộ polling hiện tại không đạt 0 VND.
3. Đối chiếu startup min0/15-second client timeout trên Cloud Run, kiểm chứng provider TLS/pooling, quota/egress, IAM/WIF/rotation, CPU Function, domain/cookie và billing metrics.
4. Sửa ranh giới Git D:/ và nested Frontend trước kích hoạt workflow; pin action SHA, bảo vệ environment, chạy CI hosted và hoàn tất command migrate/checklist release được review.
5. Review/vá tiếp 106 MEDIUM và 27 LOW base-image findings khi có bản sửa; quét lại digest trước phát hành. Hiện không có HIGH/CRITICAL và không có exception được tự duyệt.

Không tạo cloud account/resource/billing, không deploy/commit/push. Các tài khoản cần chuẩn bị ở DEPLOYMENT-GUIDE.md. Chỉ tiếp tục 8C khi người dùng yêu cầu rõ ràng và các gate có quyết định cụ thể.
