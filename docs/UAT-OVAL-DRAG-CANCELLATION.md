# Sơ đồ bàn oval, kéo thả và hủy đăng ký

Ghế dùng tọa độ ellipse theo capacity, bắt đầu trên đỉnh và tăng theo chiều kim đồng hồ. Mỗi ghế có số, tên người chơi và số Buy khi thuộc phiên đang xem. Ghế trống nét đứt. Bàn vật lý vẫn là trạng thái toàn quán. Sơ đồ có vùng cuộn riêng khi màn hình hẹp.

Pointer Events hỗ trợ kéo bằng chuột và ngón tay, có ngưỡng kích hoạt, pointer capture, drag preview và vùng thả hợp lệ. Thao tác gọi API assign/transfer/release hiện có, dữ liệu hiển thị giữ trạng thái server cho tới khi mutation thành công. Lỗi 409 tải lại query. Nút và modal xếp bàn/ghế thủ công tiếp tục hoạt động.

DELETE /api/v1/tournaments/{sessionId}/participants/{participantId} nhận body {reason}. TOUR_OPERATE tiếp tục là quyền bắt buộc.
- Phiên CREATED cho phép hủy lượt chưa bị loại. Client yêu cầu lý do. Để tương thích caller cũ, request không body trước khi Start dùng lý do mặc định.
- Khi RUNNING hoặc PAUSED, bắt buộc lý do, chưa check-in, chip giữ nguyên và chưa từng có audit cập nhật participant. Lượt check-in rồi bỏ check-in cũng bị chặn.
- Chặn lượt bị loại, phiên đã hoàn tất/hủy và phiên có yêu cầu thưởng bất kỳ trạng thái.
- Hủy đúng một lượt. V12 lưu cancelled_at/by/reason trên bản ghi gốc. Không xóa lịch sử vật lý.
- Trong cùng transaction, giải phóng ghế, giảm entries/remaining, uniquePlayers nếu hết lượt hợp lệ; trừ chip ban đầu và chip cấp thêm đã audit. Average Stack tiếp tục dùng công thức projection hiện có.
- Query participant, điểm thưởng, dashboard và reports chỉ tính lượt có cancelled_at IS NULL. Các unique index của lượt active/thứ hạng cũng áp dụng điều kiện này.

Lượt mới từ UI được check-in ngay. Sau khi giải đã Start, lượt này bị chặn hủy vì hệ thống chưa thể chứng minh chưa tham gia thi đấu. Thu ngân cần sửa trước khi Start hoặc sử dụng nghiệp vụ Loại khi đã thi đấu.

Các file chính gồm PokerTableDiagram.tsx, TournamentSeating.tsx, Breadcrumbs.tsx, TournamentOverview.tsx, TournamentParticipantController/Service, TournamentSessionService, SeatAssignmentService, PointService, DashboardService, ClubActivityReportService và V12__participant_cancellation.sql. Bộ test cập nhật tại Phase5Cases, FoundationTest và tournament.spec.ts.

Backend regression cuối đạt 52/52, 0 lỗi và 0 bỏ qua. Lượt đầu có 1 lỗi vì FoundationTest còn kỳ vọng 11 migration trong class đã biên dịch; đã cập nhật kỳ vọng V12 rồi chạy lại đầy đủ clean verify thành công. Frontend build/typecheck/lint và 7 unit đạt. Suite tournament ban đầu đạt 5/5. Bộ Chrome đầy đủ đang kiểm tra thêm cảm ứng mô phỏng và các module POS/báo cáo.

Chrome full regression đã qua 9 auth/core, 4 POS và 5 tournament. Bài kéo thả mới bao gồm chuột và CDP touch events của Chrome, không tăng Buy khi chuyển ghế, quay lại Chưa xếp bàn, refresh, PLAYER không được hủy, hủy mềm giữ bản ghi và thống kê trở về đúng giá trị. Bộ reports đang hoàn tất.

## Kết quả hoàn tất · 28/11/2026

- Maven clean verify đạt 52/52, 0 failed/skipped. Test hủy sau đó được chạy bổ sung 1/1 để xác minh chặn xóa lịch sử đã chốt và không tạo trùng yêu cầu thưởng.
- Toàn bộ Chrome đạt 26/26: auth/core 9, POS 4, tournament 5, reports 8. Bài kéo thả xác minh chuột và cảm ứng mô phỏng Chrome. Thiết bị cảm ứng vật lý chưa được sử dụng.
- Typecheck, production build, Oxlint (0 warning) và 7/7 Node unit đều đạt. Tổng 85 bài riêng biệt đã qua.
- Demo tại http://localhost:15188, Backend 18088 và stack local 8080 đều được cập nhật, báo healthy. V12 áp dụng thành công. Tại lúc đối soát, demo có 105 tài khoản, 1.204 hóa đơn và 11 bản ghi tham gia hiện có.
- Bằng chứng tại Backend/.local/uat-drag-final-maven.log, uat-drag-finalized.log, uat-drag-all.log, uat-oval-desktop.png và uat-oval-mobile.png.


Danh sách file triển khai và kiểm thử
- Frontend/src/features/poker-tours/PokerTableDiagram.tsx
- Frontend/src/features/poker-tours/TournamentSeating.tsx
- Frontend/src/features/poker-tours/TournamentOverview.tsx
- Frontend/src/components/layout/Breadcrumbs.tsx
- Frontend/src/api/tournaments.ts
- Frontend/tests/tournament.spec.ts
- Backend/src/main/resources/db/migration/V12__participant_cancellation.sql
- Backend/src/main/java/com/pokercafe/tournament/TournamentParticipantController.java
- Backend/src/main/java/com/pokercafe/tournament/TournamentParticipantService.java
- Backend/src/main/java/com/pokercafe/tournament/TournamentSessionService.java
- Backend/src/main/java/com/pokercafe/table/SeatAssignmentService.java
- Backend/src/main/java/com/pokercafe/point/PointService.java
- Backend/src/main/java/com/pokercafe/report/DashboardService.java
- Backend/src/main/java/com/pokercafe/report/ClubActivityReportService.java
- Backend/src/test/java/com/pokercafe/Phase5Cases.java
- Backend/src/test/java/com/pokercafe/FoundationTest.java

Đã cập nhật tài liệu API-CONTRACT, API-INTEGRATION-MATRIX, DATABASE, ERD, BUSINESS-RULES, PERMISSION-MATRIX, HANDOVER và AGENTS. Tổng endpoint giữ 127, migration tăng từ 11 lên 12, số bảng nghiệp vụ vẫn là 27.
