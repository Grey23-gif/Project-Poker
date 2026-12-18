# UAT quản lý bàn và người tham gia

Trang phiên giải có TournamentSeating phía trên bảng hội viên. Bàn lấy từ PostgreSQL qua API hiện có, số ghế lấy theo capacity. Trạng thái active của bàn vật lý áp dụng cho cả quán. Schema chưa có trạng thái mở bàn riêng cho từng giải. ADMIN mở/đóng bàn; Backend từ chối đóng bàn có ghế chưa giải phóng. CASHIER/Dealer giữ quyền TOUR_OPERATE để xếp và chuyển ghế.

Danh sách chính nhóm toàn bộ response participants theo playerId, lấy tổng BUY_IN và RE_ENTRY hợp lệ trong cùng phiên. Một dòng hiển thị trạng thái lượt đang chơi, số Buy, bàn và ghế. Modal đăng ký dùng playerId, tableId, seatNumber, entryType và checkInNow=true của participant API. Service đăng ký và phân ghế nằm trong cùng transaction. Re-buy giữ kiểm tra đóng Buy-in, trạng thái, giới hạn và quyền tại Backend. Không có migration mới.

Bốn API được dùng tại giao diện:
- GET /api/v1/tables/{id}/assignments tải sơ đồ và danh sách ghế.
- POST /api/v1/tables/{id}/assignments xếp ghế cho hội viên đã có lượt tham gia đang chơi.
- POST /api/v1/assignments/{id}/transfer chuyển bàn hoặc ghế.
- POST /api/v1/assignments/{id}/release giải phóng ghế vật lý.

SeatAssignmentService khóa phiên và participant trước assignment/table khi chuyển hoặc giải phóng. Khi chuyển ghế, participant trỏ tới assignment mới để elimination tiếp tục giải phóng đúng ghế. Gán ghế trực tiếp cũng liên kết lượt đang chơi. Thao tác Loại trong bảng mở modal xác nhận rồi gọi elimination API. Ghế được release trong transaction nghiệp vụ.

Các dữ liệu chip, check-in và lịch sử lượt tiếp tục phục vụ Backend và Clock. Bảng quản lý hiện không hiển thị chip, mã BUY_IN/RE_ENTRY hoặc UUID của hội viên. Lịch sử phiên mặc định thu gọn. Đã gỡ hai dòng mã reset cũ bị hiển thị như văn bản trong TournamentOverview.

Kiểm chứng đã chạy:
- Maven Wrapper clean verify đạt 51/51, 0 lỗi và 0 bỏ qua. Phase5Cases kiểm tra liên kết assignment sau transfer và elimination giải phóng đúng ghế mới.
- Chrome suite tournament đạt 4/4 trên PostgreSQL QA riêng. Gồm tranh chấp hai thiết bị trên một ghế, rollback đăng ký thua tranh chấp, chặn đóng bàn có người, chuyển ghế, Loại, Re-buy, số Buy, giới hạn lượt vào lại, đóng Buy-in, refresh, phân quyền và clock sau restart.
- Build, TypeScript, Oxlint và 7 unit test frontend đạt. Lượt test mới đầu tiên bị từ chối do template fixture có closing level không tồn tại; fixture đã được sửa trước lượt đạt.
- Chrome demo đã mở giao diện mới tại localhost:15188 và lưu ảnh Backend/.local/uat-seating-demo.png. Backend demo đã rebuild và đạt healthy, volume demo giữ nguyên.

Bằng chứng local ở Backend/.local/uat-seating-maven.log, uat-seating-chrome.log và uat-seating-core.log.

Xếp ghế cho lượt cũ chưa có bàn nằm trong chi tiết bàn, bên dưới danh sách ghế. Bảng chính chỉ giữ Loại và Re-buy. Bản cuối đã kiểm tra Chrome ở desktop và 390×844. Các lượt thử nghiệm bị lỗi gồm một fixture template chưa hợp lệ và một lần khởi động hai QA suite trùng cổng. Suite đã được chạy lại tuần tự.

Suite auth/core cuối đạt 9/9. Tổng xác minh lượt này là 51 Maven + 7 unit + 13 Chrome = 71 bài đạt, 0 lỗi và 0 bỏ qua trong các lượt cuối. API matrix có 127 operation tích hợp.
