# AGENTS.md — Hướng dẫn cho AI Agent làm việc trên PJ-Poker

## Tổng quan dự án

- **Workspace**: `D:\PJ-Poker`
  - `Backend/`: Java 21, Spring Boot 4.1.3, Maven Wrapper (`mvnw.cmd`), PostgreSQL 17, Flyway, Spring Security (JWT HS256 + Refresh Rotation + CSRF), Spring Data JPA / JdbcTemplate, Testcontainers, Docker Compose.
  - `Frontend/`: React, TypeScript, Vite, Tailwind CSS, Zustand. Các luồng Phase 7A–7E dùng API Spring và cache theo tài khoản.
  - `docs/`: Tài liệu kiến trúc, hợp đồng API, DB, bảo mật, kiểm thử và bàn giao.
- **Tham chiếu legacy (chỉ đọc)**: `D:\PokerSystem` (tuyệt đối không chỉnh sửa).

## Quy tắc kiến trúc & an toàn

1. **Không sửa migration đã áp dụng (`V1`–`V12`)**: Mọi thay đổi schema mới phải dùng migration tiếp theo (`V13__...sql`).
2. **Phong cách triển khai Backend**:
   - Package-by-feature dưới `com.pokercafe.*`.
   - Các controller nghiệp vụ dùng `JdbcTemplate` + `CoreQueries` (phân trang `0`, size `1..100`, sort allowlist) + `record` DTO + Jakarta Bean Validation (`fail-on-unknown-properties=true`).
   - Không tạo trùng controller, service, endpoint hay bảng.
   - Mọi mutation phải nằm trong `@Transactional`, giữ thứ tự khóa toàn cục chống deadlock (`shifts -> orders -> payments -> products`, `tournament_sessions -> tournament_clock_states / tournament_participants -> table_assignments -> poker_tables -> player_profiles`, `point_requests -> tournament_sessions -> player_profiles` theo UUID tăng dần), và ghi `SecurityAudit.record(...)` trong cùng transaction.
3. **Bảo mật**:
   - Không hardcode secrets; cấu hình qua biến môi trường (`JWT_SECRET`, `DB_PASSWORD`, v.v.).
   - Giữ nguyên cơ chế deny-by-default trong `SecurityConfig.java`: khi thêm route mới phải khai báo rõ matcher + `401` entry-point ở `SecurityConfig` và bảo vệ bằng `@PreAuthorize` trên controller/method.
   - Không tắt test, không dùng `git reset --hard`, `git clean -fd`, `git restore` hoặc tự động commit/push khi chưa được yêu cầu.

## Lệnh kiểm thử chuẩn

Từ `D:\PJ-Poker\Backend` (yêu cầu Docker Desktop đang chạy ở chế độ Linux cho Testcontainers):

```powershell
.\mvnw.cmd clean verify
```

## Trạng thái tiến độ

- **Phase 1 (Foundation)**: COMPLETED.
- **Phase 2 (Auth & RBAC)**: COMPLETED (14 endpoints, `V1`–`V6`).
- **Phase 3 (Core Management — User, Player, Category, Product, Inventory, Table)**: COMPLETED (30 endpoints mới, `V7`–`V8`).
- **Phase 4 (POS, Payment, Shift Management & Seat Assignment)**: COMPLETED & VERIFIED (24 endpoints mới, `V9`, 27 bảng, 68 tổng endpoints, 35/35 tests passed).
- **Phase 5 (Tournament Templates/Sessions/Clock/Participants & Player Points/Leaderboard)**: COMPLETED & VERIFIED (39 endpoints mới, `V10`, 27 bảng, 107 tổng endpoints, 44/44 Maven/Testcontainers tests passed, đã xác minh Docker Compose `dev` & `prod` + restart giữa giải + đối chiếu `psql`).
- **Phase 6 (Reports, Dashboard & Analytics)**: COMPLETED & VERIFIED (20 endpoints mới, `V11` với 4 reporting indexes, 27 bảng, 127 tổng endpoints, 51/51 Maven/Testcontainers tests passed, đã xác minh Docker Compose `dev` & `prod` + đối chiếu PostgreSQL `psql` + CSV Formula Injection defense).
- **Phase 7 (Tiếp theo)**: Frontend Integration (kết nối `Frontend/src` với 127 API `/api/v1/*`, đồng bộ JWT/Refresh/CSRF giữa tab, E2E verification). Đọc `docs/HANDOVER.md`, `docs/REPORTS-AND-DASHBOARD.md`, `docs/REPORTING-DATA-DICTIONARY.md` và `docs/API-CONTRACT.md` trước khi bắt đầu.


## Phase 7A

Phase 7A đã có checkpoint. Đọc docs/PHASE-7-TEST-REPORT.md, docs/FRONTEND-INTEGRATION.md và docs/API-INTEGRATION-MATRIX.md trước khi tiếp tục 7B.


## Phạm vi bàn giao 7B

Dùng Frontend/src/api/core.ts cho query và mutation quản trị, Frontend/src/features/core cho hội viên, danh mục, kho và bàn. Auth store không giữ danh sách tài khoản. Giữ dữ liệu giải đấu giả lập tách khỏi PostgreSQL. Danh sách endpoint, permission và giới hạn UI ở docs/API-INTEGRATION-MATRIX-7B.md. Chạy cả Maven regression và Frontend/scripts/verify-phase7.ps1 khi sửa luồng này.

## Checkpoint 7C

POS, đơn, thanh toán và ca dùng các query trong Frontend/src/api/pos.ts và API backend Phase 4. Đọc docs/FRONTEND-PAYMENT-RECOVERY.md trước khi sửa checkout hoặc confirm. Giữ bảo vệ idempotency trên cả browser và PostgreSQL. Chạy Frontend/scripts/verify-phase7.ps1 từ workspace để kiểm thử regression và POS trong các Compose project riêng.


## Checkpoint 7D

Tournament và Points dùng Frontend/src/api/tournaments.ts, Frontend/src/api/points.ts và useTournamentClock. Đọc docs/FRONTEND-CLOCK-SYNCHRONIZATION.md trước khi sửa đồng hồ. Chạy bộ kiểm thử bằng ./Frontend/scripts/verify-phase7.ps1 hoặc chọn -Suite tournament. Chỉ sử dụng Compose QA với dữ liệu riêng.


## Checkpoint 7E

Dashboard và báo cáo dùng Frontend/src/api/reports.ts và API Spring Phase 6. Đọc docs/FRONTEND-REPORTS-INTEGRATION.md và docs/API-INTEGRATION-MATRIX-7E.md trước khi sửa filter hoặc export. Chạy ./Frontend/scripts/verify-phase7.ps1 -Suite reports kiểm thử Chrome và đối soát PostgreSQL QA.

## Kiểm chứng Phase 7F

Phase 7F dùng Maven Wrapper, npm run typecheck/build/lint/test:unit, Frontend/scripts/verify-phase7.ps1 và Frontend/scripts/verify-quality.ps1. Trước khi thay dependency hoặc layout, đọc docs/SECURITY-REVIEW-FINAL.md, docs/PERFORMANCE-OPTIMIZATION-REPORT.md và docs/VISUAL-REGRESSION-REPORT.md. QA dùng DB riêng.

## UAT 28/11/2026

V12__participant_cancellation.sql đã được áp dụng cho demo. Lượt đăng ký hủy lưu mềm trong tournament_participants; query nghiệp vụ chỉ dùng cancelled_at IS NULL. Migration tiếp theo thực tế là V13. Đọc docs/UAT-OVAL-DRAG-CANCELLATION.md trước khi sửa cancellation hoặc thống kê participant.

## Phase 8A/8B — 28/11/2026

Đọc docs/PHASE-8A-TEST-REPORT.md, docs/CLOUD-CAPACITY-REPORT.md, docs/LOAD-TEST-REPORT.md và docs/CLOUD-COST-ESTIMATION.md trước khi tiếp tục. Boot 4.1.3/Framework 7.0.11/Jackson 3/Springdoc 3.2.1 đã qua 55 Maven + 7 frontend unit + 2 proxy + 26 Chrome = 90 regression tests. 127 API, 27 bảng, V1–V12; không sửa migration đã áp dụng, tiếp theo V13. Pages Function ký proxy HMAC, Cloud Run serving phải bật PROXY_AUTH_ENABLED=true, tắt bootstrap và Flyway sau controlled migration.

Capacity 36 tháng 344,39 MiB và các đối soát đạt. Tải nghiệp vụ 5/10/20/50 user không lỗi ngoài conflict dự kiến, nhưng 50 login đồng thời thất bại 22/50 (HTTP 500 vì Hikari wait). Không tuyên bố production ready hoặc bỏ qua lỗi này. Cold start local khoảng 65 giây; mục tiêu 0 VND chưa phù hợp polling UI hiện tại. Không tự sửa auth architecture/hạ BCrypt/tăng pool để che số liệu. Phase 8C chưa được ủy quyền: không tạo cloud resource, bật billing, deploy, commit/push. Git root hiện D:/ và Frontend nested Git, cần giải quyết boundary trước bật CI. QA secrets/evidence nằm trong Backend/.local/phase8, không công bố hay đưa lên production. Không xóa QA/demo volumes.

## Current deployment target: VPS

VPS request supersedes Cloud Run/Neon/Pages. Read VPS-DEPLOYMENT-GUIDE.md and PHASE-8-TEST-REPORT.md. Phase8 VPS is in progress; no claim of complete benchmark or readiness yet. New scripts live deploy/vps; images are built locally/CI, not on VPS. No SSH/deploy authorized.
