# Tích hợp frontend

## Chạy local

1. Chuẩn bị biến môi trường theo `Backend/.env.example` và hướng dẫn bootstrap trong `Backend/README.md`. Với HTTP local, đặt `COOKIE_SECURE=false`. Cho phép origin chính xác của Vite trong `CORS_ORIGINS`, ví dụ `http://127.0.0.1:5173`.
2. Trong `Backend`, chạy `docker compose up --build --wait`.
3. Trong `Frontend`, chạy `npm ci`, sau đó `npm run dev -- --host 127.0.0.1 --port 5173 --strictPort`. Mở cùng origin đã cấu hình ở bước 1.
4. Đăng nhập bằng tài khoản backend. Vite chuyển tiếp `/api` đến port 8080. Có thể đặt `API_PROXY_TARGET` cho tiến trình Vite nếu backend dùng cổng khác.

Bundle sử dụng `VITE_API_BASE_URL` với mặc định `/api/v1`. Khi phục vụ bundle, reverse proxy cùng origin phải chuyển tiếp prefix này sang Spring. Cấu hình hosting thực tế thuộc Phase 8.

## Tái lập kiểm thử tích hợp

Trên Windows có Docker Desktop Linux, Chrome và dependencies đã cài, từ workspace chạy `./Frontend/scripts/verify-phase7.ps1`. Script tạo project Compose riêng, sinh thông tin đăng nhập ngẫu nhiên, kiểm tra clock qua restart và chạy Playwright qua Vite. Cần cổng trống 18079 và 15173. Script dừng container và giữ volume khi kết thúc.



## 7B — Cách mở quản trị

* **Tài khoản** dùng tìm kiếm, bộ lọc, sắp xếp và phân trang trên máy chủ. Bấm tên để đọc chi tiết. Quản trị viên có ACCOUNT_MANAGE có thể tạo, chỉnh sửa, đổi vai trò, khóa/mở và đặt lại mật khẩu. Mật khẩu tạm chỉ hiển thị sau khi máy chủ xác nhận.
* **Phân quyền** tải danh sách vai trò, toàn bộ mã quyền và grants hiện tại. Spring giữ audit chính thức. Danh sách thay đổi trên màn hình chỉ ghi các lần lưu thành công trong lần mở trang.
* Từ **Tài khoản**, mở **Hồ sơ hội viên** hoặc **Bàn Poker**. PLAYER xem hồ sơ chính mình ở **Hồ sơ cá nhân**. Tạo tài khoản PLAYER tự tạo profile. Chức năng liên kết bằng UUID dành cho tài khoản đã tồn tại nhưng thiếu profile.
* Từ **Quầy bán hàng → Quản lý món và kho**, xem sản phẩm, danh mục, tồn kho và ledger phân trang. Món mới bắt đầu ở 0 hoặc không theo dõi tồn kho. Giá là số nguyên VND. Nhập/điều chỉnh chỉ qua giao dịch kho.
* Bàn vật lý hiển thị sức chứa và số ghế đang dùng. Frontend hiện chưa có màn hình điều phối ghế vật lý. Bốn API assignment đã được kiểm thử trực tiếp từ trình duyệt. Việc thiết kế luồng điều phối ghế vật lý nằm ngoài các màn hình đã tích hợp.

## 7C — POS và ca làm việc

Luồng POS, thanh toán và ca làm việc sử dụng Spring và PostgreSQL. Xem [tích hợp POS](FRONTEND-POS-INTEGRATION.md) và [phục hồi thanh toán](FRONTEND-PAYMENT-RECOVERY.md). Từ workspace, chạy ./Frontend/scripts/verify-phase7.ps1. Hai nhóm regression và POS chạy tuần tự trên hai Compose project riêng để kiểm thử với giới hạn đăng nhập thật. Có thể chọn -Suite regression hoặc -Suite pos.


## 7D — Tournament và điểm hội viên

Các màn hình /tours, /tours/clock/{id}, /points, /leaderboard và khu vực hội viên dùng API Phase 5. Đọc [quản lý giải đấu](FRONTEND-TOURNAMENT-INTEGRATION.md), [đồng bộ đồng hồ](FRONTEND-CLOCK-SYNCHRONIZATION.md) và [sổ điểm](FRONTEND-POINTS-INTEGRATION.md).

Chạy ./Frontend/scripts/verify-phase7.ps1 -Suite tournament để kiểm tra riêng 7D. Lệnh mặc định chạy bốn nhóm regression, pos, tournament và reports trên các Compose project QA độc lập. Sau kiểm thử, script gỡ container và mạng QA, giữ volume PostgreSQL.


## 7E — Dashboard và báo cáo

Trang tổng quan dùng snapshot Spring. Route /reports có các nhóm Doanh thu, Thanh toán, Ca làm việc, Sản phẩm, Tồn kho và Câu lạc bộ. Dùng khoảng ngày nghiệp vụ và quyền báo cáo của máy chủ. Xem [tích hợp Dashboard](FRONTEND-DASHBOARD-INTEGRATION.md), [tích hợp báo cáo](FRONTEND-REPORTS-INTEGRATION.md) và [ma trận 7E](API-INTEGRATION-MATRIX-7E.md).

## Kiểm chứng Phase 7F

AppRoutes nạp lười màn hình sau đăng nhập; AppLayout giữ Suspense trong main. Đã đối chiếu deep link qua Vite preview trên Spring prod + PostgreSQL. Danh sách API được kiểm tra tự động theo method/path khi chạy suite regression.
