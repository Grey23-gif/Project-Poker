# Ma trận phân quyền

Nguồn đối chiếu là `Frontend/src/mocks/initialData.ts`, `authStore`, `ProtectedRoute`, `AppRoutes` và `RoleMatrixPage`. Backend xác định subject từ JWT đã kiểm tra và tra phiên, trạng thái `ACTIVE`, `role_code`, `role_permissions` ở PostgreSQL tại mỗi request.

| Quyền mặc định (18 mã sau V9) | ADMIN | CASHIER | PLAYER |
|---|---|---|---|
| `TOUR_VIEW`, `POINT_VIEW` | Có | Có | Có |
| `POS_ORDER`, `POS_CANCEL`, `TOUR_OPERATE`, `POINT_REQUEST`, `ACCOUNT_VIEW`, `SHIFT_VIEW`, `SHIFT_OPERATE` | Có | Có | – |
| `POS_PRODUCT_MANAGE`, `POS_DISCOUNT`, `PAYMENT_CONFIRM`, `PAYMENT_VIEW`, `TOUR_MANAGE`, `POINT_APPROVE`, `ACCOUNT_MANAGE`, `REPORT_VIEW`, `REPORT_EXPORT` | Có | – | – |

## Quy tắc truy cập Phase 2 & Phase 3

| Nhóm API | ADMIN | CASHIER | PLAYER |
|---|---|---|---|
| Auth (`/auth/csrf`, `/login`, `/refresh`, `/logout`, `/me`, `/change-password`, `/logout-all`) | Theo quy tắc Phase 2 | Theo quy tắc Phase 2 | Theo quy tắc Phase 2 |
| Role & Permission Matrix (`/roles*`, `/permissions`) | `ADMIN` | `403` | `403` |
| `/users/me/profile` (`GET`/`PATCH`) | Có (chính chủ) | Có (chính chủ) | Có (chính chủ) |
| `/users`, `/users/{id}` (`GET`) | Có (`ACCOUNT_VIEW`) | Có nếu có `ACCOUNT_VIEW` | Chỉ xem được `GET /users/{ownId}` |
| `POST /users`, `PATCH /users/{id}`, `PUT /users/{id}/role`, `PUT /users/{id}/status`, `POST /users/{id}/password-reset` | `ADMIN` + `ACCOUNT_MANAGE` | `403` | `403` |
| `/players`, `/players/{id}` (`GET`) | Có (`ACCOUNT_VIEW`) | Có nếu có `ACCOUNT_VIEW` | Chỉ xem `/players/me` và `/players/{ownId}` |
| `POST /players`, `PATCH /players/{id}` | `ADMIN` + `ACCOUNT_MANAGE` | `403` | `403` |
| `GET /categories*`, `GET /products*` | `POS_ORDER` \| `POS_PRODUCT_MANAGE` | Có (`POS_ORDER`) | `403` |
| `POST/PATCH/DELETE /categories*`, `POST/PATCH/DELETE /products*`, `/inventory*` | `POS_PRODUCT_MANAGE` | `403` | `403` |
| `GET /tables*`, `POST/PATCH/DELETE /tables*` | `ADMIN` | Chỉ `GET` (`CASHIER` + `TOUR_VIEW`) | `403` |

## Quy tắc truy cập Phase 4

| Nhóm API | ADMIN | CASHIER | PLAYER |
|---|---|---|---|
| `GET /shift-templates`, `GET /shifts*` | `SHIFT_VIEW` | Có (`SHIFT_VIEW`) | `403` |
| `POST /shifts/open`, `POST /shifts/{id}/close` | `SHIFT_OPERATE` | Có (`SHIFT_OPERATE`) | `403` |
| `GET/POST/PATCH /orders*`, `items`, `refresh-prices`, `checkout` | `POS_ORDER` | Có (`POS_ORDER`) | `403` |
| Giảm giá đơn hàng `> 15%` | Có (`POS_DISCOUNT`) | `403` (mặc định tối đa `15%`) | `403` |
| `POST /orders/{id}/cancel` | `POS_CANCEL` | Có (`POS_CANCEL`) | `403` |
| `POST /orders/{id}/payment/confirm` | Có (`PAYMENT_CONFIRM`) | `403` (trừ khi Admin cấp) | `403` |
| `GET /payments` | Có (`PAYMENT_VIEW`) | `403` (trừ khi Admin cấp) | `403` |
| `GET /tables/{id}/assignments` | `ADMIN` | Có (`CASHIER` + `TOUR_VIEW`) | `403` |
| `POST /tables/{id}/assignments`, `/assignments/{id}/transfer`, `/assignments/{id}/release` | `ADMIN` | Có (`CASHIER` + `TOUR_OPERATE`) | `403` |

Ghi chú: V9 thêm 3 quyền nhạy cảm (`POS_DISCOUNT`, `PAYMENT_CONFIRM`, `PAYMENT_VIEW`) chỉ cấp cho `ADMIN`, giữ nguyên 9 quyền mặc định của `CASHIER` và 2 quyền mặc định của `PLAYER`. Mọi chỉnh sửa ma trận qua API có hiệu lực ngay từ request kế tiếp.

## Quy tắc truy cập Phase 5

| Nhóm API | ADMIN | CASHIER | PLAYER |
|---|---|---|---|
| `GET /tournament-templates*`, `GET /tournaments*`, `GET /tournaments/{id}/clock`, `GET /tournaments/{id}/participants` | Có (`TOUR_VIEW`) | Có (`TOUR_VIEW`) | Có (`TOUR_VIEW`, chỉ dữ liệu công khai không PII) |
| `POST/PATCH/DELETE /tournament-templates*`, `POST /tournament-templates/{id}/copy` | Có (`TOUR_MANAGE`) | `403` (trừ khi Admin cấp) | `403` |
| `POST /tournaments`, `PATCH /tournaments/{id}` | Có (`TOUR_OPERATE` \| `TOUR_MANAGE`) | Có (`TOUR_OPERATE`) | `403` |
| Clock (`/clock/start\|pause\|resume\|next-level\|previous-level\|reset-level`), Participants, `close-buy-in`, `statistics-adjustments`, `reset`, `cancel`, `end` | Có (`TOUR_OPERATE`) | Có (`TOUR_OPERATE`) | `403` |
| `GET /players/{id}/tournaments` | Có (`TOUR_VIEW`) | Có (`TOUR_VIEW`) | Chỉ chính chủ (`#id == auth.name`), khác người trả `403` |
| `GET /point-requests*`, `GET /point-transactions` | Có (`POINT_VIEW`, `!PLAYER`) | Có (`POINT_VIEW`, `!PLAYER`) | `403` |
| `POST /point-requests` (`MANUAL_BONUS`, `EVENT`, `PENALTY`, `TOUR_REWARD`) | Có (`POINT_REQUEST`) | Có (`POINT_REQUEST`) | `403` |
| `POST /point-requests/{id}/approve`, `/reject` | Có (`POINT_APPROVE`; chặn tự duyệt request thủ công) | `403` | `403` |
| `GET /players/{id}/points` | Có (`POINT_VIEW`, `!PLAYER`) | Có (`POINT_VIEW`, `!PLAYER`) | Chỉ chính chủ (`#id == auth.name`), khác người trả `403` |
| `GET /leaderboard/me` | `403` (`!PLAYER`) | `403` (`!PLAYER`) | Có (`PLAYER`, chính chủ) |
| `GET /leaderboard` | Có (`TOUR_VIEW` \| `POINT_VIEW`) | Có (`TOUR_VIEW` \| `POINT_VIEW`) | Có (`TOUR_VIEW` \| `POINT_VIEW`, không trả PII) |

## Quy tắc truy cập Phase 6

| Nhóm API | ADMIN | CASHIER | PLAYER |
|---|---|---|---|
| `GET /dashboard` | Có (`REPORT_VIEW`) | `403` (mặc định; nếu Admin cấp `REPORT_VIEW` vẫn ẩn phần ngoài quyền khác) | `403` |
| `GET /dashboard/player` | `403` (`!PLAYER`) | `403` (`!PLAYER`) | Có (`PLAYER`, chỉ dữ liệu cá nhân) |
| `GET /reports/revenue*`, `/reports/payments`, `/reports/shifts`, `/reports/products*`, `/reports/inventory*`, `/reports/tournaments*`, `/reports/players`, `/reports/points` | Có (`REPORT_VIEW`) | `403` (trừ khi Admin chủ động cấp `REPORT_VIEW`) | `403` (tuyệt đối chặn báo cáo tài chính/vận hành) |
| `GET /reports/revenue/export`, `/reports/products/export`, `/reports/shifts/export`, `/reports/inventory/export` | Có (`REPORT_VIEW` + `REPORT_EXPORT`) | `403` (kể cả khi được cấp riêng `REPORT_VIEW`, bắt buộc có `REPORT_EXPORT`) | `403` |

## UAT 28/11/2026

Hủy lượt đăng ký sử dụng TOUR_OPERATE trên DELETE participant. ADMIN không được tự vượt quy tắc lượt đã thi đấu/kết quả. PLAYER bị từ chối hủy. Thay đổi này giữ nguyên danh sách permission hiện có.
