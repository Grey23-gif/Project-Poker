# Ma trận API Phase 7E

Mọi mục dùng GET với prefix `/api/v1`. Dashboard quản trị và 18 API báo cáo yêu cầu `REPORT_VIEW` và vai trò khác PLAYER. Bốn API tải CSV cũng yêu cầu `REPORT_EXPORT`. Dashboard hội viên lấy chính chủ từ JWT.

| API | Vị trí trên UI | Bộ lọc gửi lên |
|---|---|---|
| /dashboard | Tổng quan quản trị | Kỳ 7 ngày và ngưỡng kho mặc định do Spring xác định |
| /dashboard/player | Cổng hội viên | Không truyền ID |
| /reports/revenue | Doanh thu, KPI và so sánh kỳ | Ngày, ca, phương thức |
| /reports/revenue/trend | Biểu đồ phân bổ doanh thu | Ngày, ca, phương thức, DAY/WEEK/MONTH |
| /reports/revenue/by-payment-method | Biểu đồ tròn của kỳ | Ngày, ca. Với một phương thức đã lọc, dùng số của Revenue Summary |
| /reports/revenue/by-category | Bảng và biểu đồ danh mục | Ngày, ca, phương thức |
| /reports/revenue/export | Xuất File CSV trên Doanh thu | Ngày, ca, phương thức |
| /reports/payments | Thanh toán, đã xác nhận và đang chờ | Ngày, ca |
| /reports/shifts | Đối soát ca và tùy chọn lọc ca | Ngày nghiệp vụ, trạng thái, tìm kiếm, trang |
| /reports/shifts/export | Xuất CSV ca | Ngày nghiệp vụ, trạng thái, tìm kiếm |
| /reports/products | Doanh số sản phẩm | Ngày, danh mục, tìm kiếm, trang, sắp xếp |
| /reports/products/top-selling | Bảng và biểu đồ sản phẩm bán chạy | Ngày, danh mục, doanh thu/số lượng, giới hạn |
| /reports/products/export | Xuất CSV sản phẩm | Ngày, danh mục, tìm kiếm |
| /reports/inventory | Tồn hiện tại và biến động kỳ | Ngày, danh mục, tìm kiếm, trạng thái, ngưỡng, trang |
| /reports/inventory/movements | Lịch sử biến động kho | Ngày, sản phẩm, loại, tìm kiếm, trang |
| /reports/inventory/export | Xuất CSV tồn kho | Ngày, danh mục, tìm kiếm, trạng thái, ngưỡng |
| /reports/tournaments | Câu lạc bộ → Giải đấu | Ngày, trang |
| /reports/tournaments/participants | Câu lạc bộ → Người tham gia | Ngày, tìm kiếm, trang |
| /reports/players | Câu lạc bộ → Hội viên | Ngày, hạng, tìm kiếm, trang |
| /reports/points | Câu lạc bộ → Điểm hội viên | Ngày, trang |

Bốn API phân ghế vật lý đã có kiểm thử HTTP ở 7B, chưa có giao diện. Hai API riêng của Phase 7D cho hạng cá nhân và lịch sử giải vẫn có luồng UI khi mở bảng vinh danh hoặc chọn lịch sử đầy đủ. Cổng hội viên sử dụng snapshot để tải mặc định.

Cả 20 operation đã được đối chiếu với OpenAPI đang chạy. Kiểm thử Chrome đi qua hai dashboard, sáu nhóm báo cáo và tải bốn CSV. Tình huống quyền, dữ liệu PostgreSQL và nội dung file được ghi trong [báo cáo kiểm thử](PHASE-7-TEST-REPORT.md).
