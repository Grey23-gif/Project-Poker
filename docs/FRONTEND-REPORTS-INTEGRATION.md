# Tích hợp báo cáo Phase 7E

Mở **Báo cáo** trong thanh bên. Trang dùng React Query và các API Spring trong [ma trận 7E](API-INTEGRATION-MATRIX-7E.md).

- **Doanh thu** lấy gross, giảm giá, net, số đơn, AOV, trạng thái so sánh, tiền mặt, chuyển khoản, chuỗi theo ngày/tuần/tháng và doanh thu theo danh mục. Màn hình định dạng dữ liệu và dùng chuỗi zero-fill từ Spring. Phần so sánh dùng `NEW_ACTIVITY`, `NO_CHANGE`, `UP`, `DOWN`, `FLAT`.
- **Thanh toán** tách số tiền và số giao dịch đã xác nhận khỏi khoản đang chờ. Mốc của dòng đã xác nhận là ngày ghi nhận thanh toán, khoản đang chờ dùng ngày tạo đơn.
- **Ca làm việc** hiển thị số mở ca, doanh thu từng phương thức, số đơn, két kỳ vọng, đếm thực tế và chênh lệch. Ca mở có nhãn Tạm tính. Ca đóng có nhãn Đã chốt. Báo cáo ca lọc theo ngày nghiệp vụ của ca.
- **Sản phẩm** dùng số lượng, giá snapshot trong dòng hàng, phần giảm giá Backend phân bổ và doanh thu đã xác nhận. Backend dùng danh mục hiện tại cho nhóm danh mục. API tổng hợp không trả giá đơn vị riêng cho từng lần bán. Khi gõ tìm kiếm, bảng và CSV cùng dùng bộ lọc `q`. Biểu đồ xếp hạng chỉ hiển thị khi `q` trống vì API xếp hạng không hỗ trợ `q`.
- **Tồn kho** phân biệt `UNTRACKED` với `OUT_OF_STOCK`. Tồn hiện tại, nhập, bán qua POS và điều chỉnh theo kỳ hiển thị từ dữ liệu thật. Bộ lọc danh mục, trạng thái và từ khóa áp dụng cho bảng và CSV. Tổng quan tồn là chỉ số toàn kho của Backend. Lịch sử biến động có bộ lọc nghiệp vụ riêng.
- **Câu lạc bộ** có tổng hợp phiên, người tham gia, hội viên và sổ điểm. Số người chơi duy nhất trên tổng hợp là tổng số người duy nhất theo từng phiên, khác với lượt vào giải. Phiên reset được đếm riêng. Báo cáo hội viên không chứa số điện thoại, email hoặc tên đăng nhập. Số dư và biến động hiển thị theo PTS.

## Ngày nghiệp vụ

Các preset lấy ngày hiện tại tại `Asia/Ho_Chi_Minh`. Tuần bắt đầu thứ Hai. Hai đầu ngày của bộ lọc được gửi dạng `YYYY-MM-DD`, tối đa 366 ngày lịch tính cả hai đầu. Spring thực hiện đổi sang khoảng thời gian nửa mở. Khi lọc theo ca hoặc phương thức, các khối xếp hạng và so sánh ca trên tổng quan được ẩn vì hai API đó không hỗ trợ cùng bộ lọc doanh thu. Bộ chọn ca liệt kê tối đa 100 ca gần nhất trong kỳ. Các ca trước đó vẫn có trong bảng ca phân trang hoặc có thể thu hẹp khoảng ngày.

## Quyền và CSV

CASHIER cần được cấp `REPORT_VIEW` để xem. Các nút tải yêu cầu thêm `REPORT_EXPORT`. `apiCsv` dùng cùng cơ chế JWT, timeout, refresh và kiểm tra thế hệ phiên như API JSON. Tên tệp lấy từ `Content-Disposition` và kiểm tra ký tự. Tệp giữ nguyên byte UTF-8 BOM và cơ chế trung hòa công thức từ Backend. Xuất chỉ truyền bộ lọc của bảng đang xem. URL tải được thu hồi sau khi kích hoạt tải xuống. Xuất CSV tối đa 10.000 dòng. Định dạng hiện có là CSV.

Các report queries có stale time 30 giây và làm mới khi vào lại hoặc chuyển focus sang tab. Khóa chứa ID tài khoản, endpoint và bộ lọc. AbortSignal chặn phản hồi cũ sau đổi bộ lọc. Logout/đổi phiên xóa cache. Đồng bộ grants xóa query của tài khoản khi quyền thay đổi. 403 xóa dữ liệu khỏi phần báo cáo đang tải và kích hoạt đồng bộ quyền hiện tại. React Query chỉ invalidate nhóm endpoint liên quan sau mutation thành công.
