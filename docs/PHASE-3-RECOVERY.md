# Phase 3 Recovery Matrix

Ngày đánh giá ban đầu: 2026-11-26  
Ngày hoàn tất & xác minh cuối: 2026-11-26  

## Trạng thái Git lúc tiếp quản

- Branch `master`, commit gần nhất `230a1ca feat(backend): complete phase 1 foundation`.
- Staging index (`git diff --cached`): 57 file của Phase 1 + Phase 2 (`V1`–`V6`, auth, permission, security, audit, docs, tests) đã stage nhưng chưa commit.
- Unstaged modified (`git diff`): 3 file Codex chỉnh dở cho Phase 3 (`SecurityConfig.java`, `AuthIntegrationTest.java`, `FoundationTest.java`).
- Untracked (`git ls-files --others`): 10 file mới của Phase 3 (`CoreQueries.java`, `UserController.java`, `PlayerController.java`, `CategoryController.java`, `ProductController.java`, `InventoryController.java`, `TableController.java`, `V7__core_management.sql`, `CoreApiCases.java`, `CoreQueriesTest.java`).
- Baseline lúc tiếp quản (`.\mvnw.cmd clean verify`): **26/26 tests passed**.

> Lưu ý kiến trúc: Theo `docs/ARCHITECTURE.md`, module Phase 3 dùng `JdbcTemplate` + Java `record` DTO + `CoreQueries` thay cho JPA Entity/Mapper riêng (ngoại trừ `permission.Role`).

## Bảng so sánh trạng thái lúc tiếp quản và sau hoàn thiện

| # | Module | Lúc tiếp quản | Sau hoàn thiện | Bằng chứng xác minh |
|---|---|---|---|---|
| 1 | User Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `UserController` (6 endpoints: `GET /users`, `GET /users/me/profile`, `GET /users/{id}`, `POST /users`, `PATCH /users/{id}`, `PATCH /users/me/profile`), `UserView` có `createdAt`, tìm kiếm `q` theo `username`/`fullName`/`email`/`phone`, `trim` email, ownership check trên `/me/profile` và `/{id}`, mass assignment bị chặn (`400`), `CoreApiCases.usersAndPlayers`. |
| 2 | Player Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `PlayerController` (5 endpoints: `GET /players`, `GET /players/me`, `GET /players/{id}`, `POST /players`, `PATCH /players/{id}`), `q` tìm theo `fullName`/`username`/`email`/`id`/`phone`, ownership cho `PLAYER`, chặn sửa `balance` (`400`), không có `DELETE`, `CoreApiCases.usersAndPlayers`. |
| 3 | Category Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `V7` (`categories`, `uq_category_name`, 6 seed), `CategoryController` (5 endpoints gồm `DELETE /categories/{code}`), khóa `FOR UPDATE` + kiểm tra tham chiếu từ `products` (`409`), filter `q` & `active`, `CoreApiCases.catalogLifecycleAndDeletionGuards`. |
| 4 | Product Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `ProductController` (5 endpoints gồm `DELETE /products/{id}`), `V8` (`uq_product_code_ci`), `trackInventory` (`false` -> `stock=NULL` chỉ lúc tạo, không sửa qua `PATCH`), chặn sửa `stock` (`400`), kiểm tra lịch sử `order_items`/`inventory_transactions` trước khi xóa (`409`), audit `PRODUCT_PRICE_CHANGED`, `CoreApiCases.catalogLifecycleAndDeletionGuards`. |
| 5 | Inventory Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `V7` (`inventory_transactions` columns + `UNIQUE(actor_id, request_key)` + trigger `immutable_inventory`), `InventoryController` (4 endpoints: `GET /inventory`, `GET /inventory/transactions`, `POST /inventory/receipts`, `POST /inventory/adjustments`), `pg_advisory_xact_lock`, `FOR UPDATE`, `Idempotency-Key`, chặn tồn kho âm (`409`), chặn sản phẩm không theo dõi kho (`422`), test rollback & concurrency 2 và 4 luồng (`CoreApiCases.stockTransactionsAreAtomic`). |
| 6 | Poker Table Management | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `V7` (`poker_tables.capacity`/`active` + trigger `validate_seat`), `V8` (`uq_poker_table_label_ci`), `TableController` (5 endpoints gồm `DELETE /tables/{id}`), chặn giảm `capacity` < ghế đang ngồi hoặc tắt `active` khi có người ngồi (`409`), chặn xóa khi có lịch sử `table_assignments` (`409`), `CoreApiCases.occupiedTablesAndRoleCoverage`. |
| 7 | Authorization | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `SecurityConfig` + `@PreAuthorize` trên tất cả 8 controller (44 endpoints), test `401`/`403`, ownership trên `/users/{id}`, `/users/me/profile`, `/players/{id}`, `/players/me`, test thu hồi động quyền `ACCOUNT_VIEW` của `CASHIER`. |
| 8 | Audit Logging | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `SecurityAudit` ghi cùng transaction cho toàn bộ thao tác tạo, sửa, đổi giá, nhập/điều chỉnh kho, đổi trạng thái bàn và xóa (`USER_*`, `PLAYER_*`, `CATEGORY_*`, `PRODUCT_*`, `INVENTORY_*`, `TABLE_*`), được kiểm chứng bằng assertion trên `audit_logs`. |
| 9 | Database Migration | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `V1`–`V8` (27 bảng), `FoundationTest` xác minh cả cài mới lẫn nâng cấp từ `V6` lên `V8` giữ nguyên dữ liệu cũ. |
| 10 | Testing | `PARTIALLY_IMPLEMENTED` | `COMPLETED_AND_VERIFIED` | `.\mvnw.cmd clean verify`: **29/29 passed, 0 failed, 0 skipped** (`AuthIntegrationTest` 19, `FoundationTest` 5, `CoreQueriesTest` 3, `ExceptionHandlerTest` 2) + kiểm thử HTTP thực tế trên Docker Compose. |
| 11 | Documentation | `NOT_STARTED` | `COMPLETED_AND_VERIFIED` | Cập nhật `PHASE-3-RECOVERY.md`, `BACKEND-PROGRESS.md`, `API-CONTRACT.md`, `DATABASE.md`, `ERD.md`, `BUSINESS-RULES.md`, `PERMISSION-MATRIX.md`, `CORE-MODULES.md`, `CORE-MODULES-TEST-REPORT.md`, `HANDOVER.md`, `Backend/README.md`, `AGENTS.md`. |

## Ma trận 13 lớp kiểm soát kỹ thuật (sau hoàn thiện)

| Module | Entity | Repository | Service | Controller | DTO | Validation | Authz | Tx | DB Constraint | Audit | Unit Test | Int Test | API Doc |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| User | Jdbc | `Accounts` + `CoreQueries` | Controller + `Administration` | `UserController` | `UserView`, `Create`, `Edit` | Jakarta + `Accounts.hash` | `@PreAuthorize` + ownership | `@Transactional` | `uq_username`, `uq_email` | `USER_CREATED`, `USER_UPDATED` | `CoreQueriesTest` (3) | `CoreApiCases` | Swagger |
| Player | Jdbc | `CoreQueries` | Controller | `PlayerController` | `Player`, `Create`, `Edit` | Jakarta + UUID | `@PreAuthorize` + ownership | `@Transactional` | PK=FK `users`, `balance>=0` | `PLAYER_CREATED`, `PLAYER_UPDATED` | `CoreQueriesTest` | `CoreApiCases` | Swagger |
| Category | Jdbc | `CoreQueries` | Controller | `CategoryController` | `Category`, `Create`, `Edit` | Jakarta `@Pattern` | `@PreAuthorize` | `@Transactional` + `FOR UPDATE` | PK `code`, `uq_category_name`, FK | `CATEGORY_CREATED/UPDATED/DELETED` | `CoreQueriesTest` | `CoreApiCases` | Swagger |
| Product | Jdbc | `CoreQueries` | Controller | `ProductController` | `Product`, `Create`, `Edit` | Jakarta + active category | `@PreAuthorize` | `@Transactional` + `FOR UPDATE` | `uq_product_code_ci`, `fk_product_category`, `price>=0`, `stock>=0` | `PRODUCT_CREATED/UPDATED/PRICE_CHANGED/DELETED` | `CoreQueriesTest` | `CoreApiCases` | Swagger |
| Inventory | Jdbc | `CoreQueries` | Controller | `InventoryController` | `Stock`, `Movement`, `Input` | Jakarta + `quantity!=0` | `@PreAuthorize` | `@Transactional` + `FOR UPDATE` + advisory lock | `UNIQUE(actor_id, request_key)`, CHECK, trigger `immutable_inventory` | `INVENTORY_RECEIVED/ADJUSTED` | `CoreQueriesTest` | `CoreApiCases` (concurrency + rollback) | Swagger |
| Poker Table | Jdbc | `CoreQueries` | Controller | `TableController` | `TableView`, `Create`, `Edit` | Jakarta `@Positive` | `@PreAuthorize` | `@Transactional` + `FOR UPDATE` | `uq_poker_table_label_ci`, `capacity>0`, trigger `validate_seat` | `TABLE_CREATED/UPDATED/STATUS_CHANGED/DELETED` | `CoreQueriesTest` | `CoreApiCases` | Swagger |
