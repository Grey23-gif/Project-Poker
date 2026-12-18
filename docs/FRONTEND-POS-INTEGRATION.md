# POS, thanh toán và ca làm việc

Mở ca tại **Ca làm việc → Ca đang hoạt động**. Ca sử dụng nhân viên theo phiên đăng nhập. Két tiền dự kiến, số đơn và doanh thu lấy từ ShiftService. Chỉ tiền mặt đã xác nhận cộng vào két. Đơn chờ chuyển khoản phải được xử lý trước khi đóng ca. Đơn nháp chưa nối ca và có thể mở lại từ lịch sử.

Quầy POS đọc danh mục và sản phẩm còn kinh doanh qua API Phase 7B. Tồn kho bằng 0 khóa thao tác thêm. Giá trị null cho biết mặt hàng không theo dõi tồn kho. Sản phẩm và đơn hàng có ID do máy chủ cấp. Chọn đơn nháp ở **Lịch sử hóa đơn** hoặc reload URL đang mở. Thay đổi số lượng, giá và giảm giá chỉ xuất hiện sau khi backend xác nhận. Giá snapshot thay đổi khi người dùng chọn làm mới giá nháp. Trên 15% cần POS_DISCOUNT.

Thanh toán CASH dùng số tiền khách đưa và tiền thừa do máy chủ trả. Chuyển khoản dùng mã đối chiếu backend, trạng thái PENDING_PAYMENT và xác nhận thủ công. Cần PAYMENT_CONFIRM để xác nhận. Quán chưa cấu hình ngân hàng và mã QR. PAYMENT_VIEW mở tab Thanh toán trong lịch sử. Hủy đơn yêu cầu POS_CANCEL và áp dụng cho đơn nháp hoặc chờ thanh toán.

Tên bàn cafe là mô tả đơn hàng; nghiệp vụ gán ghế Poker nằm ngoài phạm vi. Giao diện hiện dùng tên khách tự nhập. Hai màn hình báo cáo và Dashboard vẫn có dữ liệu minh họa được gắn nhãn trong khi chờ Phase 7E.

Chạy Chrome trên Compose riêng với ./Frontend/scripts/verify-phase7.ps1. Xem API-INTEGRATION-MATRIX-7C.md để đối chiếu route, DTO và quyền.
