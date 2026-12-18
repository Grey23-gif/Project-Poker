# API Integration Matrix

Inventory from the running Spring OpenAPI document. Paths include the API version. Các checkpoint bên dưới ghi chi tiết quyền và kiểm tra Chrome.

| Method | Endpoint | Request body | Success response | Frontend | Verification |
|---|---|---|---|---|---|
| POST | /api/v1/assignments/{id}/release | — | AssignmentView | Phân ghế vật lý | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/assignments/{id}/transfer | TransferInput | AssignmentView | Phân ghế vật lý | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/auth/change-password | Change | — | Login / session / profile | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/auth/csrf | — | Csrf | Login / session / profile | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/auth/login | Login | Access | Login / session / profile | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/auth/logout | — | — | Login / session / profile | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/auth/logout-all | — | — | Login / session / profile | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/auth/me | — | Profile | Login / session / profile | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/auth/refresh | — | Access | Login / session / profile | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/categories | — | PageCategory | CoreManager · Danh mục | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/categories | Create | Category | CoreManager · Danh mục | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/categories/{code} | — | Category | CoreManager · Danh mục | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/categories/{code} | — | — | CoreManager · Danh mục | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/categories/{code} | Edit | Category | CoreManager · Danh mục | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/dashboard | — | DashboardReport | Tổng quan quản trị | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/dashboard/player | — | PlayerDashboardReport | Cổng hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/inventory | — | PageStock | CoreManager · Kho | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/inventory/adjustments | Input | Movement | CoreManager · Kho | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/inventory/receipts | Input | Movement | CoreManager · Kho | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/inventory/transactions | — | PageMovement | CoreManager · Kho | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/leaderboard | — | PageLeaderboardEntry | Bảng xếp hạng | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/leaderboard/me | — | LeaderboardMeView | Bảng xếp hạng · Hạng của tôi | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/me/point-transactions | — | PagePointTransactionView | Điểm của tôi / Cổng hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/orders | — | PageOrderView | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders | CreateOrderInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/orders/{id} | — | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/orders/{id} | UpdateOrderInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders/{id}/cancel | CancelInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders/{id}/checkout | CheckoutInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders/{id}/items | OrderItemInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/orders/{id}/items/{itemId} | — | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/orders/{id}/items/{itemId} | UpdateItemInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders/{id}/payment/confirm | ConfirmPaymentInput | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/orders/{id}/refresh-prices | — | OrderDetail | Giỏ hàng POS / Lịch sử hóa đơn | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/payments | — | PagePaymentView | Lịch sử hóa đơn → Thanh toán | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/permissions | — | Codes | RoleMatrixPage | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/players | — | PagePlayer | CoreManager · Hồ sơ hội viên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/players | Create | Player | CoreManager · Hồ sơ hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/players/{id} | — | Player | CoreManager · Hồ sơ hội viên | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/players/{id} | Edit | Player | CoreManager · Hồ sơ hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/players/{id}/points | — | PlayerPointsSummary | Cổng hội viên / Điểm của tôi | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/players/{id}/tournaments | — | array | Cổng hội viên / Điểm của tôi | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/players/me | — | Player | ProfilePage | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/point-requests | — | PagePointRequestSummary | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/point-requests | CreatePointRequestInput | PointRequestDetail | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/point-requests/{id} | — | PointRequestDetail | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/point-requests/{id}/approve | ApprovePointRequestInput | PointRequestDetail | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/point-requests/{id}/reject | RejectPointRequestInput | PointRequestDetail | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/point-transactions | — | PagePointTransactionView | Quản lý điểm / Top Tour | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/products | — | PageProduct | CoreManager · Sản phẩm | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/products | Create | Product | CoreManager · Sản phẩm | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/products/{id} | — | Product | CoreManager · Sản phẩm | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/products/{id} | — | — | CoreManager · Sản phẩm | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/products/{id} | Edit | Product | CoreManager · Sản phẩm | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/inventory | — | InventoryReport | Tồn hiện tại và biến động kỳ | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/inventory/export | — | string | Xuất CSV tồn kho | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/inventory/movements | — | PageInventoryMovementRow | Lịch sử biến động kho | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/payments | — | PaymentReport | Thanh toán, đã xác nhận và đang chờ | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/players | — | PlayerReport | Câu lạc bộ → Hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/points | — | PointReport | Câu lạc bộ → Điểm hội viên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/products | — | ProductSalesReportResponse | Doanh số sản phẩm | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/products/export | — | string | Xuất CSV sản phẩm | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/products/top-selling | — | array | Bảng và biểu đồ sản phẩm bán chạy | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/revenue | — | RevenueSummary | Doanh thu, KPI và so sánh kỳ | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/revenue/by-category | — | CategoryRevenueReport | Bảng và biểu đồ danh mục | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/revenue/by-payment-method | — | PaymentReport | Biểu đồ tròn của kỳ | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/revenue/export | — | string | Xuất File CSV trên Doanh thu | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/revenue/trend | — | RevenueTrendReport | Biểu đồ phân bổ doanh thu | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/shifts | — | ShiftReportResponse | Đối soát ca và tùy chọn lọc ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/shifts/export | — | string | Xuất CSV ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/tournaments | — | TournamentReport | Câu lạc bộ → Giải đấu | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/reports/tournaments/participants | — | PageTournamentParticipantReportRow | Câu lạc bộ → Người tham gia | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/roles | — | Codes | RoleMatrixPage | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/roles/{roleId}/permissions | — | Codes | RoleMatrixPage | INTEGRATED_AND_VERIFIED |
| PUT | /api/v1/roles/{roleId}/permissions | Grants | — | RoleMatrixPage | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shifts | — | PageShiftView | Ca đang hoạt động / Lịch sử ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shifts/{id} | — | ShiftView | Ca đang hoạt động / Lịch sử ca | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/shifts/{id}/close | CloseInput | ShiftView | Ca đang hoạt động / Lịch sử ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shifts/{id}/orders | — | PageOrderView | Ca đang hoạt động / Lịch sử ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shifts/{id}/summary | — | ShiftSummary | Ca đang hoạt động / Lịch sử ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shifts/current | — | ShiftView | Header / POS / Ca làm việc | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/shifts/open | OpenInput | ShiftView | Mẫu ca / Mở ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/shift-templates | — | array | Mẫu ca / Mở ca | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tables | — | PageTableView | CoreManager · Bàn Poker | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tables | Create | TableView | CoreManager · Bàn Poker | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tables/{id} | — | TableView | CoreManager · Bàn Poker | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/tables/{id} | — | — | CoreManager · Bàn Poker | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/tables/{id} | Edit | TableView | CoreManager · Bàn Poker | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tables/{id}/assignments | — | array | Phân ghế vật lý | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tables/{id}/assignments | AssignInput | AssignmentView | Phân ghế vật lý | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournaments | — | PageSessionView | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments | CreateSessionInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournaments/{id} | — | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/tournaments/{id} | UpdateSessionInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{id}/cancel | CancelSessionInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{id}/close-buy-in | CloseBuyInInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{id}/end | EndSessionInput | SessionDetail | Xác nhận kết thúc và kết quả | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournaments/{id}/history | — | array | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{id}/reset | ResetSessionInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{id}/statistics-adjustments | StatisticsAdjustmentInput | SessionDetail | Danh sách / Tổng quan phiên | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournaments/{sessionId}/clock | — | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/next-level | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/pause | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/previous-level | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/reset-level | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/resume | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/clock/start | ClockCommandInput | ClockView | Tournament Clock | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournaments/{sessionId}/participants | — | array | Danh sách người tham gia | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/participants | RegisterParticipantInput | ParticipantView | Danh sách người tham gia | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/tournaments/{sessionId}/participants/{participantId} | CancelSessionInput (reason) | — | Danh sách người tham gia | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/tournaments/{sessionId}/participants/{participantId} | UpdateParticipantInput | ParticipantView | Danh sách người tham gia | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournaments/{sessionId}/participants/{participantId}/eliminate | EliminateParticipantInput | ParticipantView | Danh sách người tham gia | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournament-templates | — | PageTemplateSummary | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournament-templates | CreateTemplateInput | TemplateDetail | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/tournament-templates/{id} | — | TemplateDetail | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| DELETE | /api/v1/tournament-templates/{id} | — | — | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/tournament-templates/{id} | UpdateTemplateInput | TemplateDetail | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/tournament-templates/{id}/copy | CopyTemplateInput | TemplateDetail | Mẫu giải / Blind & Break | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/users | — | PageUserView | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/users | Create | UserView | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/users/{id} | — | UserView | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/users/{id} | Edit | UserView | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| POST | /api/v1/users/{id}/password-reset | Reset | — | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| PUT | /api/v1/users/{id}/role | Assign | — | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| PUT | /api/v1/users/{id}/status | Status | — | AccountListPage / AccountFormModal | INTEGRATED_AND_VERIFIED |
| GET | /api/v1/users/me/profile | — | UserView | ProfilePage | INTEGRATED_AND_VERIFIED |
| PATCH | /api/v1/users/me/profile | Edit | UserView | ProfilePage | INTEGRATED_AND_VERIFIED |

Permissions, tiêu chí xác minh và các giới hạn của 7B ở [ma trận chi tiết](API-INTEGRATION-MATRIX-7B.md).

Xem [ma trận 7C](API-INTEGRATION-MATRIX-7C.md) để đối chiếu POS, ca và thanh toán.

Xem [ma trận 7D](API-INTEGRATION-MATRIX-7D.md) cho giải đấu, đồng hồ, lịch sử và điểm hội viên.

Xem [ma trận 7E](API-INTEGRATION-MATRIX-7E.md) cho Dashboard, báo cáo, bộ lọc và xuất CSV.

7F đối chiếu 127 method/path. Bốn operation phân ghế có kiểm thử HTTP trong core.spec.ts và chưa có màn hình điều phối.

Quản lý bàn tại trang giải dùng bốn API phân ghế, phân ghế khi đăng ký qua participant API trong cùng transaction.

## Phase 8A production ingress

API contract và UI operation vẫn 127/127; không thêm endpoint, permission hoặc migration trong Phase8. Pages chuyển /api/v1/* tới fixed origin với chữ ký HMAC; JWT/CSRF/RBAC/ownership giữ nguyên. 26 Chrome hồi quy và hai-instance HTTPS smoke đã chạy lại sau nâng cấp Spring. Xem PHASE-8A-TEST-REPORT.md. Hosted provider behavior còn chờ 8C được ủy quyền.
