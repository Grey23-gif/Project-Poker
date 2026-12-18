# Chi phí cloud — 28/11/2026

Đây là mô hình USD từ số request và đơn giá chính thức, **không phải hóa đơn cloud đã đo**. Không tạo resource/bật billing. Chưa quy đổi VND vì mục tiêu là xác định có thể giữ mức 0 hay không.

## Cloud Run Singapore

Đã chọn Singapore trực tiếp trên [bảng giá Google Cloud Run](https://cloud.google.com/run/pricing?hl=en): request-based active CPU **$0.0000336/vCPU-second**, RAM **$0.0000035/GiB-second**, request **$0.40/million** sau allowance. Free credit tính theo Tier 1: CPU $4.32, RAM $0.90 và 2 triệu request/tháng, gộp theo billing account. Không áp dụng nguyên 180.000 CPU-second miễn phí ở đơn giá Singapore. Bản đọc bảng giá vùng được giữ trong evidence cloudrun-singapore-pricing.txt.

Với 1 CPU/1 GiB và B giây instance thực sự billable:

`USD = max(B×0.0000336−4.32,0) + max(B×0.0000035−0.90,0) + max(R−2,000,000,0)×0.40/1,000,000`

Phải cộng startup CPU boost, shutdown, egress và dịch vụ khác. Cloud Run làm tròn theo 100 ms và tính khoảng có ít nhất một request, không cộng nguyên latency từng request chồng lấn. B phải lấy từ billable_instance_time trên cloud; local chỉ cho latency, không đo B của Google.

Ví dụ **chỉ clock**, 10 thiết bị, 4 giây/lần, 30 ngày:

| Giờ/ngày | Request/tháng | Phí request riêng | Mô hình B=R×0,1s: compute+request |
|---:|---:|---:|---:|
| 8 | 2.160.000 | $0.064 | $3.0016 |
| 12 | 3.240.000 | $0.496 | $7.2964 |
| 16 | 4.320.000 | $0.928 | $11.7352 |

Cột cuối là giả định mỗi request tạo 100 ms billable riêng, chưa startup/egress. Request đồng bộ theo batch có thể giảm B; request chậm hoặc rải rác có thể tăng. Không dùng cột này như upper bound bảo đảm. Với chu kỳ 5/10 giây, số request clock giảm còn 80%/40% của chu kỳ 4 giây. Không đổi polling/UI tự động trong nhiệm vụ này.

## Tổng polling UI hiện tại

Clock display cho nhân viên có khoảng 2.940 request/giờ: clock 900, session detail 720, ba header queries 1.080 và permission sync 240. Màn hình điều hành bàn còn participants 720, tables 900 và ba assignments 2.700, tổng khoảng **7.260 request/giờ/thiết bị đang hiển thị**. Đây là đếm từ interval trong source, chưa cộng thao tác, focus/reconnect, refresh, dashboard hoặc export. Trình duyệt ẩn có thể dừng query interval; không giả định mọi thiết bị đều ẩn.

Kịch bản rõ ràng: 1 admin + 3 dealer giữ màn điều hành, 1 cashier giữ POS (1.320 request nền/giờ). Tổng 30.360 request/giờ:

| Giờ/ngày | Request/ngày | Request/tháng |
|---:|---:|---:|
| 8 | 242.880 | 7.286.400 |
| 12 | 364.320 | 10.929.600 |
| 16 | 485.760 | 14.572.800 |

[Workers/Pages Functions Free](https://developers.cloudflare.com/workers/platform/pricing/) giới hạn 100.000 request/ngày cho account và 10 ms CPU/invocation. Static asset không tính như Function nhờ _routes.json. Kịch bản trên vượt quota ngay ở 8 giờ; 10 clock riêng ở 12 giờ cũng đạt 108.000/ngày. Gói Paid có minimum $5/tháng, không được tự kích hoạt. Cần quyết định giảm polling/thiết bị hiển thị hoặc thay ngân sách trước release. Chưa đo CPU Function trên Cloudflare, không lấy wall latency local làm CPU Worker.

## Các khoản khác

- [Neon](https://neon.com/pricing): 100 CU-hours/1 GB Free/project; 0.25 CU × 8/12/16h × 30 = 60/90/120 CU-hours, chưa cộng thời gian trước/sau giờ làm. 16h vượt compute free.
- [Supabase](https://supabase.com/pricing): 500 MB database Free; không có cam kết production SLA/backup Free. Xem reserve storage trong DATABASE-CAPACITY-PLANNING.md.
- [Artifact Registry](https://cloud.google.com/artifact-registry/pricing): storage free allowance 0.5 GiB-month, sau đó khoảng $0.10/GiB-month. Cần giới hạn số digest và tính shared layers/compressed registry bytes; kích thước local image không phải dung lượng hóa đơn registry.
- [Secret Manager](https://cloud.google.com/secret-manager/pricing): 6 active secret versions và 10.000 access/tháng trong allowance; versions enabled/disabled còn tính phí. DB/JWT/proxy/migration/bootstrap tạm phải quản lý rotation, không giữ nhiều version vô hạn.
- [Cloud Logging](https://cloud.google.com/products/observability/pricing): allowance 50 GiB/project/tháng; giới hạn retention và bỏ debug SQL/token logs. Không bật paid custom metrics ngoài kế hoạch.
- [GitHub Actions](https://docs.github.com/en/actions/concepts/billing-and-usage): standard runner public repo miễn phí; private repo dùng allowance của account/plan. Cần xác minh dashboard, budgets và storage/artifact retention trước bật workflow; không mặc định unlimited.
- [Network transfer](https://cloud.google.com/vpc/network-pricing): Singapore tới Cloudflare/managed PostgreSQL là traffic ngoài Google cùng vùng và có thể tính egress. Free North America allowance không bảo đảm miễn phí cho Singapore. Payload clock đã đo trong polling.json; JSON byte count chưa gồm TLS/headers hoặc DB traffic. Phải chọn đúng origin/destination SKU ở calculator và đo billing trong 8C, không giả định cùng Singapore là miễn phí giữa hai nhà cung cấp.

Ngân sách alerts không phải hard cap. Min0/max1 giới hạn scale, không giới hạn tổng phí theo tháng. Không thể cam kết 0 VND cho toàn bộ kịch bản hiện tại; không xóa lịch sử, chia nhỏ DB hoặc tự nâng gói để che giới hạn.
