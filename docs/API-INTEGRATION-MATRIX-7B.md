# Ma trận API Phase 7B

Các trang cấp quyền theo /auth/me. Quyền trong bảng là điều kiện backend. Bốn operation phân ghế chỉ có caller trong kiểm thử.

| Method | Endpoint | UI | Loại | Permission | Integration | Browser | Giới hạn |
|---|---|---|---|---|---|---|---|
| POST | /api/v1/assignments/{id}/release | Phân ghế vật lý | Mutation | ADMIN hoặc CASHIER + TOUR_OPERATE | NOT_REQUIRED_BY_CURRENT_UI | Chrome qua client API, chưa có màn hình điều phối | Đối chiếu UI Tournament trong 7D. Bàn trên hóa đơn POS là bàn cafe. |
| POST | /api/v1/assignments/{id}/transfer | Phân ghế vật lý | Mutation | ADMIN hoặc CASHIER + TOUR_OPERATE | NOT_REQUIRED_BY_CURRENT_UI | Chrome qua client API, chưa có màn hình điều phối | Đối chiếu UI Tournament trong 7D. Bàn trên hóa đơn POS là bàn cafe. |
| GET | /api/v1/categories | CoreManager · Danh mục | Query | POS_PRODUCT_MANAGE hoặc POS_ORDER | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/categories | CoreManager · Danh mục | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/categories/{code} | CoreManager · Danh mục | Query | POS_PRODUCT_MANAGE hoặc POS_ORDER | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| DELETE | /api/v1/categories/{code} | CoreManager · Danh mục | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PATCH | /api/v1/categories/{code} | CoreManager · Danh mục | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/inventory | CoreManager · Kho | Query | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/inventory/adjustments | CoreManager · Kho | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | Giữ Idempotency-Key khi không nhận được phản hồi. |
| POST | /api/v1/inventory/receipts | CoreManager · Kho | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | Giữ Idempotency-Key khi không nhận được phản hồi. |
| GET | /api/v1/inventory/transactions | CoreManager · Kho | Query | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/permissions | RoleMatrixPage | Query | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/players | CoreManager · Hồ sơ hội viên | Query | ACCOUNT_VIEW (nhân sự) | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/players | CoreManager · Hồ sơ hội viên | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI · thành công và xung đột 409 | Tạo PLAYER qua API users đã tự tạo profile. POST players dành cho tài khoản đã có nhưng thiếu profile. |
| GET | /api/v1/players/{id} | CoreManager · Hồ sơ hội viên | Query | ACCOUNT_VIEW (nhân sự) hoặc PLAYER chính chủ | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PATCH | /api/v1/players/{id} | CoreManager · Hồ sơ hội viên | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/players/me | ProfilePage | Query | PLAYER chính chủ | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/products | CoreManager · Sản phẩm | Query | POS_PRODUCT_MANAGE hoặc POS_ORDER | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/products | CoreManager · Sản phẩm | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/products/{id} | CoreManager · Sản phẩm | Query | POS_PRODUCT_MANAGE hoặc POS_ORDER | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| DELETE | /api/v1/products/{id} | CoreManager · Sản phẩm | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PATCH | /api/v1/products/{id} | CoreManager · Sản phẩm | Mutation | POS_PRODUCT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/roles | RoleMatrixPage | Query | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/roles/{roleId}/permissions | RoleMatrixPage | Query | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PUT | /api/v1/roles/{roleId}/permissions | RoleMatrixPage | Mutation | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/tables | CoreManager · Bàn Poker | Query | ADMIN hoặc CASHIER + TOUR_VIEW | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/tables | CoreManager · Bàn Poker | Mutation | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/tables/{id} | CoreManager · Bàn Poker | Query | ADMIN hoặc CASHIER + TOUR_VIEW | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| DELETE | /api/v1/tables/{id} | CoreManager · Bàn Poker | Mutation | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI · thành công và xung đột 409 | — |
| PATCH | /api/v1/tables/{id} | CoreManager · Bàn Poker | Mutation | ADMIN | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/tables/{id}/assignments | Phân ghế vật lý | Query | ADMIN hoặc CASHIER + TOUR_VIEW | NOT_REQUIRED_BY_CURRENT_UI | Chrome qua client API, chưa có màn hình điều phối | Đối chiếu UI Tournament trong 7D. Bàn trên hóa đơn POS là bàn cafe. |
| POST | /api/v1/tables/{id}/assignments | Phân ghế vật lý | Mutation | ADMIN hoặc CASHIER + TOUR_OPERATE | NOT_REQUIRED_BY_CURRENT_UI | Chrome qua client API, chưa có màn hình điều phối | Đối chiếu UI Tournament trong 7D. Bàn trên hóa đơn POS là bàn cafe. |
| GET | /api/v1/users | AccountListPage / AccountFormModal | Query | ACCOUNT_VIEW (nhân sự) hoặc chính chủ cho detail | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/users | AccountListPage / AccountFormModal | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/users/{id} | AccountListPage / AccountFormModal | Query | ACCOUNT_VIEW (nhân sự) hoặc chính chủ cho detail | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PATCH | /api/v1/users/{id} | AccountListPage / AccountFormModal | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| POST | /api/v1/users/{id}/password-reset | AccountListPage / AccountFormModal | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PUT | /api/v1/users/{id}/role | AccountListPage / AccountFormModal | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PUT | /api/v1/users/{id}/status | AccountListPage / AccountFormModal | Mutation | ADMIN + ACCOUNT_MANAGE | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| GET | /api/v1/users/me/profile | ProfilePage | Query | Chính chủ | INTEGRATED_AND_VERIFIED | Chrome UI | — |
| PATCH | /api/v1/users/me/profile | ProfilePage | Mutation | Chính chủ | INTEGRATED_AND_VERIFIED | Chrome UI | — |
