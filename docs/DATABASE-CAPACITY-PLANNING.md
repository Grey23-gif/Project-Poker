# Dung lượng PostgreSQL — benchmark QA

Đo thực tế PostgreSQL 17, schema V1–V12, 27 bảng nghiệp vụ, không xóa lịch sử. Scripts: Backend/scripts/capacity-base.sql, capacity-month.sql và benchmark-capacity.ps1. Database cuối hợp lệ: phase8capacity_bd09a3cb, trong project QA pj8qa4b80a9f8. Các cohort tích lũy được đo bằng pg_database_size, pg_relation_size, pg_indexes_size và pg_total_relation_size của TOAST sau ANALYZE.

| Tháng hoạt động (30 ngày/tháng) | Hóa đơn | Lượt Buy/Re-entry | Audit rows | Auth sessions | Database MiB |
|---:|---:|---:|---:|---:|---:|
| 1 | 1.200 | 3.000 | 15.810 | 3.150 | 19,73 |
| 6 | 7.200 | 18.000 | 94.860 | 18.900 | 66,21 |
| 12 | 14.400 | 36.000 | 189.720 | 37.800 | 123,52 |
| 24 | 28.800 | 72.000 | 379.440 | 75.600 | 231,40 |
| 36 | 43.200 | 108.000 | 569.160 | 113.400 | 344,39 |

Quy mô gốc: 105 users (100 khách, 3 dealer dùng role CASHIER hiện có, 1 cashier, 1 admin), 20 sản phẩm, 3 bàn, 8 mẫu giải. Mỗi tháng 1.200 đơn, 1–4 item/đơn, 70% CASH/30% BANK_TRANSFER, 60 giải × 50 entry. Mỗi giải 38 khách duy nhất đến theo đợt, 12 re-entry, tối đa 27 ghế đồng thời; có lịch sử ghế đã giải phóng, clock, snapshot, ba phần thưởng được duyệt, point ledger và inventory ledger. Giá fixture 25.000 VND, phần thưởng 250/150/100 điểm. Giả định bảo thủ: tất cả 105 tài khoản tạo một auth session/ngày và giữ nguyên lịch sử, chưa mô phỏng refresh token rotation theo từng thiết bị.

## Các bảng lớn tại 36 tháng

| Bảng | Heap MiB | Index MiB | TOAST MiB | Tổng MiB |
|---|---:|---:|---:|---:|
| audit_logs | 119,37 | 34,94 | 0,01 | 154,37 |
| inventory_transactions | 16,23 | 23,00 | 0,01 | 39,27 |
| tournament_participants | 19,80 | 18,79 | 0,01 | 38,63 |
| orders | 8,61 | 12,74 | 0,01 | 21,39 |
| auth_sessions | 9,14 | 11,67 | 0 | 20,84 |
| order_items | 13,84 | 6,77 | 0,01 | 20,65 |
| table_assignments | 14,55 | 4,42 | 0 | 19,01 |

Giá trị tổng gồm overhead storage nên không nhất thiết bằng heap + index + TOAST làm tròn. Toàn bộ bảng có trong capacity.json. Tăng trung bình giữa mốc 1 và 36 khoảng 9,28 MiB/tháng; đây là quan sát của fixture, không phải bảo đảm tăng trưởng tuyến tính. Audit chiếm khoảng 45% tổng database; không xóa audit hoặc giao dịch để vừa Free Tier.

Snapshot fixture dùng cấu hình ba stage hợp lệ và final-results tối giản, không lưu ảnh/PDF. Cấu hình giải nhiều level, lịch sử chỉnh sửa, audit chi tiết dài và refresh token thực tế sẽ tăng dung lượng. Đây là fixture đo storage tạo bằng SQL có ràng buộc, không phải bằng chứng mọi lịch sử fixture được tạo qua API nghiệp vụ. Kiểm chứng API/transaction được thực hiện độc lập trong regression, smoke và load. Thêm ít nhất 30% reserve và phần dữ liệu/hệ thống do provider quản lý trước khi chọn plan.

Đối soát cuối: **0** sai subtotal, **0** sai payment, **0** lệch balance/point ledger, **0** lệch stock/inventory ledger, **0** sai số entry/khách duy nhất, **0** chồng lấn ghế. Lượt fixture đầu dùng tháng lịch cộng cố định 30 ngày đã phát hiện 500 chồng lấn tại ranh giới tháng 2; không dùng lượt đó để kết luận hợp lệ. Đã sửa sang các kỳ 30 ngày liên tục và tạo database QA mới, giữ dataset lỗi để đối chiếu, không reset database cũ.

Neon Free 1 GB có headroom storage tốt hơn cho ba năm fixture. Supabase Free 500 MB cần cộng provider overhead và reserve: 344,39 MiB đã khoảng 361 MB trước phần hệ thống, nên không nên cam kết ba năm không nâng cấp. Chi phí compute/egress và thời gian phục vụ là ràng buộc độc lập với storage.

In vé hiện có ở Frontend/src/components/shared/ReceiptModal.tsx gọi window.print tại client. Không có nhu cầu lưu từng PDF trong PostgreSQL; không thay đổi luồng in.
