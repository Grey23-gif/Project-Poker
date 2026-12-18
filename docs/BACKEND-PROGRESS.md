# Tiến độ backend PJ-Poker

## Phase 6 — Reports, Dashboard & Analytics (COMPLETED & VERIFIED)

Phase 6 hoàn thiện Dashboard quản trị & hội viên cùng 9 nhóm báo cáo tài chính, vận hành và xuất CSV an toàn sử dụng trực tiếp PostgreSQL Aggregation/CTE/Window Functions:

- **Migration & Tối ưu SQL**: `V11__reporting_indexes.sql` bổ sung 4 index nhẹ hỗ trợ truy vấn khoảng ngày (`ix_payments_confirmed_effective_at`, `ix_orders_paid_status_time`, `ix_inventory_tx_created_op`, `ix_shifts_opened_at_business`), giữ nguyên **27 bảng nghiệp vụ** (không tạo bảng thống kê hay Materialized View dư thừa). Tổng cộng **11 migrations (`V1`–`V11`)**.
- **API & Bảo mật**: Thêm **20 endpoints** (`DashboardController` 2, `RevenueReportController` 5, `PaymentAndShiftReportController` 3, `ProductAndInventoryReportController` 6, `ClubActivityReportController` 4) nâng tổng số lên **127 REST API endpoints**. Tách biệt rõ `REPORT_VIEW` (`!PLAYER`) và `REPORT_EXPORT`, tách riêng `/dashboard` và `/dashboard/player`, ẩn `phone`/`email`/`username`, chuẩn hóa múi giờ `Asia/Ho_Chi_Minh` half-open `[from, to)`, phân bổ giảm giá cấp đơn chính xác từng VND, và chống CSV Formula Injection.
- **Kiểm thử & Xác minh (26/11/2026)**: `.\mvnw.cmd clean verify` đạt **51/51 tests passed, 0 failed, 0 skipped** trên PostgreSQL 17 Testcontainers (gồm unit test timezone/CSV/zero-comparison + integration test đối chiếu đa API/timezone/EXPLAIN ANALYZE/RBAC/export permission). Kiểm thử Docker Compose (`dev` & `prod`) + đối chiếu `psql` thành công. Xem [Báo cáo & Dashboard](REPORTS-AND-DASHBOARD.md), [Từ điển KPI](REPORTING-DATA-DICTIONARY.md), [Thiết kế truy vấn](REPORTING-QUERY-DESIGN.md), [Báo cáo kiểm thử Phase 6](PHASE-6-TEST-REPORT.md) và [Handover](HANDOVER.md).

## Phase 5 — Quản lý Giải đấu, Đồng hồ & Điểm hội viên (COMPLETED & VERIFIED)

Hoàn thiện mẫu giải đấu, phiên với `template_snapshot`, đồng hồ DB-backed (`Clock`), tham gia giải tích hợp ghế bàn, chia thưởng `0.01 PTS`, duyệt điểm bất biến, và Leaderboard (`V10`, 39 endpoints mới, tổng 107 endpoints, 44/44 tests, Docker restart verified). Xem [Quản lý giải đấu](TOURNAMENT-MANAGEMENT.md), [Thiết kế đồng hồ](TOURNAMENT-CLOCK-DESIGN.md), [Thiết kế điểm & BXH](POINT-TRANSACTION-DESIGN.md) và [Báo cáo kiểm thử Phase 5](PHASE-5-TEST-REPORT.md).

## Phase 4 — POS, Thanh toán, Quản lý ca & Xếp ghế bàn (COMPLETED)

Quản lý ca + đối soát tiền mặt, POS checkout (`CASH` & `BANK_TRANSFER` xác nhận thủ công), sổ kho `POS_SALE`, xếp/chuyển/trả ghế bàn (`V9`, 24 endpoints, 35/35 tests). Xem [POS & Ca](POS-AND-SHIFT.md), [Luồng thanh toán](PAYMENT-FLOW.md), [Thiết kế giao dịch](TRANSACTION-DESIGN.md) và [Báo cáo kiểm thử Phase 4](PHASE-4-TEST-REPORT.md).

## Phase 3 — Quản lý nghiệp vụ nền tảng (COMPLETED)

6 module cốt lõi (`User`, `Player`, `Category`, `Product`, `Inventory`, `Poker Table`), 30 endpoints, `V7`–`V8`.

## Phase 2 — Xác thực và phân quyền (COMPLETED)

Auth JWT + Refresh Rotation + Reuse Detection + CSRF + CORS + RBAC + Rate Limiting (14 endpoints, `V1`–`V6`).

## Phase 1 — Foundation (COMPLETED)

Java 21, Spring Boot 3.5.16, PostgreSQL 17, Flyway, Docker Compose, Swagger (dev/test), Actuator.


## Phase 7A — checkpoint 2026-11-26

Frontend đã tích hợp 7 endpoint auth và GET/PATCH /users/me/profile. Regression backend 51/51, Chrome E2E 2/2 trên Compose và PostgreSQL 17 riêng. Đã thử riêng Tournament Clock qua restart. Đọc PHASE-7-TEST-REPORT.md, FRONTEND-INTEGRATION.md và API-INTEGRATION-MATRIX.md để tái lập.

Bước kế tiếp là 7B. Bắt đầu tại AccountListPage, AccountFormModal và RoleMatrixPage. Tách users/roleConfigs khỏi authStore, thay bộ lọc local bằng query phân trang, dùng mutation có kiểm tra ACCOUNT_MANAGE. Form tạo tài khoản cần mật khẩu thực; điểm mở đầu hiện nhập trực tiếp trên UI chưa có trong hợp đồng POST /users. Tiếp tục đối chiếu player, category, product, inventory và table với UI trước khi sang 7C. Các luồng nghiệp vụ 7B–7F chưa được xác minh xuyên suốt.


### 7B — Accounts
AccountListPage và AccountFormModal dùng /users, lọc/phân trang ở PostgreSQL, role/status/reset riêng. Chờ chạy E2E.

RoleMatrixPage dùng /roles, /permissions và grants thật; kiểm tra lại /auth/me khi focus và mỗi 15 giây. Danh sách demo cho Phase 7C–7D đã tách sang legacyMembers.

7B: CoreManager từ accounts mở hồ sơ hội viên/bàn; từ POS mở sản phẩm/danh mục/kho. Các bảng dùng query phân trang và detail riêng, ledger dùng Idempotency-Key. Giỏ hàng vẫn là luồng 7C. Chờ E2E.


## 7B hoàn thành — 2026-11-26

Đã xác minh Accounts, Roles/Permissions, Profile, Players, Categories, Products, Inventory và Tables bằng Chrome, Spring Boot và PostgreSQL riêng. 35 operation mới; tổng 44/127 có caller trong UI. 20 operation của 7C, 39 của 7D và 20 của 7E còn chờ. Bốn operation phân ghế vật lý có test API từ Chrome nhưng chưa có caller UI. Mọi dòng của 7B, DTO, quyền và giới hạn có trong API-INTEGRATION-MATRIX.md và API-INTEGRATION-MATRIX-7B.md.

Kết quả cuối: Maven 51/51, unit frontend 2/2, Playwright 8/8; 0 failed/skipped. Typecheck và production build thành công; lint 45 warnings (baseline 49). Build vẫn cảnh báo chunk lớn. Lần chạy trước có timeout khi kiểm tra restore hai tab ngay sau khi chặn request để mô phỏng 401; hai tình huống hiện dùng context kiểm thử độc lập, vẫn kiểm tra hai reload đồng thời trên cùng bộ cookie. Chạy lại từ đầu qua Frontend/scripts/verify-phase7.ps1. Frontend/scripts/core-management.test.mjs chạy bằng npm run test:unit.

Các điểm vào chính: src/api/core.ts, features/accounts, features/permissions, features/auth/ProfilePage, features/core và features/pos/ProductManagementModal. authStore, pointsStore, posStore, tournamentSessionStore và legacyMembers đã tách nghiệp vụ thật khỏi projection cục bộ. Backend và V1–V11 giữ nguyên. Không có commit mới.

Bước kế tiếp khi được giao 7C: dùng danh mục/giá/tồn backend cho quầy bán hàng rồi tích hợp ca, đơn hàng và thanh toán. Không dùng ID sản phẩm từ menu local làm ID backend. Luồng điểm và các màn hình giải đấu vẫn dùng legacyMembers cho đến 7D. Chưa có so sánh ảnh tự động hoặc kiểm thử trên thiết bị di động thật.


### 7C — Ca làm việc
Mẫu ca, ca hiện hành, lịch sử, chi tiết, đối soát và mở/đóng ca đã nối ShiftController. Backend lấy nhân viên mở ca từ phiên và chặn đóng ca khi có PENDING_PAYMENT. Đang kiểm thử cùng POS.

7C — POS dùng thực đơn và đơn hàng từ máy chủ. CASH và chuyển khoản thao tác qua checkout/confirm. Lịch sử dùng query phân trang. Đã bỏ mutation mock POS và ca. Chờ Chrome và đối chiếu PostgreSQL.


## Phase 7C — POS, thanh toán và ca làm việc

20 operation có caller giao diện và được chạy qua Chrome trên PostgreSQL 17. Tổng 64/127 endpoint đã nối; còn 39 giải đấu/điểm (7D), 20 dashboard/báo cáo (7E) và 4 phân ghế vật lý chỉ có kiểm thử API.

Ca, đơn, giá, tồn kho, thanh toán và đối soát lấy từ backend. CASH đối chiếu 70.000 tạm tính, 7.000 giảm giá, 63.000 tổng thu, 37.000 tiền thừa và tồn 8. Két dự kiến và thực đếm đều 1.063.000; chênh lệch 0. Chuyển khoản dùng xác nhận thủ công với PAYMENT_CONFIRM. Chưa có cấu hình VietQR. Đơn chờ chưa ghi nhận doanh thu hoặc trừ kho.

POS và ca dùng api/pos.ts, usePosOrder.ts và usePayment.ts. posStore.ts và shiftStore.ts chỉ còn re-export dữ liệu mẫu cho Dashboard/Reports đã gắn nhãn. LocalStorage giữ payload tối thiểu và key thanh toán để phục hồi, không chứa snapshot đơn/kho/ca. Xem FRONTEND-POS-INTEGRATION.md, FRONTEND-PAYMENT-RECOVERY.md và API-INTEGRATION-MATRIX-7C.md.

Bước tiếp theo khi được giao 7D là tích hợp Tournament, Clock và sổ điểm. Phase 7E vẫn cần thay dữ liệu minh họa ở Dashboard/Reports. Dùng Frontend/scripts/verify-phase7.ps1 để kiểm chứng với hai Compose project riêng. Script dừng container khi kết thúc và giữ volume.


### 7D.1–7D.2 — Checkpoint triển khai
Mẫu và phiên giải dùng API Phase 5. Phiên đọc snapshot và kết quả backend. Clock dùng version và mốc monotonic để hiển thị giữa các lần đọc. Đang kiểm chứng trình duyệt và hoàn tất sổ điểm. Bốn API bàn vật lý giữ trạng thái chưa có giao diện điều phối riêng.

### 7D.3 — Điểm hội viên
Màn hình điểm, sổ điểm cá nhân và leaderboard dùng API Phase 5. Dashboard quản trị giữ dữ liệu minh họa chỉ đọc đến 7E. Đang chạy Chrome và đối chiếu PostgreSQL.

7D kiểm tra ảnh Clock phát hiện backend tính trùng chip Buy-in. Đã sửa phép tính tại TournamentSessionService và bổ sung assertion vào Phase5Cases. Đang xác minh phiên mới và snapshot đã chốt.


## Phase 7D — Giải đấu, đồng hồ và điểm hội viên

Frontend nối 39 operation, nâng tổng số lên 103/127. Mẫu giải, snapshot phiên, người tham gia, kết quả, đề nghị duyệt, sổ điểm và bảng xếp hạng dùng PostgreSQL. Clock polling 4 giây khi đang chạy và nội suy theo performance.now; lệnh kèm version, 409 làm mới trạng thái. Hai browser context có cùng số giây ở điểm đo, với ngưỡng 3 giây. Khởi động lại backend vẫn giữ tiến độ. Phase 7D sửa riêng phép tính Total Stack và thêm assertion trong Phase5Cases. Không đổi schema hoặc API shape.

Nguồn chính gồm api/tournaments.ts, api/points.ts, useTournamentClock.ts và các màn hình dưới features/poker-tours, features/player-points. App bỏ runtime Zustand mô phỏng. Các store cũ vẫn còn trong source, các màn hình 7D đang chạy không import chúng. Dashboard quản trị hiển thị fixture có nhãn và chuyển sang màn hình điểm thật khi thao tác.

Tài liệu bàn giao gồm API-INTEGRATION-MATRIX-7D.md, FRONTEND-TOURNAMENT-INTEGRATION.md, FRONTEND-CLOCK-SYNCHRONIZATION.md, FRONTEND-POINTS-INTEGRATION.md và PHASE-7-TEST-REPORT.md. Dùng verify-phase7.ps1 để chạy ba nhóm Chrome với volume riêng. Ảnh Clock và Leaderboard ở Backend/.local/7d-visual.

Phạm vi còn lại gồm 20 operation báo cáo và dashboard của 7E. Bốn operation phân ghế có backend, đã kiểm thử API và chờ giao diện điều phối riêng. 7E có thể bắt đầu từ dữ liệu minh họa trong AdminDashboard và RevenueReportPage khi được giao.


## Phase 7E.1 và 7E.2 — 2026-11-27

Dashboard quản trị, cổng hội viên và các báo cáo đã dùng dữ liệu Spring. Frontend giữ các biểu đồ/khu vực cũ và bổ sung chi tiết dưới route báo cáo hiện tại. Baseline Maven 51/51, unit 4/4, typecheck và build đạt. Baseline Chrome có lỗi ở nhóm core trong lượt chạy đầu, cần xác minh hồi quy trên project QA sạch. 7E.3 kiểm tra bốn CSV, đối soát PostgreSQL, quyền, ngày nghiệp vụ và cache. Xem [ma trận 7E](API-INTEGRATION-MATRIX-7E.md).


### Phase 7E.3 — Xuất CSV và xác minh

Bốn tải CSV dùng client JWT/refresh hiện có. Spring khai báo CORS Content-Disposition và sửa riêng export tồn kho để dùng giới hạn 10.000 dòng, tách khỏi phân trang 100 dòng của API danh sách. Chrome đã đối chiếu số liệu fixture với PostgreSQL, gồm 185.000 VND doanh thu và 2 đơn đã trả. Suite báo cáo đã xác minh giao diện, bốn file tải xuống và quyền trên Chrome. Lệnh tái lập là ./Frontend/scripts/verify-phase7.ps1 -Suite reports.

## Phase 7E hoàn thành — 2026-11-27

Dashboard quản trị, cổng hội viên, báo cáo doanh thu/thanh toán/ca/sản phẩm/kho/câu lạc bộ và bốn CSV đã dùng 20 API Phase 6. Tổng 123/127 operation có UI. Bốn API phân ghế đã được kiểm tra trực tiếp từ trình duyệt ở 7B và chưa có UI. OpenAPI vẫn có 127 operation, PostgreSQL có 11 migration và 27 bảng nghiệp vụ.

Backend chỉ sửa giới hạn xuất tồn kho và expose Content-Disposition trong CORS. Frontend dùng cache theo tài khoản và filter, xóa khi logout hoặc đổi quyền, làm mới các nhóm báo cáo liên quan khi có mutation. Dashboard và Reports bỏ fixture từ initialData, posStore và shiftStore.

Kết quả cuối gồm Maven 51/51, frontend unit 7/7, Chrome hồi quy 15/15 và Chrome 7E 8/8. Các lượt chạy đạt có 0 failed và 0 skipped. Typecheck và production build đạt, lint còn 17 cảnh báo có sẵn. Dữ liệu kiểm thử được tạo trên các Compose project QA riêng.

Bàn giao Phase 7F với kiểm thử hình ảnh tự động đa viewport, rà soát store/fixture legacy chưa dùng và cảnh báo bundle Vite. Tài liệu chi tiết ở [ma trận 7E](API-INTEGRATION-MATRIX-7E.md), [báo cáo kiểm thử](PHASE-7-TEST-REPORT.md), [Dashboard](FRONTEND-DASHBOARD-INTEGRATION.md) và [Reports](FRONTEND-REPORTS-INTEGRATION.md).

## 7F.1 và 7F.2 · 27/11/2026

Đã ghi baseline, gỡ ba dependency trực tiếp và bốn module không tham chiếu, xử lý 17 cảnh báo, tách route và đưa tick đồng hồ về phần hiển thị số. Xem PHASE-7F-BASELINE.md và CODE-QUALITY-REPORT.md. Tiếp tục đối chiếu ảnh, bản vá Maven và các suite Chrome trên Compose riêng.

### 7F.3 · Bảo mật và UI

Maven sau vá đạt 51/51. Quét lại 140 tọa độ còn hai advisory Spring MVC với điều kiện tác động được phân tích trong SECURITY-REVIEW-FINAL.md. Browser baseline đủ 64 ảnh. Báo cáo trên điện thoại tràn ngang 2 px tại bộ lọc ca; đã giới hạn chiều rộng label. Chạy lại verify-quality.ps1 -Stage after và verify-phase7.ps1 trên bản cuối.

## Phase 7F hoàn thành · 27/11/2026

51 Maven, 7 unit frontend và 24 Chrome đạt, 0 lỗi và 0 bỏ qua trong lượt hồi quy cuối. QA prod đạt 64 trường hợp deep link/viewport. npm ci build độc lập khớp 39 checksum. OpenAPI 127, UI 123, bốn API phân ghế kiểm thử trực tiếp. PostgreSQL 27 bảng, 11 migration. Đã loại bốn module khỏi src và năm khai báo dependency trực tiếp. Xem PHASE-7F-TEST-REPORT.md, VISUAL-REGRESSION-REPORT.md, SECURITY-REVIEW-FINAL.md. Khi được duyệt sang Phase 8, chốt cách xử lý hai advisory Spring MVC và kiểm tra domain/TLS, proxy, pooling, backup/restore, rollback theo PRODUCTION-READINESS-CHECKLIST.md.

## Phase 8A/8B · 28/11/2026

Production preparation local đã kiểm chứng với Boot4.1.3/Framework7.0.11, Jackson3, Springdoc3.2.1; 55 Maven + 7 frontend unit + 2 proxy + 26 Chrome = 90 regression passed, không failed/skipped. OSV/npm0, Trivy HIGH/CRITICAL0, MEDIUM106/LOW27 còn theo dõi. 127 API/27 bảng/V1–V12 giữ nguyên; không đổi giao diện hoặc nghiệp vụ.

Capacity, load, 12 polling cases và encrypted backup/restore đã chạy trên QA riêng. 36 tháng344,39MiB; đối soát tiền/điểm/kho/ghế đạt. Còn lỗi tải50login:22/50HTTP500(44%), cold local64,82s và polling vượt Pages Free ở kịch bản nhiều màn hình. Vì vậy chưa production ready/không chốt0VND. Xem PHASE-8A-TEST-REPORT.md, CLOUD-CAPACITY-REPORT.md, LOAD-TEST-REPORT.md, CLOUD-COST-ESTIMATION.md. Phase8C chưa bắt đầu; không resource/billing/commit/push/deploy.

## VPS target replaces Cloud Run — implementation in progress

New production target is one Ubuntu24.04 VPS with Nginx serving React and proxying Spring to internal PostgreSQL17. Config and operational scripts are in deploy/vps; Frontend image built, QA Compose is starting. Full-stack benchmark and remaining checks are pending; see PHASE-8-TEST-REPORT.md. No real VPS connection/deployment performed.
