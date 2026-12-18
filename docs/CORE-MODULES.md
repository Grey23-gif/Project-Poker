# Tài liệu các module lõi Phase 3

Các module Phase 3 mở rộng Modular Monolith theo mô hình Package-by-Feature (`com.pokercafe.*`), dùng `JdbcTemplate`, `CoreQueries`, `@Transactional`, Jakarta Validation, Spring Security `@PreAuthorize` và `SecurityAudit`.

## 1. Common Query Infrastructure (`com.pokercafe.common.CoreQueries`)

- `Page<T>(items, page, size, totalElements)`: chuẩn phân trang `page >= 0`, `1 <= size <= 100`.
- Sort allowlist: chỉ chấp nhận cột trong `Map<String, String>` và chiều `asc`/`desc`; sai trả `422 BUSINESS_RULE`.
- `filter(args, condition, value)`: bỏ qua `null` hoặc chuỗi toàn khoảng trắng, tự động `strip()` từ khóa chuỗi để tránh lọc nhầm.
- `exists(sql, args)`: kiểm tra tham chiếu dữ liệu trước thao tác xóa.

## 2. User Management (`com.pokercafe.user.UserController`)

- **Endpoints**:
  - `GET /api/v1/users`: phân trang, lọc `q` (`username`, `full_name`, `email`, `phone`), `role`, `active`; sort (`username`, `fullName`, `createdAt`).
  - `GET /api/v1/users/me/profile`: đọc hồ sơ chi tiết của chính người dùng đang đăng nhập.
  - `GET /api/v1/users/{id}`: chính chủ (`#id == subject`) hoặc nhân sự có quyền `ACCOUNT_VIEW` (không phải `PLAYER`).
  - `POST /api/v1/users`: tạo tài khoản (`ADMIN` + `ACCOUNT_MANAGE`), băm BCrypt cost 12 qua `Accounts.hash`, tự động tạo `player_profiles` nếu `role = PLAYER`.
  - `PATCH /api/v1/users/{id}`: cập nhật `fullName`, `email`, `phone`, `avatarUrl` (`ADMIN` + `ACCOUNT_MANAGE`).
  - `PATCH /api/v1/users/me/profile`: chính chủ cập nhật thông tin liên hệ của bản thân.
- **Bảo mật & Toàn vẹn**: Không trả `passwordHash`; tái sử dụng `PUT /users/{id}/role`, `PUT /users/{id}/status`, `POST /users/{id}/password-reset` của Phase 2 (có khóa bảo vệ Admin hoạt động cuối cùng); `uq_username` và `uq_email` không phân biệt hoa thường; DTO tách riêng ngăn Mass Assignment (`role`, `active`, `balance`).

## 3. Player Management (`com.pokercafe.player.PlayerController`)

- **Endpoints**:
  - `GET /api/v1/players`: phân trang, lọc `q` (`full_name`, `username`, `email`, `id`, `phone`), `active` (`u.active AND p.active`); sort (`fullName`, `memberCode`).
  - `GET /api/v1/players/me`: hội viên (`PLAYER`) xem hồ sơ của chính mình.
  - `GET /api/v1/players/{id}`: chính chủ `PLAYER` hoặc nhân sự có `ACCOUNT_VIEW`.
  - `POST /api/v1/players`: gán `player_profiles` cho tài khoản `PLAYER` chưa có hồ sơ (`404` nếu user không tồn tại hoặc không mang role `PLAYER`, `409` nếu đã có hồ sơ).
  - `PATCH /api/v1/players/{id}`: cập nhật `fullName`, `phone`, `active` trên `player_profiles` (`ADMIN` + `ACCOUNT_MANAGE`).
- **Quy tắc**: Không nhận `balance` qua DTO (`400`), không có `DELETE` để bảo toàn lịch sử điểm và hóa đơn.

## 4. Category Management (`com.pokercafe.product.CategoryController`)

- **Bảng `categories` (V7)**: `code` (PK), `name` (unique không phân biệt hoa thường `uq_category_name`), `sort_order >= 0`, `active`. Seed 6 danh mục mặc định từ FE.
- **Endpoints**: `GET /categories`, `GET /categories/{code}`, `POST /categories`, `PATCH /categories/{code}`, `DELETE /categories/{code}`.
- **Bảo vệ tham chiếu**: `DELETE` khóa dòng danh mục `FOR UPDATE` và từ chối `409 CONFLICT` nếu có sản phẩm tham chiếu (`fk_product_category`).

## 5. Product Management (`com.pokercafe.product.ProductController`)

- **Endpoints**: `GET /products`, `GET /products/{id}`, `POST /products`, `PATCH /products/{id}`, `DELETE /products/{id}`.
- **Kiểu dữ liệu & Quy tắc**: Giá bán (`price`) và giá vốn (`costPrice`) dùng `long`/`Long` (`BIGINT` VND, `>= 0`). Danh mục phải tồn tại và đang `active` (khóa `FOR SHARE` khi tạo/sửa sản phẩm). SKU duy nhất không phân biệt hoa thường và khoảng trắng biên qua `uq_product_code_ci` (V8).
- **Quản lý tồn kho an toàn**: Không nhận `stock` khi tạo hoặc sửa (`400`). Hỗ trợ `trackInventory` lúc tạo (`true`/mặc định -> `stock = 0`; `false` -> `stock = NULL`); `PATCH /products/{id}` không thể đổi `stock` hay `trackInventory`.
- **Bảo vệ xóa**: `DELETE` khóa dòng sản phẩm `FOR UPDATE` và từ chối `409 CONFLICT` nếu có tham chiếu trong `order_items` hoặc `inventory_transactions`.

## 6. Inventory Management (`com.pokercafe.inventory.InventoryController`)

- **Endpoints**:
  - `GET /api/v1/inventory`: xem tồn kho hiện tại, lọc `q` và `maxStock`.
  - `GET /api/v1/inventory/transactions`: lịch sử biến động kho, lọc `productId`, `operation`, `q`.
  - `POST /api/v1/inventory/receipts`: nhập kho (`quantity > 0`), bắt buộc header `Idempotency-Key` (UUID).
  - `POST /api/v1/inventory/adjustments`: điều chỉnh tăng/giảm (`quantity != 0`), bắt buộc `Idempotency-Key` (UUID).
- **Concurrency & Idempotency**:
  1. Lấy `pg_advisory_xact_lock(hashtextextended(actor + key, 0))` chống race condition khi retry đồng thời cùng khóa.
  2. Kiểm tra `(actor_id, request_key)`: nếu trùng hoàn toàn (`productId`, `quantity`, `operation`, `reason`) trả về kết quả cũ (`200`); nếu khác tham số trả `409 CONFLICT`.
  3. Khóa dòng sản phẩm `FOR UPDATE`, từ chối `422` nếu sản phẩm không theo dõi kho (`stock == null`).
  4. Kiểm tra tồn kho sau biến động `>= 0` và `<= Integer.MAX_VALUE` (`409 CONFLICT` nếu âm/tràn).
  5. Cập nhật `products.stock`, ghi `inventory_transactions` (có trigger `immutable_inventory` chặn UPDATE/DELETE) và ghi `audit_logs` trong cùng transaction.

## 7. Poker Table Management (`com.pokercafe.table.TableController`)

- **Endpoints**: `GET /tables`, `GET /tables/{id}`, `POST /tables`, `PATCH /tables/{id}`, `DELETE /tables/{id}`.
- **Quy tắc & Ràng buộc**:
  - `label` duy nhất không phân biệt hoa thường và khoảng trắng biên qua `uq_poker_table_label_ci` (V8).
  - `capacity > 0`. Khi `PATCH`, khóa dòng bàn `FOR UPDATE` và kiểm tra ghế đang ngồi cao nhất (`released_at IS NULL`): từ chối `409 CONFLICT` nếu `capacity < highest` hoặc `active = false` khi còn ghế đang ngồi.
  - Trigger `validate_occupied_seat` (V7) khóa `poker_tables FOR UPDATE` khi gán ghế để chống race condition giữa xếp ghế và sửa/vô hiệu hóa bàn.
  - `DELETE` khóa `FOR UPDATE` và từ chối `409 CONFLICT` nếu bàn từng có bản ghi trong `table_assignments` (kể cả đã trả ghế).
