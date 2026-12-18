# Đồng bộ Tournament Clock

Màn hình điều hành và toàn màn hình cùng đọc /tournaments/{id}/clock. Máy chủ trả ClockView gồm serverTime, version, stageIndex, currentStage, nextStage, remainingSeconds, nextBreakSeconds và buyInClosed. Mỗi tab ghi nhận mốc performance.now khi nhận mẫu. Render làm mới mỗi 250 ms và tính số giây hiển thị từ mốc monotonic. Thời gian máy của người dùng chỉ dùng cho đồng hồ giờ trong header.

Polling 4 giây khi RUNNING, 5 giây ở trạng thái khác còn hoạt động. Chi tiết phiên hoạt động được tải lại mỗi 5 giây để nhận số liệu và kết quả từ thiết bị khác. Phiên kết thúc ngừng polling. Refetch khi focus, tab trở lại visible, online và tại biên stage. Frontend không tự bước stage. Mẫu phản hồi có version nhỏ hơn hoặc serverTime cũ hơn trong cùng version không thay cache.

Nút điều khiển và phím Space dùng cùng handler. Handler kiểm tra TOUR_OPERATE hiện tại, kết nối, trạng thái phiên, version và khóa trong tab. Space bỏ qua focus ở input, textarea, select, button, contenteditable và hộp thoại. Mã 409 tải lại trạng thái, thông báo thay đổi từ thiết bị khác và yêu cầu người dùng chọn lệnh tiếp theo. Mất kết nối hiển thị trạng thái chưa đồng bộ và khóa lệnh. Khôi phục mạng chỉ đọc lại dữ liệu.

Chế độ TV dùng tài khoản có TOUR_VIEW. Backend hiện chưa có permission riêng dành cho màn hình TV. Cập nhật progress, clock và điểm dùng chung cơ chế hủy query và thu hồi session của 7A.
