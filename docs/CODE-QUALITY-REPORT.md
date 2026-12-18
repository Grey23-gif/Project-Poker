# Chất lượng mã nguồn · Phase 7F

Oxlint giảm từ 17 cảnh báo xuống 0. Đã bỏ 16 import thừa trong năm màn hình và đổi vòng lặp sinh token sang Object.keys vì chỉ dùng tên biến CSS. TypeScript tiếp tục kiểm tra toàn bộ src, kể cả các module chỉ được kiểm thử lịch sử tham chiếu.

Đã gỡ năm khai báo dependency trực tiếp không có import trong app, route, config hoặc test: @hookform/resolvers, react-hook-form, zod, clsx và tailwind-merge. Recharts tiếp tục dùng clsx gián tiếp. Lockfile cập nhật bằng npm uninstall offline.

Đã loại khỏi Frontend/src bốn module không có tham chiếu sau khi đối chiếu import tĩnh, dynamic import, route và scripts: BackgroundEditor.tsx, FinalizeTournamentModal.tsx, RegistrationEndModal.tsx và TournamentHistory.tsx. Bốn component nằm trong features/poker-tours. Bản working tree trước khi gỡ nằm ở Backend/.local/7f-retired để bảo toàn nội dung chưa commit.

Các script SSR lịch sử còn nạp fixtures, pointsStore, tournament stores và tournamentRepository. verify-ui.mjs đọc cả posStore, shiftStore và types/report.ts theo manifest hash. Giữ các tệp này để kiểm tra lịch sử. Điểm vào main.tsx chỉ dùng authStore trong nhóm stores. Dữ liệu tài chính đến từ Spring; browser lưu ý định retry kèm idempotency key để khôi phục thanh toán. Đăng xuất xóa query cache; generation kiểm tra cả response đầu và response sau refresh.
