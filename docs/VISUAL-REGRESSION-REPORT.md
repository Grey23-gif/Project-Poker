# Kiểm tra giao diện và responsive

Đã chụp và đối chiếu 64 cặp PNG ở 1920×1080, 1366×768, 768×1024 và 390×844. Chrome thật, Vite preview từ dist, Spring prod, secure cookie và PostgreSQL riêng. Dùng cùng dữ liệu nghiệp vụ, cùng thứ tự thao tác, timezone Việt Nam, giờ trình bày cố định, reduced-motion và chờ font. ID và thời gian do Backend cấp tiếp tục thay đổi giữa hai DB.

| Màn hình | Kết quả |
|---|---|
| Login, Admin Dashboard, Accounts, Permissions, Products, Inventory, POS, Tournament Management, Leaderboard, Points | 40/40 cặp dưới ngưỡng khác biệt |
| Clock, Player Dashboard, hội viên, ca | 16 cặp khác ở UUID trong breadcrumb/hồ sơ, mã hội viên xuống dòng, giờ mở ca hoặc vị trí cột phụ thuộc độ dài nội dung |
| Payment modal | 3 cặp dưới ngưỡng; mobile khác ở nền POS phía sau overlay. Đã xem cả ảnh trước/sau, vị trí dialog và hai nút xác nhận/đóng vẫn hiển thị |
| Revenue reports | 3 cặp dưới ngưỡng; mobile thu chiều rộng bộ lọc ca. Tràn ngang của document từ 2 px xuống 0 |

**Kết quả.** 46/64 cặp có 0 pixel vượt ngưỡng lệch 24 trên bất kỳ kênh RGB. 18 cặp được khoanh vùng và xem lại, không tự chấp nhận ảnh mới làm chuẩn. Sau sửa, 64/64 lượt có document.scrollWidth bằng chiều rộng viewport. Bảng dữ liệu rộng vẫn có vùng cuộn riêng. Đã kiểm thử Tab từ username đến password, focus trong dialog thanh toán, Escape để đóng dialog, mở sidebar bằng Enter và trả focus sau Escape trên tablet/mobile. Loading và retry/error xuất hiện trong các suite nghiệp vụ. Kiểm thử này chưa phải đánh giá WCAG đầy đủ hoặc thử nghiệm cảm ứng bằng thiết bị vật lý.

**Tái lập.** Từ Frontend chạy npm.cmd run build và lưu một bản dist chưa sửa ở Backend/.local/7f-baseline-dist trước khi tối ưu. Chạy scripts/verify-quality.ps1 -Stage before rồi -Stage after với hai bản build tương ứng. Lệnh node scripts/compare-quality.mjs tạo comparison.json; -Stage interaction chạy riêng kiểm thử bàn phím. PNG, số liệu và vùng khác biệt nằm ở Backend/.local/7f-visual. Ảnh Phase 7E chỉ có một số màn hình desktop; không có bộ 64 ảnh thiết kế trước Phase 7 để kết luận giống từng pixel với bản thiết kế ban đầu.

Bộ so sánh đã review ở trên được lưu nguyên tại after-measurement và reviewed-comparison.json. Font Inter/JetBrains Mono được tải theo cấu hình Google Fonts hiện có; trình duyệt đợi document.fonts.ready. Chưa xác minh các domain ngoài hoạt động ở mọi mạng triển khai.

Lượt xác nhận cuối chạy lại 64 deep link/viewport với kiểm tra pathname, overflow và focus. Đều đạt. Có 18 vùng khác so với baseline; modal mobile khớp ở lượt này. Login laptop lệch 145/1.049.088 pixel tại viền chữ. Đã kiểm tra ảnh cắt, nội dung và vị trí khớp; công cụ so sánh chỉ nhận đúng SHA-256 của cặp Login đã xem. Một cặp ảnh khác sẽ yêu cầu review lại.
