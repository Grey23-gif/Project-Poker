# Xác thực trình duyệt

Client lấy CSRF từ JSON của GET /auth/csrf, gửi đúng headerName với cookie của cùng trình duyệt. Login trả access token và thiết lập refresh cookie HttpOnly. Mỗi thao tác login, refresh và logout lấy CSRF ngay trước khi POST. Access token chỉ nằm trong bộ nhớ của tab.

Mỗi lần tải trang, client xoay refresh cookie rồi đọc /auth/me và /users/me/profile. Router đợi đến khi bước này kết thúc trước khi hiển thị trang bảo vệ. Khi xác thực thành công, quyền hiển thị lấy từ permissions của /auth/me. Spring kiểm tra lại quyền khi xử lý request.

Các HTTP 401 cùng tab dùng chung một Promise refresh. Web Locks tuần tự hóa thao tác cookie giữa các tab cùng origin. Khi backend trả 401, client thử lại tối đa một lần với bearer mới. HTTP 403 được trả cho caller. Mutations không được tự động retry khi timeout. BroadcastChannel thông báo các tab khác khi đăng xuất hoặc đổi tài khoản. Cache Query được xóa khi kết thúc phiên.

Đăng xuất mọi thiết bị và đổi mật khẩu gọi các endpoint thu hồi session của Spring. Thiết bị khác phát hiện thu hồi ở request tiếp theo. Trình duyệt cần secure context (HTTPS hoặc loopback), Web Locks và BroadcastChannel.
