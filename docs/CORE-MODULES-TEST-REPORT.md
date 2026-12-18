# Báo cáo kiểm thử Phase 3 — Core Business Management

Ngày chạy xác minh cuối: 2026-11-26  
Môi trường: Windows, JDK 23.0.2 (Maven compiler target/release Java 21), Maven Wrapper 3.9.9, Docker Desktop 29.6.1, PostgreSQL 17.12 (`postgres:17-alpine`) qua Testcontainers và Docker Compose.  
Lệnh kiểm thử: `.\mvnw.cmd clean verify` -> **BUILD SUCCESS**, tạo `Backend/target/pokercafe-0.1.0.jar`.

## 1. Tổng hợp kết quả JUnit / Integration Tests

| Bộ kiểm thử | Đạt | Lỗi | Bỏ qua | Phạm vi xác minh |
|---|---:|---:|---:|---|
| `FoundationTest` | 5 | 0 | 0 | Context, PostgreSQL, Flyway `V1`–`V8` (27 bảng), nâng cấp schema từ `V6` lên `V8` giữ dữ liệu cũ, ràng buộc SQL, health, Swagger, deny-by-default |
| `ExceptionHandlerTest` | 2 | 0 | 0 | Validation field errors, `404 NOT_FOUND`, `X-Request-ID` |
| `CoreQueriesTest` | 3 | 0 | 0 | Phân trang giới hạn `[1, 100]`, sort allowlist, bỏ qua filter trống và trim chuỗi tìm kiếm |
| `AuthIntegrationTest` (gồm `CoreApiCases`) | 19 | 0 | 0 | 15 test bảo mật Phase 2 + 4 kịch bản tích hợp toàn trình Phase 3 (`usersAndPlayers`, `catalogLifecycleAndDeletionGuards`, `stockTransactionsAreAtomic`, `occupiedTablesAndRoleCoverage`) |
| **Tổng** | **29** | **0** | **0** | Không bỏ qua test nào; toàn bộ 21 test Phase 1–2 tiếp tục vượt qua |

## 2. Chi tiết các tình huống Phase 3 đã kiểm chứng

### User & Player Management
- Tạo User (`201`), tự động tạo `player_profiles` cho `PLAYER`, tạo hồ sơ cho tài khoản `PLAYER` legacy (`201`), chặn trùng hồ sơ (`409`), chặn tạo hồ sơ cho tài khoản không phải `PLAYER` (`404`).
- Trùng `username` và `email` không phân biệt hoa thường (`409`), validation đầu vào (`400`), tìm kiếm theo `q` (bao gồm số điện thoại), bỏ qua `q` toàn khoảng trắng, có `createdAt`, không trả `passwordHash`.
- Resource Ownership: `PLAYER` đọc `GET /users/me/profile`, `GET /users/{ownId}`, `GET /players/me`, `GET /players/{ownId}` (`200`); đọc người khác bị chặn (`403`).
- Mass Assignment Prevention: gửi `role` vào `PATCH /users/me/profile` (`400`); gửi `balance` vào `PATCH /players/{id}` (`400`).

### Category & Product Management
- CRUD đầy đủ danh mục và sản phẩm; trùng `code` và trùng `name` không phân biệt hoa thường ở danh mục (`409`); trùng SKU không phân biệt hoa thường ở sản phẩm (`409`, index `uq_product_code_ci` ở `V8`).
- Danh mục không tồn tại hoặc ngừng hoạt động bị từ chối (`422`); giá âm bị từ chối (`400`); gán `stock` hoặc `trackInventory` trong `PATCH /products/{id}` bị từ chối (`400`); tạo với `trackInventory=false` tạo `stock=NULL` và đổi `available` không làm sai lệch `stock`.
- Phân trang nhiều trang (`page=0`, `page=1`, `size=2`, `sort=price,desc`) và lọc theo `category`, `available`, `maxStock`.
- Bảo vệ xóa: xóa danh mục đang có sản phẩm (`409`), xóa sản phẩm chưa có giao dịch (`204`), xóa danh mục rỗng (`204`), xóa sản phẩm đã có lịch sử kho (`409`).

### Inventory Transaction, Rollback & Concurrency
- Thiếu `Idempotency-Key` (`400`), `quantity=0` hoặc nhập kho âm (`422`), sản phẩm `trackInventory=false` (`422`).
- Idempotency replay với cùng `actor + Idempotency-Key + payload` trả lại kết quả cũ (`200`) không cộng dồn; dùng lại khóa với `operation`, `quantity` hoặc `reason` khác trả `409`.
- **Transaction Rollback**: điều chỉnh làm âm kho trả `409`, kiểm tra trực tiếp `products.stock`, tổng dòng `inventory_transactions` và tổng bản ghi `audit_logs` không thay đổi.
- **Concurrency 2 luồng**: `CyclicBarrier(2)` rút `-4` đồng thời từ tồn `5` -> đúng một `200`, một `409`, không âm kho.
- **Concurrency 4 luồng hỗn hợp**: `CyclicBarrier(4)` thực hiện đồng thời `+3`, `+5`, `-2`, `-1` từ tồn `10` -> cả 4 yêu cầu đều `200`, tồn kho cuối đúng bằng `15`, tổng `quantity_delta` khớp `15`, không mất cập nhật.
- Trigger `immutable_inventory` chặn cả `DELETE` lẫn `UPDATE` trên `inventory_transactions` (`SQLSTATE 23514`).

### Poker Tables, RBAC & Audit Logging
- Tạo/sửa bàn, trùng `label` không phân biệt hoa thường (`409`), `capacity=0` (`400`).
- Khi ghế số 5 đang có người ngồi: giảm `capacity` xuống `4` (`409`), tắt `active` (`409`), đặt `capacity=5` (`200`). Sau khi trả ghế (`released_at IS NOT NULL`): giảm `capacity=3` và tắt `active` (`200`), xóa bàn vẫn bị chặn (`409`) để giữ lịch sử. Bàn chưa từng dùng xóa thành công (`204`).
- `CASHIER` bị chặn (`403`) trên `/inventory/**` và mọi thao tác ghi của User, Player, Category, Product, Inventory, Table; thu hồi động quyền `ACCOUNT_VIEW` của `CASHIER` khiến `GET /users` và `GET /players` lập tức trả `403` trong khi `/users/me/profile` vẫn `200`.
- Kiểm tra `audit_logs` (`action`, `actor_id`, `target`, `details='{"result":"SUCCESS"}'`) cho toàn bộ sự kiện `USER_*`, `PLAYER_*`, `CATEGORY_*`, `PRODUCT_*`, `INVENTORY_*`, `TABLE_*`.

## 3. Kiểm thử HTTP thực tế trên Docker Compose

Chạy stack độc lập `pj-poker-p3-verify` (`postgres:17-alpine` + image build từ `Backend/Dockerfile`, profile `dev`, cổng `18475`, volume riêng):
- `db` và `app` đạt `Healthy`; `GET /actuator/health` trả `UP`; `GET /v3/api-docs` trả `29` path entries.
- Đăng nhập tài khoản Admin bootstrap qua `GET /auth/csrf` + `POST /auth/login`, lấy `GET /auth/me` (15 permissions) và `GET /users/me/profile`.
- Tạo user `PLAYER`, truy vấn `GET /players?q=player01`, tạo category, tạo product (`stock=0`), gọi `POST /inventory/receipts` 2 lần cùng `Idempotency-Key` (trùng `id` và `afterStock=12`), tạo/cập nhật/xóa `poker_tables`, cuối cùng `POST /auth/logout` thành công.
- Đã dọn toàn bộ container, network, volume và image thử nghiệm `pj-poker-p3-verify`.

## 4. Giới hạn chưa kiểm chứng

- Chưa thử tải nhiều instance Backend chạy song song sau Cloud Run / reverse proxy thực tế.
- Tích hợp giao diện Frontend (hiện dùng store mô phỏng độc lập) chưa thực hiện ở Phase 3 (dự kiến Phase 7).
