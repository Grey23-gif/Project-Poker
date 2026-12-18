# PJ-Poker Backend Handover (Phase 6 -> Phase 7)

**Checkpoint gần nhất** nằm ở cuối tài liệu. Đối chiếu kết quả 7B trong PHASE-7-TEST-REPORT.md.

Ngày bàn giao: 2026-11-26  
Trạng thái hiện tại: **Phase 6 COMPLETED & VERIFIED** (chưa commit Git theo quy tắc an toàn; **51/51 Maven/Testcontainers tests passed**, Docker Compose `dev` & `prod` + `psql` reconciliation verified).

## 1. Tiến độ các phase đã hoàn thành

- **Phase 1 (Foundation)**: Committed `230a1ca`.
- **Phase 2 (Auth & RBAC)**: Staged trong Git index (`V1`–`V6`, 14 endpoints, 21 tests).
- **Phase 3 (Core Management)**: Hoàn tất (`V7`–`V8`, 30 endpoints; 29 tests).
- **Phase 4 (POS, Payment, Shift & Seat Assignment)**: Hoàn tất (`V9`, 24 endpoints; 35 tests).
- **Phase 5 (Tournament Management, Clock, Player Points & Leaderboard)**: Hoàn tất (`V10`, 39 endpoints; 44 tests).
- **Phase 6 (Reports, Dashboard & Analytics)**: Hoàn tất (`V11`, 20 endpoints mới; tổng **127 REST API endpoints**, **27 bảng**, **11 migrations `V1`–`V11`**, **51/51 tests passed**).

## 2. Thành phần mới trong Phase 6

- **Migration**: [V11__reporting_indexes.sql](file:///D:/PJ-Poker/Backend/src/main/resources/db/migration/V11__reporting_indexes.sql) (4 index tối ưu range query, không tạo bảng/view thừa).
- **Package `com.pokercafe.report`**: `ReportModels.java`, `ReportQuerySupport.java`, `CsvExporter.java`, `RevenueAndPaymentReportService.java`, `RevenueReportController.java` (5 endpoints), `ShiftReportService.java`, `PaymentAndShiftReportController.java` (3 endpoints), `ProductAndInventoryReportService.java`, `ProductAndInventoryReportController.java` (6 endpoints), `ClubActivityReportService.java`, `ClubActivityReportController.java` (4 endpoints), `DashboardService.java`, `DashboardController.java` (2 endpoints).
- **Security**: `SecurityConfig.java` mở matcher và `401` entry-point cho `/api/v1/dashboard/**` và `/api/v1/reports/**`, bảo vệ bằng `!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')` (riêng CSV export đòi hỏi thêm `REPORT_EXPORT`) và `hasRole('PLAYER')` cho `/dashboard/player`.
- **Tests**: `ReportMathAndCsvTest.java` (3 unit tests), `Phase6Cases.java` (4 integration/reconciliation/timezone/EXPLAIN/CSV security suites trong `AuthIntegrationTest`), cập nhật `FoundationTest.java` (`V1`–`V11`, 4 index `V11`, `/api/v1/reports/revenue` `401` vs `/api/v1/analytics/future` `403`).
- **Docs**: `REPORTS-AND-DASHBOARD.md` (kèm bảng mapping FE -> Store -> API cho Phase 7), `REPORTING-DATA-DICTIONARY.md`, `REPORTING-QUERY-DESIGN.md`, `PHASE-6-TEST-REPORT.md`, cập nhật `API-CONTRACT.md`, `DATABASE.md`, `BUSINESS-RULES.md`, `PERMISSION-MATRIX.md`, `BACKEND-PROGRESS.md`, `Backend/README.md`, `AGENTS.md`, `HANDOVER.md`.

## 3. Quy tắc & Giới hạn nghiệp vụ cần nắm trước Phase 7 (Frontend Integration)

1. **Nguồn doanh thu duy nhất**: Chỉ `orders.status IN ('PAID','COMPLETED') AND payments.status = 'CONFIRMED'` lọc theo `COALESCE(confirmed_at, paid_at, created_at)` trong `Asia/Ho_Chi_Minh`. Không tính `DRAFT`, `PENDING_PAYMENT`, `CANCELLED`, `opening_cash`, hay tiền thừa trả khách.
2. **Phân bổ giảm giá & Giới hạn danh mục lịch sử**: Giảm giá cấp đơn được phân bổ về `order_items` bằng largest-remainder `+1 VND` để tổng doanh thu danh mục/sản phẩm bằng đúng tổng doanh thu cấp đơn. Bảng `order_items` lưu snapshot `product_name` và `unit_price` nhưng không lưu `category_code` lịch sử, nên báo cáo theo danh mục dùng `products.category` hiện tại.
3. **Export XLSX / PDF ở Frontend**: Backend xuất CSV chuẩn UTF-8 + BOM chống Formula Injection (`REPORT_EXPORT`). Nếu Frontend giữ nút xuất XLSX/PDF nội bộ, có thể lấy dữ liệu từ API JSON rồi kết xuất hoặc gọi trực tiếp `/reports/*/export` cho CSV.
4. **Giới hạn phạm vi truy vấn**: `fromDate..toDate` tối đa `366` ngày; CSV export tối đa `10,000` dòng mỗi lần (`422` nếu vượt).
5. **`Content-Type` khi POST rỗng**: Khi Frontend/client gửi POST tới các endpoint `@RequestBody(required = false)` (`/approve`, `/end`, `/close-buy-in`, ...), luôn gửi `Content-Type: application/json` với body `{}` để tránh HTTP `415`.

## 4. Nhiệm vụ tiếp theo — Phase 7 (Frontend Integration)

1. Kết nối toàn bộ `Frontend/src` với 127 REST API endpoints thực tế của Backend (`/api/v1/*`), thay thế Zustand mock stores (`authStore`, `posStore`, `shiftStore`, `tournamentTemplateStore`, `tournamentSessionStore`, `pointsStore`, `reports`).
2. Triển khai Auth interceptor (JWT Bearer + CSRF cookie `X-XSRF-TOKEN` + Refresh Token Rotation đồng bộ giữa nhiều tab).
3. Kiểm thử E2E kết nối Frontend ↔ Backend ↔ PostgreSQL.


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

## Phase 7G · Demo UAT local

Demo dùng Compose pjpoker-demo, database pjpoker_demo và Vite localhost:15188. Seed hiện có 105 tài khoản, 100 hội viên, 20 sản phẩm, 8 mẫu giải, 1 phiên chưa chạy với 9 người đăng ký, 60 ca lịch sử và 1 ca mở. Có 1.200 hóa đơn lịch sử, đơn live và yêu cầu điểm. Lịch sử 30 ngày của giải đấu và phần thưởng giải còn thiếu. Xem DEMO-DATA-GUIDE.md, DEMO-ACCOUNTS.md và LOCAL-UAT-CHECKLIST.md.
## UAT bàn và người tham gia · Đang xác minh

TournamentSeating hiển thị bàn vật lý, sơ đồ ghế theo capacity, đăng ký/check-in atomic, chuyển và giải phóng ghế. Bảng nhóm hội viên theo toàn bộ danh sách participant. Backend cập nhật liên kết participant khi gán/chuyển ghế. Mở/đóng bàn vẫn dùng quyền ADMIN của TableController. Không có migration mới. Build, lint và 7 unit đạt; Maven và Chrome suite tournament đang chạy trên QA riêng.

### UAT bàn · Bản đã kiểm thử

Maven đạt 51/51; Chrome tournament đạt 4/4 (có bài tranh chấp ghế, chuyển bàn, Loại/Re-buy); frontend build/typecheck/lint và 7 unit đạt. Demo Backend đã cập nhật và healthy, frontend tại http://localhost:15188 tự tải mã mới. Đã kiểm tra Chrome desktop/mobile trên dữ liệu demo. Xem UAT-TABLE-PARTICIPANT-MANAGEMENT.md. Không có migration mới.

Suite auth/core cuối đạt 9/9. Tổng xác minh lượt này là 51 Maven + 7 unit + 13 Chrome = 71 bài đạt, 0 lỗi và 0 bỏ qua trong các lượt cuối. API matrix có 127 operation tích hợp.

## UAT sơ đồ oval và hủy đăng ký · 28/11/2026

V12 bổ sung hủy mềm participant, loại bản ghi hủy khỏi các query nghiệp vụ. DELETE participant nhận lý do, cho phép hủy running/paused chỉ khi chứng minh chưa check-in hoặc chỉnh sửa. Chi tiết trong UAT-OVAL-DRAG-CANCELLATION.md. Các kiểm thử đang được xác minh trên Compose QA riêng.

## UAT oval và hủy đăng ký hoàn tất

52 Maven, 7 unit và 26 Chrome đã qua. V12 đã áp dụng ở demo và local cũ; migration tiếp theo V13. Demo chạy localhost:15188. Quy tắc hủy mềm, file sửa, khả năng cảm ứng mô phỏng và bằng chứng ở UAT-OVAL-DRAG-CANCELLATION.md.

## Phase 8A checkpoint — 28/11/2026

See PHASE-8-PLAN.md. Backend now uses coordinated Spring Boot 4.1.3, Framework 7.0.11, Jackson 3 and Springdoc 3.2.1. Fresh Maven verify: 55/55, no skips; OSV runtime: zero; npm audit: zero. Signed fixed-origin Pages proxy has 2 passing protocol tests. Container scan, Chrome full regression and two-instance production HTTPS simulation are still running; do not claim 8A complete or begin cloud deployment. QA evidence: Backend/.local/phase8, project pj8qa4b80a9f8. Preserve its volume and all demo/local volumes. No 8B capacity result exists yet. Next migration V13; no schema modifications in 8A. Root repository resolves D:/ and Frontend is nested Git: CI location/source root must be reconciled before activation.

## Phase 8A/8B — checkpoint cuối 28/11/2026

8A local preparation hoàn tất: Boot 4.1.3/Framework 7.0.11, 90 regression tests passed (55 Maven + 7 unit + 2 proxy + 26 Chrome), 0 failed/skipped trong regression. OSV/npm 0; container 0 HIGH/CRITICAL, còn 106 MEDIUM/27 LOW. Xem PHASE-8A-TEST-REPORT.md. Endpoint 127, business tables 27, migrations 12. Không có migration mới.

8B đã đo nhưng còn release blockers: capacity 1/6/12/24/36 tháng 19,73/66,21/123,52/231,40/344,39 MiB; cohort cuối sáu đối soát đều 0 lỗi. Tải nghiệp vụ 5/10/20/50 user 0 unexpected error, nhưng p95 ở 50 là 7,57s. Authentication burst 50 trả 28 HTTP200 và 22 HTTP500 (44%) vì Hikari acquisition timeout; giữ kết quả failed. 12 case polling đều không lỗi, 1 SELECT clock + 1 SELECT user/session mỗi request. Heap max595,5MiB, peak cgroup394,71MiB; cold startup local64,82s. Backup AES-GCM/restore/tamper rejection và runtime/migration identity riêng đã kiểm chứng. Xem LOAD-TEST-REPORT.md, DATABASE-CAPACITY-PLANNING.md và CLOUD-COST-ESTIMATION.md.

Evidence root Backend/.local/phase8; QA project pj8qa4b80a9f8; cohort hợp lệ phase8capacity_bd09a3cb; database restore phase8restore_fe43f6a9. Lượt capacity đầu phase8qa có 500 historical-seat overlap do giả định calendar month; đã giữ lại, không dùng để kết luận capacity integrity. Cohort mới dùng kỳ 30 ngày liên tiếp, 0 overlap. Các API load dùng phase8qa, sau load kiểm tra tiền/ledger/active seats đều 0 sai lệch. Không xóa bất kỳ database/volume nào.

Next action chỉ khi được giao tiếp: chốt SLO và sửa/giới hạn burst login, kiểm chứng min0/cold-start/client timeout, giảm request budget trước Pages Free, giải quyết Git root D:/ + nested Frontend, rồi xin/nhận ủy quyền riêng cho 8C. Chưa tạo cloud resource/billing/deploy. Hướng dẫn account, config, CI, migration và backup nằm trong DEPLOYMENT-GUIDE.md và CI-CD-GUIDE.md. Hosted TLS/session pooler/Functions CPU/WIF/real billing chưa được đo. Demo và local cũ giữ nguyên dữ liệu và image đang chạy; Phase8 image chỉ chạy trên QA. Secret QA không được đọc ra hoặc upload chung artifacts.

## VPS supersedes cloud plan — current checkpoint

User now requests one Ubuntu24.04 VPS2CPU/4GB/35GB with Nginx/React/Spring/PostgreSQL17. Cloud Run, Cloudflare and Neon deployment instructions are historical and must not be executed. deploy/vps contains Compose, nginx.conf, env template and manage.sh. Frontend/Dockerfile builds production dist and verifies CSP hash. Image pj-poker-frontend:vps built successfully. VPS QA project pj-vps-qa uses new volume/cports15080+15443 and is starting. Root/nested Git boundaries remain unchanged. No SSH, deployment, commit/push or volume deletion authorized/performed.

Next: finish startup/HTTPS test, trusted IP spoof and throttle, full regression, Git/source secrets audit, constrained all-stack resource benchmark, restore/rollback drill, CI review. Docs VPS-DEPLOYMENT-GUIDE.md and PHASE-8-TEST-REPORT.md explicitly mark unfinished items. Previous1CPU benchmark is not valid evidence for entire VPS. Current publish workflow is manual GHCR preparation; no SSH deployment implemented/executed yet.

VPS QA latest: nginx -t passed, HTTPS /login and /api/v1/auth/csrf200, Swagger404; app/db have no published ports. Explicit network10.88.30/24. Fresh Maven session92151 and Chrome session60984 running; logs Backend/.local/vps-qa. Chrome rerun uses COMPOSE_FILE backend compose + ignored regression-network.yml(10.88.31/24), because automatic Docker pools exhausted; never remove old networks/volumes to fix. Continue full VPS work; current task is not complete.
