# Tích hợp giải đấu

Danh sách mẫu dùng bộ lọc server, phân trang, xem chi tiết, sửa, sao chép, ngừng sử dụng và xóa. Đường dẫn Blind Structure đưa tới trình sửa mẫu và dùng cấu trúc Level/Break đã có. Backend nhận một cấu hình ảnh nền dùng chung, gồm URL và độ tối. Trình tải ảnh riêng trên thiết bị và hai ảnh khác nhau chưa có contract backend.

Mở phiên bằng mẫu đang hoạt động. Phiên đọc templateSnapshot. Thay đổi mẫu sau đó chỉ ảnh hưởng phiên được tạo mới. Phiên CREATED cho phép sửa tên. Danh sách hoạt động ẩn phiên đã lưu trữ. Reset giữ ID phiên hiện hành và tạo một bản ghi lưu trữ từ trạng thái trước. History lấy audit từ máy chủ.

Chọn hội viên thật bằng tìm kiếm và phân trang. Đăng ký, check-in, cập nhật chip, loại, re-entry và xóa đăng ký gửi lệnh theo trạng thái. Số hội viên duy nhất, lượt tham gia và số người còn lại lấy từ SessionView. Thông tin bàn ghế hiển thị theo ParticipantView. Bốn API điều phối ghế vật lý đã có ở backend nhưng chưa có giao diện điều phối riêng.

Xác nhận kết thúc gửi bảng thứ hạng khi người vận hành chọn. Máy chủ đóng băng final_results, tính điểm và sinh đề nghị thưởng. Khi mất phản hồi, frontend đọc lại trạng thái phiên trước khi tiếp tục. Sau khi kết thúc, kết quả và thưởng hiển thị theo dữ liệu đã chốt. Quy trình xét duyệt điểm thực hiện trên màn hình Quản lý điểm.

Máy chủ đã sửa Total Stack tính trùng chip khởi đầu. Đăng ký một lượt 20.000 chip trả Total Stack 20.000. Chip cấp thêm chỉ cộng một lần. Phiên đã chốt đọc số liệu lịch sử từ finalResults.
