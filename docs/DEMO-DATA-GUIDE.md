# Demo dữ liệu local 7G

- Frontend http://localhost:15188
- Backend health http://127.0.0.1:18088/actuator/health
- Swagger http://127.0.0.1:18088/swagger-ui/index.html

Từ workspace chạy một trong các lệnh PowerShell sau. Docker Desktop Linux, Python, Node và dependency frontend cần sẵn sàng.

```powershell
powershell -ExecutionPolicy Bypass -File Backend/scripts/start-demo.ps1
powershell -ExecutionPolicy Bypass -File Backend/scripts/seed-demo.ps1
powershell -ExecutionPolicy Bypass -File Backend/scripts/stop-demo.ps1
powershell -ExecutionPolicy Bypass -File Backend/scripts/reset-demo.ps1
```

Tên project Compose là `pjpoker-demo`, database `pjpoker_demo`, volume `pjpoker-demo_pgdata`. Reset yêu cầu gõ chính xác `RESET pjpoker-demo` rồi kiểm tra nhãn project của volume. Seed chạy trong môi trường demo riêng. SQL nạp 30 ngày POS và ca trong một transaction, sử dụng khóa chống chạy trùng cho phần lịch sử. Các thao tác tài khoản, điểm, kho và mẫu giải đi qua API thật. Seed dùng random seed 1707 cho tên hội viên.

Bốn danh mục gắn sản phẩm là các danh mục Flyway có sẵn. Hai danh mục mặc định khác vẫn có trong hệ thống. 1.200 dòng lịch sử dùng SKU không theo dõi tồn để tránh tạo giao dịch kho giả. Ca mở có một giao dịch bán mặt hàng theo dõi kho, một đơn nháp và một chuyển khoản chờ xác nhận. Lịch sử giải 30 ngày, re-entry lịch sử và thưởng giải chưa được seed. Không tìm thấy UI in/in lại vé Buy-in hoặc Re-entry trong mã frontend hiện tại.
