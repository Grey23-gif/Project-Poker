# Điểm hội viên và bảng xếp hạng

Nhân sự dùng các tab Chờ duyệt, Lịch sử, Top Tour và Sổ điểm. Yêu cầu thủ công chọn hội viên đang hoạt động và nhập PTS với tối đa hai chữ số thập phân. Backend duyệt loại, dấu số tiền, trạng thái hồ sơ và quyền. Yêu cầu mới không thay số dư.

Người duyệt mở chi tiết, đọc các khoản và xác nhận. Từ chối cần lý do. Spring chặn tự duyệt yêu cầu thủ công và giao dịch lặp. UI refetch chi tiết khi bị từ chối hoặc mất phản hồi. Duyệt thành công làm mới đề nghị, sổ điểm, số dư, leaderboard và phiên giải.

PLAYER dùng endpoint chính chủ cho lịch sử thi đấu, số dư, sổ điểm và hạng của mình. Bảng xếp hạng hiển thị rank, tier và điểm do backend trả. Đồng hạng giữ quy tắc RANK(). Tìm kiếm theo mã hoặc tên hội viên. Giao diện không hiển thị điện thoại hay email từ leaderboard.

Điểm không dùng cho thanh toán. Dashboard quản trị vẫn dùng dữ liệu mẫu có nhãn trong phạm vi 7E. Các store cũ còn trong source cho tham chiếu, đã rút khỏi luồng Tournament và Points đang chạy.
