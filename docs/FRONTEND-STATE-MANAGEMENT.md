# Trạng thái frontend

Trong Phase 7A, Zustand giữ currentUser, permissions và trạng thái khôi phục phiên trong bộ nhớ. Auth client giữ bearer ngắn hạn. QueryClient được tạo một lần ở cấp ứng dụng, hủy cache khi kết thúc hoặc đổi phiên.



## Checkpoint 7B

authStore giữ identity và quyền. Các màn hình CRUD dùng TanStack Query với khóa gồm core, user ID, đường dẫn, filter, sort và trang. Mỗi truy vấn truyền AbortSignal xuống HTTP client. Search text debounce 250 ms. Mutation chờ backend xác nhận và invalidate các danh sách/detail có liên quan. Web Locks, cookie refresh và generation của client 7A tiếp tục bảo vệ phiên.

Sau khi lưu grants hoặc role, ứng dụng đọc lại /auth/me. Tab đang mở kiểm tra quyền khi focus và mỗi 15 giây khi hiển thị. Khi danh sách quyền thay đổi, các query core của người dùng được xóa. Backend kiểm tra quyền hiện tại trong database trên từng request.

Giao dịch kho giữ request key cùng payload trong sessionStorage theo actor và product đến khi biết kết quả. Timeout hoặc mất phản hồi cho phép replay cùng key. Tồn và ledger hiển thị từ backend. Trình duyệt đã đóng có thể mất bản nháp sessionStorage; nên xem ledger trước khi nhập lại thao tác có kết quả chưa rõ.


Projection legacyMembers tiếp tục phục vụ points và tournament chờ 7D. Màn hình quản trị trước đó đã bỏ fallback INITIAL_USERS và ALL_PERMISSIONS. Các khóa dữ liệu local cũ không bị xóa.

## 7C — Server state cho POS

Query keys dùng cấu trúc của 7B theo actor, đường dẫn và filter. Header, POS và ca dùng cùng query ca hiện hành. Các mutation checkout/confirm cập nhật các query đơn, thanh toán, ca, sản phẩm và kho, kể cả khi backend báo xung đột. URL chứa ID đơn do backend cấp. Trạng thái nhập tiền, các tab và ô tìm kiếm nằm trong React. LocalStorage chỉ giữ metadata cần để phát lại thao tác thanh toán chưa rõ kết quả. Dashboard và Reports đọc các fixture chỉ đọc đã gắn nhãn chờ 7E.


## 7D — Tournament và Points

Session, template, participant, clock và ledger đều dùng query theo người dùng và tài nguyên. Polling Clock dùng cùng cache ở màn hình tổng quan và đồng hồ. Mẫu version/serverTime cũ không thay mẫu mới. Mutation không tự retry ngoài cơ chế xác thực 401 đã có. Dữ liệu truy vấn được hủy và xóa khi kết thúc phiên.

Tournament UI không gọi store mô phỏng clock hoặc điểm. Các file store cũ và fixture còn trong source để tham chiếu. Dashboard quản trị đọc fixture chỉ đọc cho 7E và dẫn tới Quản lý điểm thật để thao tác. Không nhập lại localStorage vào PostgreSQL.


## 7E — Dữ liệu báo cáo

Khóa truy vấn reports gồm ID tài khoản, endpoint và toàn bộ filter. Dữ liệu cũ của filter khác không được giữ để hiển thị trong lúc chờ. Từng query có stale time 30 giây, revalidate khi vào lại hoặc focus và truyền AbortSignal vào HTTP client. Mất quyền hoặc kết thúc phiên loại bỏ dữ liệu của phiên khỏi giao diện và cache. Thanh toán thành công, biến động kho, ca, kết thúc giải và duyệt điểm invalidate nhóm báo cáo tương ứng theo actor. Thiết bị khác lấy dữ liệu mới khi đọc lại.

## Kiểm chứng Phase 7F

ClockReadout giữ tick hiển thị trong phần đếm số; useTournamentClock quản lý sample, refetch ở boundary và poll 4 giây khi chạy. Web Locks bắt buộc để xoay refresh cookie giữa tab. Trình duyệt thiếu API nhận hướng dẫn trước khi gửi login.
