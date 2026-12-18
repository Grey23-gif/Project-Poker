# Phục hồi yêu cầu thanh toán

Mỗi checkout và xác nhận chuyển khoản có UUID riêng. Trước khi gửi, client lưu key, thao tác và payload tối thiểu theo tài khoản và order. Web Locks phối hợp tab cùng origin. Access token và cookie refresh giữ theo cơ chế Phase 7A.

Nếu mất phản hồi, app đọc lại OrderDetail, gồm trạng thái, payment và số tiền xác nhận. Có thể mở lại URL của đơn hoặc chọn đơn trong lịch sử. Khi máy chủ đã xác nhận PAID, mở hóa đơn theo kết quả máy chủ. Khi chuyển khoản còn PENDING_PAYMENT, đối chiếu và xác nhận theo quyền hiện tại. Nếu checkout còn DRAFT hoặc lệnh xác nhận chưa hoàn tất, gửi lại đúng key và payload đã lưu. Đừng nhập một giao dịch mới khi chưa đối chiếu kết quả cũ. PostgreSQL kiểm soát một payment mỗi đơn và khóa theo transaction.

Khi nhận lỗi nghiệp vụ dứt khoát, ứng dụng làm mới các query liên quan. Lỗi mạng và 5xx giữ metadata để hỗ trợ replay. Metadata nằm trong localStorage cùng origin, không chứa JWT, refresh token hoặc tài khoản ngân hàng. Trình duyệt khác đọc trạng thái máy chủ qua lịch sử đơn. Trình duyệt khác không có key cục bộ của yêu cầu trước.
