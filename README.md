# PJ-Poker

PJ-Poker là ứng dụng web quản lý quán café có tổ chức giải poker. Nhân viên có thể nhận đơn, thu tiền và xếp chỗ cho người chơi. Ban tổ chức theo dõi lượt đăng ký, đồng hồ giải và bảng xếp hạng. Quản lý có thể đối soát ca bán hàng và xuất báo cáo CSV.

[Chạy bản demo](#demo) · [Kiểm thử](#tests) · [Hợp đồng API](docs/API-CONTRACT.md) · [Triển khai VPS](docs/VPS-DEPLOYMENT-GUIDE.md)

<a id="demo"></a>
## Chạy bản demo trên Windows

Cài Git, Node.js 22.18 trở lên trong dòng 22, Python 3 (có lệnh `python`) và Docker Desktop. Bật Docker Desktop ở chế độ Linux containers và kiểm tra Docker Compose v2 đã sẵn sàng. Docker sẽ chạy Spring Boot và PostgreSQL. Vite chạy trực tiếp trên Windows.

Mở PowerShell và chạy lần lượt các lệnh sau. Nếu đã clone repo, bắt đầu từ lệnh `npm.cmd` tại thư mục gốc.

```powershell
git clone https://github.com/Grey23-gif/Project-Poker.git
Set-Location .\Project-Poker
npm.cmd --prefix .\Frontend ci
.\Backend\scripts\start-demo.ps1
```

Khi terminal hiện `Demo: http://localhost:15188`, mở **[http://localhost:15188](http://localhost:15188)** và đăng nhập bằng [tài khoản demo theo vai trò](docs/DEMO-ACCOUNTS.md). Các tài khoản này chỉ dùng để thử nghiệm trên máy cá nhân.

Script tạo cấu hình tại `Backend/.local/demo.env` trong lần chạy đầu, khởi động Compose, nạp dữ liệu mẫu và kiểm tra kết nối từ Vite đến API. Dữ liệu được lưu trong PostgreSQL. Giữ lại tệp cấu hình để có thể kết nối lại với cơ sở dữ liệu này.

Để dừng bản demo và giữ dữ liệu, chạy từ thư mục gốc.

```powershell
.\Backend\scripts\stop-demo.ps1
```

Để mở lại, chạy `start-demo.ps1` như trên. Nếu trang đăng nhập không tải được, kiểm tra cổng `15188` của Vite, cổng `18088` của API và nhật ký `Backend/.local/demo-vite-error.log`.

## Cấu trúc dự án

| Thư mục | Nội dung |
| --- | --- |
| [Frontend](Frontend/) | Giao diện React, TypeScript, Vite, Tailwind CSS và Zustand. TanStack Query quản lý dữ liệu lấy từ API. |
| [Backend](Backend/README.md) | REST API trên Java 21 và Spring Boot, xác thực bằng Spring Security, lưu dữ liệu trong PostgreSQL 17 và quản lý schema bằng Flyway. |
| [deploy/vps](deploy/vps/) | Cấu hình Docker Compose, Nginx và các script vận hành VPS. |
| [docs](docs/) | [Mô hình dữ liệu](docs/DATABASE.md), [phân quyền](docs/PERMISSION-MATRIX.md) và [quy tắc nghiệp vụ](docs/BUSINESS-RULES.md). |

Khi phát triển riêng giao diện, Vite chuyển tiếp các yêu cầu `/api` đến `http://127.0.0.1:8080` theo mặc định. Nếu backend chạy ở địa chỉ khác, đặt biến môi trường `API_PROXY_TARGET` trước khi chạy `npm.cmd --prefix .\Frontend run dev`. Script demo tự đặt biến này.

<a id="tests"></a>
## Kiểm thử

Chạy các nhóm lệnh sau từ thư mục gốc. Cài các gói frontend bằng `npm.cmd --prefix .\Frontend ci` nếu chưa thực hiện ở bước demo.

### Frontend

```powershell
npm.cmd --prefix .\Frontend run typecheck
npm.cmd --prefix .\Frontend run lint
npm.cmd --prefix .\Frontend run test:unit
npm.cmd --prefix .\Frontend run build
```

### Backend

Cần JDK 21 và Docker đang chạy để Testcontainers khởi tạo cơ sở dữ liệu kiểm thử. Repo đã có Maven Wrapper.

```powershell
Push-Location .\Backend
try {
    .\mvnw.cmd clean verify
} finally {
    Pop-Location
}
```

### Kiểm thử đầu cuối

Bộ kiểm thử sử dụng Chrome và các môi trường Docker Compose riêng cho QA. Để chạy một nhóm, thay `all` bằng `regression`, `pos`, `tournament` hoặc `reports`.

```powershell
.\Frontend\scripts\verify-phase7.ps1 -Suite all
```

## Triển khai VPS

**Dự án đang được kiểm chứng trên môi trường QA.** Trong [bài kiểm thử tải cục bộ](docs/LOAD-TEST-REPORT.md), 22 trong 50 yêu cầu đăng nhập đồng thời trả về HTTP 500 khi chờ kết nối cơ sở dữ liệu. Cần kiểm chứng lại kịch bản này và hoàn tất đánh giá toàn bộ hệ thống trước khi vận hành thực tế.

Xem [tiến độ kiểm thử VPS](docs/PHASE-8-TEST-REPORT.md) và [hướng dẫn triển khai](docs/VPS-DEPLOYMENT-GUIDE.md). Build image trên máy phát triển hoặc CI trước khi đưa lên VPS. Dùng thông tin xác thực riêng cho từng môi trường và giữ tệp chứa mật khẩu, khóa JWT cùng dữ liệu QA ngoài Git.
