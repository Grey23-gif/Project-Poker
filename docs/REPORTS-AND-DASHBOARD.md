# Tài liệu Thiết kế Reports, Dashboard & Mapping Tích hợp Frontend (Phase 6 -> Phase 7)

## 1. Kiến trúc tổng thể & Phạm vi Endpoints (20 Endpoints Mới)

| Controller | Nhóm | Số endpoint | Quyền bắt buộc |
|---|---|---:|---|
| `DashboardController` | `/api/v1/dashboard`, `/api/v1/dashboard/player` | 2 | `!PLAYER + REPORT_VIEW` (admin/staff), `PLAYER` (portal cá nhân) |
| `RevenueReportController` | `/api/v1/reports/revenue*` (`summary`, `trend`, `by-payment-method`, `by-category`, `export`) | 5 | `!PLAYER + REPORT_VIEW` (riêng `/export` thêm `REPORT_EXPORT`) |
| `PaymentAndShiftReportController` | `/api/v1/reports/payments`, `/reports/shifts`, `/reports/shifts/export` | 3 | `!PLAYER + REPORT_VIEW` (`/export` thêm `REPORT_EXPORT`) |
| `ProductAndInventoryReportController` | `/api/v1/reports/products*`, `/reports/inventory*` | 6 | `!PLAYER + REPORT_VIEW` (`/export` thêm `REPORT_EXPORT`) |
| `ClubActivityReportController` | `/api/v1/reports/tournaments*`, `/reports/players`, `/reports/points` | 4 | `!PLAYER + REPORT_VIEW` |

Tổng số endpoints toàn hệ thống nâng từ **107** lên **127 REST API endpoints**.

## 2. Bảng Mapping Widget/Biểu đồ Frontend → PostgreSQL → REST API

### 2.1. `AdminDashboard.tsx`

| Widget / KPI / Biểu đồ trên FE | Store mock hiện tại | Nguồn PostgreSQL thật | Endpoint & Field Response | Loading / Error / Empty State (cho Phase 7) |
|---|---|---|---|---|
| Doanh Thu Hôm Nay + `%` so sánh | `usePosStore().orders` (lọc ngày cứng `2026-11-14`) | `orders` (`PAID`/`COMPLETED`) + `payments` (`CONFIRMED`) lọc theo `effective_paid_at` trong ngày `Asia/Ho_Chi_Minh` | `GET /api/v1/dashboard` → `todayRevenue`, `todayComparison.{comparisonStatus, changePercent, deltaAmount}` | `NEW_ACTIVITY` khi hôm qua = 0 (`changePercent = null`), `NO_CHANGE` khi cả hai 0; Loading skeleton; Banner retry nếu 5xx |
| Đơn Hàng Cafe | `usePosStore().orders` | Đếm đơn `PAID`/`COMPLETED` + payment `CONFIRMED` trong ngày | `GET /api/v1/dashboard` → `todayOrderCount` | Trả `0` nếu chưa có đơn |
| Tour Đang Chạy + chi tiết stage/blinds/unique | `useTournamentStore().tournaments` | `tournament_sessions` (`status = 'RUNNING' AND reset_from_id IS NULL`) + `tournament_clock_states` | `GET /api/v1/dashboard` → `activeTournaments`, `runningTournament.{code, name, currentStageLabel, smallBlind, bigBlind, uniquePlayers}` | `runningTournament = null` → UI ẩn card highlight và hiện CTA "Xem Giải Đấu" |
| Tổng Hội Viên | `usePointsStore().leaderboard.length + 3` | `users JOIN player_profiles` (`role_code='PLAYER'`) | `GET /api/v1/dashboard` → `totalMembers`, `activeMembers` | Trả `0` nếu chưa có hội viên |
| Ca Hoạt Động | `useShiftStore().activeShift` | `shifts` (`closed_at IS NULL`) + `shift_templates` + `users` | `GET /api/v1/dashboard` → `activeShift.{code, templateName, cashierName, cashSales, bankSales}` | `activeShift = null` → UI hiện "Chưa Mở / Vui lòng mở ca" |
| Duyệt Điểm Chờ + Widget duyệt nhanh | `usePointsStore().requests` | `point_requests` (`status = 'PENDING'`) | `GET /api/v1/dashboard` → `pendingPointRequestCount`, `pendingPointRequests[]` | `pendingPointRequests = []` (ẩn/rỗng nếu role không có `POINT_VIEW`) |
| Biểu đồ Doanh thu 7 ngày qua | Hardcode `revenueTrendData` | `generate_series` kết hợp `orders + payments` theo ngày `Asia/Ho_Chi_Minh` | `GET /api/v1/dashboard` → `revenueTrend[]` (hoặc `GET /api/v1/reports/revenue/trend`) | Mảng đủ ngày với giá trị `0` ở ngày không có đơn |
| Biểu đồ Phương thức thanh toán | `usePosStore().orders` | `SUM(o.total)` theo `payments.method` (`CASH` / `BANK_TRANSFER`) | `GET /api/v1/dashboard` → `revenueByPaymentMethod[]` | `CASH=0`, `BANK_TRANSFER=0`, `sharePercent=0.00` |
| Hóa đơn gần đây | `usePosStore().orders.slice(0,5)` | Top 5 đơn `PAID`/`COMPLETED` mới nhất (không lộ PII điện thoại) | `GET /api/v1/dashboard` → `recentOrders[]` | Mảng rỗng → "Chưa có hóa đơn..." |
| Bảng Hội viên dẫn đầu | `usePointsStore().leaderboard` | `GET /api/v1/leaderboard?size=5` (từ `player_profiles` + `point_transactions`) | Dùng trực tiếp `GET /api/v1/leaderboard?page=0&size=5` (không nhân bản query) | Mảng rỗng khi chưa có hội viên |
| KPI bổ sung vận hành quán | *(Mở rộng sẵn cho Phase 7)* | `poker_tables`, `table_assignments`, `products` | `GET /api/v1/dashboard` → `activeTableCount`, `occupiedSeatsCount`, `totalCapacitySeats`, `tableUtilizationPercent`, `lowStockCount`, `outOfStockCount` | Trả `0` / `0.00` |

### 2.2. `PlayerDashboard.tsx`

| Widget trên FE | Store mock hiện tại | Nguồn PostgreSQL thật | Endpoint & Field Response | Loading / Error / Empty State |
|---|---|---|---|---|
| Thẻ VIP Hội Viên (Hạng, Điểm, Rank CLB) | `useAuthStore`, `usePointsStore` | `player_profiles`, `RANK()` BXH, `users` | `GET /api/v1/dashboard/player` → `fullName, balance, tier, leaderboardRank, totalRankedPlayers` | `leaderboardRank = null` nếu chưa xếp hạng |
| Thành Tích Giải Đấu (Won / Played / Win Rate) | `currentUser.playerStats` | `tournament_participants`, `point_request_items` (`APPROVED, top_rank=1`) | `GET /api/v1/dashboard/player` → `toursWon, totalToursPlayed, winRatePercent` | `0 / 0`, `winRatePercent = 0.0` |
| Giải Đấu Đã Tham Gia + Trực Tiếp | `useTournamentStore` | `tournament_participants JOIN tournament_sessions` (`reset_from_id IS NULL, status<>'CANCELLED'`) | `GET /api/v1/dashboard/player` → `runningTournament`, `participatedTournaments[]` | Mảng rỗng → "Bạn chưa tham gia giải đấu nào" |
| Lịch Sử Biến Động Điểm | `getPlayerTransactions` | `point_transactions JOIN point_request_items JOIN point_requests` | `GET /api/v1/dashboard/player` → `recentTransactions[]` | Mảng rỗng → "Chưa có giao dịch điểm nào" |

### 2.3. `RevenueReportPage.tsx` & Các Báo cáo Chi tiết Phase 7

| Bộ lọc / Widget / Bảng | Store mock hiện tại | Endpoint & Tham số | Response & Ghi chú tích hợp | Permission |
|---|---|---|---|---|
| Bộ lọc `7 ngày` / `30 ngày` / `Tháng này` / `fromDate..toDate` | `useState<'7DAYS'|'30DAYS'|'THIS_MONTH'>` | `?fromDate=YYYY-MM-DD&toDate=YYYY-MM-DD` (tính theo ngày `Asia/Ho_Chi_Minh`) | Tối đa `366` ngày/request (`422` nếu vượt hoặc `fromDate > toDate`) | `REPORT_VIEW` |
| 4 KPI Cards (Tổng DT, Tiền mặt, Chuyển khoản, Đơn đã hủy) | `usePosStore().orders` | `GET /api/v1/reports/revenue` | `netRevenue`, `cashRevenue`, `bankRevenue`, `cancelledOrderCount`, `cancelledAmount`, `pendingOrderCount`, `pendingAmount`, `averageOrderValue` | `REPORT_VIEW` |
| Biểu đồ Doanh thu Theo Ngày (`cash` vs `bank`) | Hardcode `revenueByDayData` | `GET /api/v1/reports/revenue/trend?groupBy=DAY\|WEEK\|MONTH` | `series[]` liên tục (zero-fill), `grossSales`, `discountAmount`, `netRevenue`, `cashRevenue`, `bankRevenue`, `paidOrderCount` | `REPORT_VIEW` |
| Biểu đồ Cơ cấu Thanh toán & Pending | `usePosStore().orders` | `GET /api/v1/reports/revenue/by-payment-method` & `/reports/payments` | `byMethod[]` (`CASH`, `BANK_TRANSFER`, `sharePercent`) + `pendingPayments` tách biệt | `REPORT_VIEW` |
| Cơ cấu Danh mục Cafe/Snack | *(Bổ sung từ POS categories)* | `GET /api/v1/reports/revenue/by-category` | `categories[]` đã phân bổ giảm giá cấp đơn chính xác (`SUM == netRevenue`) | `REPORT_VIEW` |
| Bảng Top Món Bán Chạy | Fallback array cứng | `GET /api/v1/reports/products/top-selling?sortBy=revenue\|quantity&limit=6` và `/reports/products` | `rank`, `productName` (snapshot), `quantitySold`, `grossSales`, `discountAllocated`, `netRevenue` | `REPORT_VIEW` |
| Biểu đồ & Bảng Ca trực + Đối soát | `useShiftStore().shifts` | `GET /api/v1/reports/shifts` | `cashRevenue`, `bankTransferRevenue`, `openingCash`, `expectedCash`, `countedCash`, `cashDifference`, `reconciled` | `REPORT_VIEW` |
| Báo cáo Tồn kho & Sổ kho | `InventoryController` | `GET /api/v1/reports/inventory` & `/reports/inventory/movements` | Phân tách `UNTRACKED`, `OUT_OF_STOCK`, `LOW_STOCK`, `IN_STOCK` + biến động kỳ | `REPORT_VIEW` |
| Báo cáo Giải đấu, Hội viên & Điểm | `tournamentStore`, `pointsStore` | `GET /reports/tournaments`, `/tournaments/participants`, `/players`, `/points` | Không đếm trùng phiên `reset`; `ledgerReconciliationDiff`; ẩn hoàn toàn `phone`/`email`/`username` | `REPORT_VIEW` |
| Nút **Xuất File CSV** | Export local array phía FE | `GET /reports/revenue/export`, `/products/export`, `/shifts/export`, `/inventory/export` | Trả binary `text/csv; charset=UTF-8` có BOM `\uFEFF`, chống Formula Injection | `REPORT_VIEW` + **`REPORT_EXPORT`** |
