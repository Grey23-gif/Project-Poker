# Báo cáo Kiểm thử Phase 6 — Reports, Dashboard & Analytics

Ngày cập nhật: 2026-11-26  
Cơ sở kiểm chứng: `D:\PJ-Poker\Backend` (`.\mvnw.cmd clean verify` + Docker Compose cô lập `pjpoker_p6test`).

## 1. Tổng hợp kết quả tự động (`.\mvnw.cmd clean verify`)

Toàn bộ 7 bộ test chạy trên PostgreSQL 17 qua Testcontainers với Flyway `V1`–`V11` (sau lần chỉnh sửa code/test cuối cùng):

| Bộ test | Số test | Passed | Failed | Skipped | Ghi chú phạm vi |
|---|---:|---:|---:|---:|---|
| `AuthIntegrationTest` (`CoreApiCases` + `Phase4Cases` + `Phase5Cases` + `Phase6Cases`) | 33 | 33 | 0 | 0 | Hồi quy toàn bộ Phase 2–5 + 4 suite mới của Phase 6 |
| `FoundationTest` | 5 | 5 | 0 | 0 | Flyway `V1`–`V11`, nâng cấp `V6 -> V8 -> V9 -> V10 -> V11`, 27 bảng, 4 index báo cáo `V11`, `401` vs `403` (`/reports/revenue` vs `/analytics/future`) |
| `CoreQueriesTest` | 3 | 3 | 0 | 0 | Pagination, allowlist sort, SQL filter builder |
| `ExceptionHandlerTest` | 2 | 2 | 0 | 0 | Bean validation & JSON error handling |
| `PosPricingTest` | 2 | 2 | 0 | 0 | Tính giảm giá VND `HALF_UP` |
| `ReportMathAndCsvTest` | 3 | 3 | 0 | 0 | Cửa sổ `Asia/Ho_Chi_Minh` half-open UTC, so sánh kỳ 0 không `Infinity`/`NaN`, escape CSV & chống CSV Formula Injection |
| `TournamentMathTest` | 3 | 3 | 0 | 0 | Chia thưởng `0.01 PTS` & chiếu clock |
| **Tổng cộng** | **51** | **51** | **0** | **0** | `BUILD SUCCESS`, tạo `target/pokercafe-0.1.0.jar` |

## 2. Danh sách test case Phase 6 đã xác minh

1. **Unit Tests (`ReportMathAndCsvTest`)**:
   - Đổi `LocalDate` `Asia/Ho_Chi_Minh` sang nửa mở `[fromInstant, toInstant)` (`2026-10-15 00:00 VN = 2026-10-14T17:00:00Z`).
   - Từ chối `fromDate > toDate`, vượt `366` ngày, `groupBy` lạ, `lowStockThreshold <= 0`.
   - Kiểm chứng so sánh khi kỳ trước `0` trả `NEW_ACTIVITY` / `NO_CHANGE`, không `Infinity`/`NaN`.
   - Kiểm chứng UTF-8 BOM `\uFEFF`, escape dấu phẩy/ngoặc kép và trung hòa tiền tố `'` cho `=CMD`, `+1+1`, `@SUM`, `-cmd` trong khi vẫn giữ nguyên số âm `-500.00`.
2. **Integration, Revenue Reconciliation, Timezone & `EXPLAIN ANALYZE` (`Phase6Cases`)**:
   - `emptyWindowValidationGuardsAndExplainPlans`: cửa sổ không có dữ liệu (`1999-01-01..07`) trả `0` / `[]` / `NO_CHANGE`; từ chối SQL injection ở `sort` (`422`); chạy `EXPLAIN (ANALYZE, FORMAT TEXT)` trên PostgreSQL 17 xác nhận query plan hợp lệ.
   - `revenueReconciliationTimezoneBoundaryDiscountAndHistoricalPricing`: đối chiếu `135,000 CASH` (đưa `200,000`, thừa `65,000`, giảm `10%`) + `50,000 BANK_TRANSFER CONFIRMED` = **`185,000 VND`** (loại `openingCash`, loại tiền thừa, loại `PENDING_PAYMENT`, loại `CANCELLED`, loại `DRAFT`). Đổi giá sản phẩm sau khi bán không làm sai doanh thu lịch sử. Kiểm chứng ranh giới `2025-05-10T16:59:59Z` (`10/05 VN`) vs `2025-05-10T17:00:00Z` (`11/05 VN`). Đối chiếu khớp **`100%`** giữa `/reports/revenue`, `/trend (DAY/WEEK/MONTH)`, `/by-payment-method`, `/by-category`, `/payments`, `/products`, và xuất `/reports/revenue/export` vô hiệu hóa `=CMD|'/C calc'!A0`.
   - `shiftProductInventoryTournamentPlayerAndPointReports`: phân biệt ca `OPEN` tạm tính vs `CLOSED` đã chốt đối soát; `trackInventory = false` phân loại `UNTRACKED` (không báo hết hàng); báo cáo giải đấu tách `resetHistorySessions` khỏi phiên thực; `/reports/players` và `/reports/tournaments/participants` không lộ `phone`/`email`/`username`; `ledgerReconciliationDiff == 0.00`; tất cả 4 endpoint CSV export hoạt động.
   - `dashboardAndCsvExportSecurityAndRoleSeparation`: `PLAYER` bị `403` trên `/dashboard` và toàn bộ 18 route `/reports/**`, chỉ truy cập được `/dashboard/player`; chưa xác thực bị `401`; `CASHIER` mặc định bị `403`; khi Admin tạm cấp chỉ `REPORT_VIEW` thì xem báo cáo được `200` nhưng gọi `/export` vẫn bị **`403`** cho đến khi cấp thêm `REPORT_EXPORT`.

## 3. Kiểm chứng Runtime qua Docker Compose (`dev` & `prod`) & PostgreSQL

Thực thi trên stack Docker Compose cô lập `-p pjpoker_p6test` (`PORT=18086`, PostgreSQL 17), sau đó dọn sạch bằng `docker compose -p pjpoker_p6test down -v`:

| Hạng mục kiểm chứng | Kết quả quan sát thực tế |
|---|---|
| Tạo dữ liệu nghiệp vụ qua HTTP & kiểm tra Dashboard + Reports | Ca mở (`500,000 openingCash`), 3 sản phẩm (gồm 1 `trackInventory=false`), nhập kho, đơn `CASH 135,000` (đưa `200,000`, tên khách `=CMD`), đổi giá cà phê lên `999,000`, `BANK_TRANSFER CONFIRMED 50,000`, `PENDING_PAYMENT 50,000`, `CANCELLED 100,000`, hoàn thành 1 giải + duyệt `100.00 PTS` + thưởng `250.00 PTS` → toàn bộ `/dashboard`, `/reports/revenue`, `/trend`, `/by-category`, `/payments`, `/shifts`, `/products` cùng khớp **`185,000 VND`**; `/reports/points` khớp **`350.00 PTS`**, `ledgerReconciliationDiff = 0.00` |
| Kiểm tra CSV Export & Bảo mật | 4 endpoint `/export` trả `200 text/csv;charset=UTF-8` có BOM & trung hòa formula `=CMD`; `PLAYER` & `CASHIER` bị `403` trên `/dashboard` & `/reports/**`; `PLAYER` gọi `/dashboard/player` → `200` |
| Đối chiếu SQL độc lập (`psql`) | `paid_orders=2 \| gross=200000 \| net=185000 \| cash_net=135000 \| bank_net=50000`; `ledger_sum=350.00 \| balance_sum=350.00`; `completed_tours=1 \| untracked_products=1` |
| Production Profile (`prod`, `COOKIE_SECURE=true`, `BOOTSTRAP_ENABLED=false`) | `GET /actuator/health` → `200 (UP)`, `/swagger-ui/index.html` → `403`, `/v3/api-docs` → `403`, `/api/v1/reports/revenue` chưa xác thực → `401` |
