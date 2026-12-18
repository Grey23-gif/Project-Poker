# Hợp đồng HTTP PJ-Poker

Prefix `/api/v1`. Access token dùng `Authorization: Bearer`. Cookie POST yêu cầu cả cookie CSRF lẫn header `X-XSRF-TOKEN` lấy từ `GET /auth/csrf`. Login trả JSON `accessToken`, `tokenType` và `expiresIn` (giây), đồng thời đặt refresh cookie HttpOnly. Các body JSON chỉ nhận trường được khai báo (`fail-on-unknown-properties=true`). Đường dẫn bên dưới tương đối với prefix.

## 1. Phase 2 — Xác thực & Phân quyền (Đã triển khai — 14 endpoints)

| Method / đường dẫn | Điều kiện và body | Kết quả thành công |
|---|---|---|
| GET /auth/csrf | Public | 200 `{headerName,token}` và CSRF cookie |
| POST /auth/login | CSRF, `{username,password}` | 200 access và refresh cookie |
| POST /auth/refresh | CSRF, refresh cookie, body trống | 200 access và refresh cookie thay thế |
| POST /auth/logout | CSRF, refresh cookie, body trống | 204, thu hồi family, xóa cookie |
| POST /auth/logout-all | Bearer của chính chủ, body trống | 204, thu hồi mọi family |
| GET /auth/me | Bearer | 200 `{id,username,fullName,role,permissions}` |
| POST /auth/change-password | Bearer, `{currentPassword,newPassword}` | 204, thu hồi phiên, đăng nhập lại |
| GET /roles · GET /permissions | ADMIN | 200 `{codes:[...]}` |
| GET /roles/{roleId}/permissions | ADMIN, `roleId` là mã role | 200 `{codes:[...]}` |
| PUT /roles/{roleId}/permissions | ADMIN, `{permissions:["TOUR_VIEW",...]}` | 204, thay toàn bộ tập quyền |
| PUT /users/{id}/role | ADMIN + ACCOUNT_MANAGE, `{role:"CASHIER"}` | 204, thu hồi mọi phiên đích |
| PUT /users/{id}/status | ADMIN + ACCOUNT_MANAGE, `{active:false}` hoặc `true` | 204, khóa/mở, thu hồi mọi phiên đích |
| POST /users/{id}/password-reset | ADMIN + ACCOUNT_MANAGE, `{newPassword}` | 204, thu hồi mọi phiên đích |

## 2. Phase 3 — Core Business Management (Đã triển khai — 30 endpoints)

Phân trang dùng `page` (mặc định 0, `>= 0`), `size` (mặc định 20, `1..100`) và `sort` theo allowlist từng tài nguyên; trả `Page{items,page,size,totalElements}`.

| Method / đường dẫn | Điều kiện và body | Kết quả thành công |
|---|---|---|
| GET /users | `!PLAYER` + `ACCOUNT_VIEW`; query `page,size,sort(username\|fullName\|createdAt),q,role,active` | 200 `Page<UserView>` (không trả `passwordHash`) |
| GET /users/me/profile | Authenticated | 200 `UserView` của chính chủ |
| GET /users/{id} | Chính chủ hoặc `!PLAYER` + `ACCOUNT_VIEW` | 200 `UserView` |
| POST /users | `ADMIN` + `ACCOUNT_MANAGE`, `{username,fullName,email,phone,password,role}` | 201 `UserView` (tự tạo `player_profiles` nếu `PLAYER`) |
| PATCH /users/{id} | `ADMIN` + `ACCOUNT_MANAGE`, `{fullName?,email?,phone?,avatarUrl?}` | 200 `UserView` |
| PATCH /users/me/profile | Authenticated, `{fullName?,email?,phone?,avatarUrl?}` | 200 `UserView` của chính chủ |
| GET /players | `!PLAYER` + `ACCOUNT_VIEW`; query `page,size,sort(fullName\|memberCode),q,active` | 200 `Page<Player>` |
| GET /players/me | `PLAYER` | 200 `Player` của chính chủ |
| GET /players/{id} | Chính chủ `PLAYER` hoặc `!PLAYER` + `ACCOUNT_VIEW` | 200 `Player` |
| POST /players | `ADMIN` + `ACCOUNT_MANAGE`, `{userId}` (user phải mang role `PLAYER`) | 201 `Player` |
| PATCH /players/{id} | `ADMIN` + `ACCOUNT_MANAGE`, `{fullName?,phone?,active?}` (không nhận `balance`) | 200 `Player` |
| GET /categories | `POS_ORDER` hoặc `POS_PRODUCT_MANAGE`; query `page,size,sort(sortOrder\|name\|code),q,active` | 200 `Page<Category>` |
| GET /categories/{code} | `POS_ORDER` hoặc `POS_PRODUCT_MANAGE` | 200 `Category` |
| POST /categories | `POS_PRODUCT_MANAGE`, `{code,name,sortOrder?}` | 201 `Category` |
| PATCH /categories/{code} | `POS_PRODUCT_MANAGE`, `{name?,sortOrder?,active?}` | 200 `Category` |
| DELETE /categories/{code} | `POS_PRODUCT_MANAGE` (từ chối 409 nếu có sản phẩm tham chiếu) | 204 |
| GET /products | `POS_ORDER` hoặc `POS_PRODUCT_MANAGE`; query `page,size,sort(name\|price\|code\|stock),q,category,available,maxStock` | 200 `Page<Product>` |
| GET /products/{id} | `POS_ORDER` hoặc `POS_PRODUCT_MANAGE` | 200 `Product` |
| POST /products | `POS_PRODUCT_MANAGE`, `{code,name,category,price,costPrice?,description?,imageUrl?,available?,trackInventory?}` | 201 `Product` (`stock=0` hoặc `null` nếu `trackInventory=false`) |
| PATCH /products/{id} | `POS_PRODUCT_MANAGE`, `{name?,category?,price?,costPrice?,description?,imageUrl?,available?}` (cấm sửa `stock`) | 200 `Product` |
| DELETE /products/{id} | `POS_PRODUCT_MANAGE` (từ chối 409 nếu có `order_items` hoặc `inventory_transactions`) | 204 |
| GET /inventory | `POS_PRODUCT_MANAGE`; query `page,size,sort(name\|stock\|code),q,maxStock` | 200 `Page<Stock>` |
| GET /inventory/transactions | `POS_PRODUCT_MANAGE`; query `page,size,sort(createdAt\|quantity),productId,operation,q` | 200 `Page<Movement>` |
| POST /inventory/receipts | `POS_PRODUCT_MANAGE`, header `Idempotency-Key` (UUID), `{productId,quantity>0,reason}` | 200 `Movement` (idempotent theo actor+key) |
| POST /inventory/adjustments | `POS_PRODUCT_MANAGE`, header `Idempotency-Key` (UUID), `{productId,quantity!=0,reason}` | 200 `Movement` (409 nếu âm kho hoặc key lệch payload) |
| GET /tables | `ADMIN` hoặc (`CASHIER` + `TOUR_VIEW`); query `page,size,sort(label\|capacity),q,active` | 200 `Page<TableView>` |
| GET /tables/{id} | `ADMIN` hoặc (`CASHIER` + `TOUR_VIEW`) | 200 `TableView` |
| POST /tables | `ADMIN`, `{label,capacity>0}` | 201 `TableView` |
| PATCH /tables/{id} | `ADMIN`, `{label?,capacity?,active?}` (409 nếu vi phạm ghế đang ngồi) | 200 `TableView` |
| DELETE /tables/{id} | `ADMIN` (409 nếu có lịch sử `table_assignments`) | 204 |

## 3. Phase 4 — Shifts, POS Orders, Payments & Seat Assignments (Đã triển khai — 24 endpoints)

| Method / đường dẫn | Điều kiện và body | Kết quả thành công |
|---|---|---|
| GET /shift-templates | `SHIFT_VIEW` | 200 danh sách `ShiftTemplateView` đang hoạt động |
| GET /shifts | `SHIFT_VIEW`; query `page,size,sort(openedAt\|closedAt\|businessDate\|code),q,status,businessDate` | 200 `Page<ShiftView>` |
| GET /shifts/current | `SHIFT_VIEW` | 200 `ShiftView` (404 nếu chưa mở ca) |
| GET /shifts/{id} | `SHIFT_VIEW` | 200 `ShiftView` |
| GET /shifts/{id}/summary | `SHIFT_VIEW` | 200 `ShiftSummary` tính từ đơn/payment thật |
| GET /shifts/{id}/orders | `SHIFT_VIEW`; query `page,size,sort,status` | 200 `Page<OrderView>` thuộc ca |
| POST /shifts/open | `SHIFT_OPERATE`, `{templateId,openingCash>=0,notes?}` | 201 `ShiftView` (`409` nếu đã có ca mở) |
| POST /shifts/{id}/close | `SHIFT_OPERATE`, `{countedCash>=0,handoverNotes?}` | 200 `ShiftView` + `ReconciliationView` (`409` nếu còn đơn `PENDING_PAYMENT` hoặc đã đóng) |
| GET /orders | `POS_ORDER`; query `page,size,sort(createdAt\|total\|number),q,status,shiftId,paymentMethod` | 200 `Page<OrderView>` |
| GET /orders/{id} | `POS_ORDER` | 200 `OrderDetail` (order + items + payment) |
| POST /orders | `POS_ORDER` (+ `POS_DISCOUNT` nếu `discountPercent > 15%`), `{customerId?,customerName?,customerPhone?,tableLabel?,notes?,discountPercent?,items?}` | 201 `OrderDetail` (`DRAFT`) |
| PATCH /orders/{id} | `POS_ORDER` (+ `POS_DISCOUNT` nếu `> 15%`), `{customerId?,customerName?,customerPhone?,tableLabel?,notes?,discountPercent?}` | 200 `OrderDetail` (chỉ khi `DRAFT`) |
| POST /orders/{id}/items | `POS_ORDER`, `{productId,quantity>0,notes?}` | 200 `OrderDetail` (snapshot tên & giá catalog) |
| PATCH /orders/{id}/items/{itemId} | `POS_ORDER`, `{quantity>0?,notes?}` | 200 `OrderDetail` (cập nhật & làm mới giá catalog) |
| DELETE /orders/{id}/items/{itemId} | `POS_ORDER` | 200 `OrderDetail` |
| POST /orders/{id}/refresh-prices | `POS_ORDER` | 200 `OrderDetail` (đồng bộ giá mới cho `DRAFT`) |
| POST /orders/{id}/cancel | `POS_CANCEL`, `{reason?}` | 200 `OrderDetail` (`CANCELLED`, chỉ `DRAFT`/`PENDING_PAYMENT`) |
| POST /orders/{id}/checkout | `POS_ORDER`, header `Idempotency-Key` (UUID), `{method:'CASH'\|'BANK_TRANSFER',amountReceived?,providerReference?}` | 200 `OrderDetail` (`PAID` cho CASH; `PENDING_PAYMENT` cho BANK_TRANSFER) |
| POST /orders/{id}/payment/confirm | `PAYMENT_CONFIRM`, header `Idempotency-Key` (UUID), `{providerReference?}` | 200 `OrderDetail` (`PAID`, trừ kho & xác nhận `BANK_TRANSFER`) |
| GET /payments | `PAYMENT_VIEW`; query `page,size,sort(createdAt\|amountReceived),shiftId,method,status,q` | 200 `Page<PaymentView>` |
| GET /tables/{id}/assignments | `ADMIN` hoặc (`CASHIER` + `TOUR_VIEW`); query `activeOnly` (mặc định `true`) | 200 danh sách `AssignmentView` |
| POST /tables/{id}/assignments | `ADMIN` hoặc (`CASHIER` + `TOUR_OPERATE`), `{playerId,seatNumber>0}` | 201 `AssignmentView` (`409` nếu trùng ghế/hội viên) |
| POST /assignments/{id}/transfer | `ADMIN` hoặc (`CASHIER` + `TOUR_OPERATE`), `{targetTableId,seatNumber>0}` | 200 `AssignmentView` (chuyển ghế/bàn nguyên tử) |
| POST /assignments/{id}/release | `ADMIN` hoặc (`CASHIER` + `TOUR_OPERATE`) | 200 `AssignmentView` (`409` nếu đã trả ghế) |

Lỗi trả `timestamp`, `status`, `code`, `message`, `requestId` và `fields`. `X-Request-ID` dạng UUID được giữ hoặc sinh mới. `400 VALIDATION_FAILED/INVALID_REQUEST` cho DTO, JSON, extra fields hoặc header/UUID sai. `401 UNAUTHENTICATED` cho credential hoặc phiên không hợp lệ. `403 FORBIDDEN` cho thiếu quyền/CSRF/ownership. `404 NOT_FOUND` cho tài nguyên không có. `409 CONFLICT` cho trùng dữ liệu, ca trùng/đã đóng, giá draft cũ, thiếu tồn kho, lệch `Idempotency-Key`, đơn đã thanh toán hoặc vi phạm ghế bàn. `422 BUSINESS_RULE` cho passphrase, sort/paging sai, sản phẩm không theo dõi kho, sản phẩm ngừng bán, tiền mặt nhận thấp hơn tổng đơn hoặc ghế vượt sức chứa. `429 RATE_LIMITED` cho login quá ngưỡng. Health công khai tại `/actuator/health`; Swagger chỉ mở ở `dev`/`test`.

## 4. Phase 5 — Tournament Management, Clock, Player Points & Leaderboard (Đã triển khai — 39 endpoints)

| Method / đường dẫn | Điều kiện và body | Kết quả thành công |
|---|---|---|
| GET /tournament-templates | `TOUR_VIEW`; query `page,size,sort(name\|code\|createdAt\|updatedAt),q,retired` | 200 `Page<TemplateSummary>` |
| GET /tournament-templates/{id} | `TOUR_VIEW` | 200 `TemplateDetail` |
| POST /tournament-templates | `TOUR_MANAGE`, `{code?,name,configuration}` | 201 `TemplateDetail` (`422` nếu blind/break/tổng % thưởng != 100) |
| PATCH /tournament-templates/{id} | `TOUR_MANAGE`, `{name?,configuration?,retired?}` | 200 `TemplateDetail` (không ảnh hưởng phiên cũ) |
| POST /tournament-templates/{id}/copy | `TOUR_MANAGE`, `{code?,name?}` | 201 `TemplateDetail` |
| DELETE /tournament-templates/{id} | `TOUR_MANAGE` (`409` nếu đã tạo phiên) | 204 |
| GET /tournaments | `TOUR_VIEW`; query `page,size,sort(createdAt\|name\|code\|status\|entries\|remaining),q,status,archived` | 200 `Page<SessionView>` |
| GET /tournaments/{id} | `TOUR_VIEW` | 200 `SessionDetail` (snapshot + clock + participants + finalResults + reward) |
| GET /tournaments/{id}/history | `TOUR_VIEW` | 200 danh sách `SessionHistoryEvent` (truy vết `audit_logs` & lý do sửa) |
| POST /tournaments | `TOUR_OPERATE` \| `TOUR_MANAGE`, `{templateId,name?,notes?}` | 201 `SessionDetail` (`CREATED`, snapshot + clock tại level 1) |
| PATCH /tournaments/{id} | `TOUR_OPERATE` \| `TOUR_MANAGE`, `{name?,notes?,templateSnapshot?}` | 200 `SessionDetail` (chỉ khi `CREATED`) |
| POST /tournaments/{id}/close-buy-in | `TOUR_OPERATE`, `{reason?}` | 200 `SessionDetail` (`409` nếu đã đóng/kết thúc) |
| POST /tournaments/{id}/statistics-adjustments | `TOUR_OPERATE`, `{entries?,uniquePlayers?,remaining?,issuedChips?,reason}` | 200 `SessionDetail` (`422` nếu vi phạm `0<=remaining<=unique<=entries`) |
| POST /tournaments/{id}/reset | `TOUR_OPERATE`, `{reason}` | 200 `SessionDetail` (lưu lịch sử `CANCELLED` + reset về `CREATED`) |
| POST /tournaments/{id}/cancel | `TOUR_OPERATE`, `{reason}` | 200 `SessionDetail` (`CANCELLED`, trả ghế bàn) |
| POST /tournaments/{id}/end | `TOUR_OPERATE`, `{reason?,rewardReason?,rankAssignments?}` | 200 `SessionDetail` (`COMPLETED`, `finalResults`, tạo `PENDING` `TOUR_REWARD`) |
| GET /tournaments/{id}/participants | `TOUR_VIEW` | 200 danh sách `ParticipantView` (không lộ PII) |
| POST /tournaments/{id}/participants | `TOUR_OPERATE`, `{playerId,entryType:'BUY_IN'\|'RE_ENTRY',tableId?,seatNumber?,checkInNow?}` | 201 `ParticipantView` (tích hợp `SeatAssignmentService`) |
| PATCH /tournaments/{id}/participants/{pid} | `TOUR_OPERATE`, `{checkedIn?,currentChips?,issueChips?,reason?}` | 200 `ParticipantView` |
| POST /tournaments/{id}/participants/{pid}/eliminate | `TOUR_OPERATE`, `{rank?,reason?}` | 200 `ParticipantView` (trả đúng ghế gắn participant nếu còn mở) |
| DELETE /tournaments/{id}/participants/{pid} | `TOUR_OPERATE` | 204 (chỉ khi phiên đang `CREATED`) |
| GET /players/{id}/tournaments | Chính chủ `PLAYER` hoặc `!PLAYER` + `TOUR_VIEW` | 200 danh sách `ParticipantView` |
| GET /tournaments/{id}/clock | `TOUR_VIEW` | 200 `ClockView` (tính chiếu thực tại theo `Clock`, trả `serverTime` & `version`) |
| POST /tournaments/{id}/clock/{start\|pause\|resume\|next-level\|previous-level\|reset-level} | `TOUR_OPERATE`, `{version,notes?}` | 200 `ClockView` (`409` nếu lệch `version` hoặc sai trạng thái) |
| GET /point-requests · GET /point-requests/{id} | `!PLAYER` + `POINT_VIEW`; lọc `status,kind,sessionId,playerId,q` | 200 `Page<PointRequestSummary>` / `PointRequestDetail` |
| POST /point-requests | `POINT_REQUEST`, `{kind,reason,sessionId?,playerId?,amount?,tourRewards?}` | 201 `PointRequestDetail` (`TOUR_REWARD` tự tính theo snapshot giải) |
| POST /point-requests/{id}/approve | `POINT_APPROVE`, `{reviewNotes?}` | 200 `PointRequestDetail` (chặn tự duyệt request thủ công & âm số dư) |
| POST /point-requests/{id}/reject | `POINT_APPROVE`, `{reviewNotes}` | 200 `PointRequestDetail` |
| GET /point-transactions | `!PLAYER` + `POINT_VIEW`; lọc `playerId,kind,sessionId,q` | 200 `Page<PointTransactionView>` |
| GET /players/{id}/points | Chính chủ `PLAYER` hoặc `!PLAYER` + `POINT_VIEW` | 200 `PlayerPointsSummary` (balance + tier + stats + ledger) |
| GET /me/point-transactions | `PLAYER` | 200 `Page<PointTransactionView>` |
| GET /leaderboard | `TOUR_VIEW` \| `POINT_VIEW`; query `page,size,sort,q,tier` | 200 `Page<LeaderboardEntry>` (ẩn `phone`/`email`/`username`) |
| GET /leaderboard/me | `PLAYER` | 200 `LeaderboardMeView` |

## 5. Phase 6 — Reports, Dashboard & CSV Export (Đã triển khai — 20 endpoints)

Mọi khoảng `fromDate`/`toDate` chuẩn hóa theo `Asia/Ho_Chi_Minh` half-open `[fromDate 00:00:00, (toDate + 1) 00:00:00)`, tối đa `366` ngày (`422` nếu vượt hoặc `fromDate > toDate`). Export CSV tối đa `10,000` dòng (`REPORT_EXPORT`).

| Method / đường dẫn | Điều kiện và query params | Kết quả thành công |
|---|---|---|
| GET /dashboard | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,lowStockThreshold?` | 200 `DashboardReport` (KPI doanh thu, so sánh hôm qua, ca mở, giải đang chạy, bàn, lowStock, charts) |
| GET /dashboard/player | `PLAYER` | 200 `PlayerDashboardReport` (balance, tier, rank CLB, thành tích giải, biến động điểm của chính chủ) |
| GET /reports/revenue | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,shiftId?,paymentMethod?` | 200 `RevenueSummary` (gross, discount, net, AOV, cash/bank, cancelled/pending riêng, `comparison`) |
| GET /reports/revenue/trend | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,groupBy(DAY\|WEEK\|MONTH),shiftId?,paymentMethod?` | 200 `RevenueTrendReport` (chuỗi liên tục có zero-fill theo `effective_paid_at`) |
| GET /reports/revenue/by-payment-method | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,shiftId?` | 200 `PaymentReport` (cơ cấu CASH/BANK_TRANSFER + pending tách riêng) |
| GET /reports/revenue/by-category | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,shiftId?,paymentMethod?` | 200 `CategoryRevenueReport` (phân bổ giảm giá cấp đơn chính xác `SUM == netRevenue`) |
| GET /reports/revenue/export | `!PLAYER` + `REPORT_VIEW` + `REPORT_EXPORT` | 200 CSV UTF-8 BOM danh sách đơn đã xác nhận thanh toán, chống Formula Injection |
| GET /reports/payments | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,shiftId?` | 200 `PaymentReport` |
| GET /reports/shifts | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,status?,cashierId?,q?` | 200 `ShiftReportResponse` (tách `CLOSED` đã đối soát vs `OPEN` tạm tính) |
| GET /reports/shifts/export | `!PLAYER` + `REPORT_VIEW` + `REPORT_EXPORT` | 200 CSV UTF-8 BOM báo cáo ca và chênh lệch két tiền mặt |
| GET /reports/products | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,category?,q?` | 200 `ProductSalesReportResponse` (giá snapshot lịch sử từ `order_items`) |
| GET /reports/products/top-selling | `!PLAYER` + `REPORT_VIEW`; query `fromDate?,toDate?,sortBy(revenue\|quantity),limit(1..50),category?` | 200 danh sách `ProductSalesRow` |
| GET /reports/products/export | `!PLAYER` + `REPORT_VIEW` + `REPORT_EXPORT` | 200 CSV UTF-8 BOM doanh số sản phẩm |
| GET /reports/inventory | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,category?,q?,stockStatus?,lowStockThreshold?` | 200 `InventoryReport` (`UNTRACKED` tách khỏi `OUT_OF_STOCK`/`LOW_STOCK`) |
| GET /reports/inventory/movements | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,productId?,operation?,q?` | 200 `Page<InventoryMovementRow>` |
| GET /reports/inventory/export | `!PLAYER` + `REPORT_EXPORT` + `REPORT_VIEW` | 200 CSV UTF-8 BOM tồn kho và biến động kỳ |
| GET /reports/tournaments | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,status?` | 200 `TournamentReport` (không đếm trùng phiên `reset`, dùng `final_results` snapshot) |
| GET /reports/tournaments/participants | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,q?` | 200 `Page<TournamentParticipantReportRow>` (không lộ PII) |
| GET /reports/players | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,tier?,q?` | 200 `PlayerReport` (tier breakdown + tần suất tham gia, không lộ PII) |
| GET /reports/points | `!PLAYER` + `REPORT_VIEW`; query `page,size,sort,fromDate?,toDate?,kind?,playerId?` | 200 `PointReport` (`totalCredited`, `totalDeducted`, `ledgerReconciliationDiff`) |


## Phase 7A

Bảy endpoint /auth/* và GET/PATCH /users/me/profile đã có caller frontend. Danh mục 127 operation đối chiếu từ OpenAPI runtime nằm trong API-INTEGRATION-MATRIX.md.

## 7D — Nghĩa của số chip giải đấu

Trong SessionView, issuedChips đã bao gồm chip khởi đầu của từng lượt đăng ký và chip cấp thêm. Vì vậy totalStack dùng giá trị này một lần. Với bản ghi trước V10 chỉ có số lượt, dùng entries × startingChips khi chưa ghi nhận issuedChips. averageStack chia totalStack cho số hội viên còn lại theo phép chia nguyên. Sau khi chốt giải, tổng và trung bình dùng số liệu đã đóng băng trong finalResults. DTO và phiên bản migration giữ nguyên.

## UAT sơ đồ oval và hủy đăng ký · 28/11/2026

V12 bổ sung hủy mềm participant, loại bản ghi hủy khỏi các query nghiệp vụ. DELETE participant nhận lý do, cho phép hủy running/paused chỉ khi chứng minh chưa check-in hoặc chỉnh sửa. Chi tiết trong UAT-OVAL-DRAG-CANCELLATION.md. Các kiểm thử đang được xác minh trên Compose QA riêng.
