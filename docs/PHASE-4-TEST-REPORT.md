# Báo cáo kiểm thử Phase 4 — POS, Payment, Shift & Seat Assignment

Ngày xác minh cuối: 2026-11-26  
Môi trường: Windows, JDK 23.0.2 (Maven compiler release Java 21), Maven Wrapper 3.9.9, Docker Desktop 29.6.1, PostgreSQL 17.12 (`postgres:17-alpine`) qua Testcontainers và Docker Compose.  
Lệnh kiểm thử: `.\mvnw.cmd clean verify` -> **BUILD SUCCESS**, tạo `Backend/target/pokercafe-0.1.0.jar`.

## 1. Tổng hợp kết quả JUnit / Integration Tests

| Bộ kiểm thử | Đạt | Lỗi | Bỏ qua | Phạm vi xác minh |
|---|---:|---:|---:|---|
| `FoundationTest` | 5 | 0 | 0 | Context, PostgreSQL, Flyway `V1`–`V9` (27 bảng), nâng cấp `V6 → V8 → V9` giữ dữ liệu mẫu, trigger bất biến đơn/payment/order_items, deny-by-default |
| `ExceptionHandlerTest` | 2 | 0 | 0 | Bean validation field errors, `404 NOT_FOUND`, `X-Request-ID` |
| `CoreQueriesTest` | 3 | 0 | 0 | Phân trang `[1, 100]`, sort allowlist, filter blank string & trim |
| `PosPricingTest` | 2 | 0 | 0 | Tính giảm giá `HALF_UP` VND, biên `0%`–`100%`, từ chối subtotal/discount âm |
| `AuthIntegrationTest` (gồm `CoreApiCases` + `Phase4Cases`) | 23 | 0 | 0 | 15 test Phase 2 + 4 test Phase 3 + 4 test Phase 4 (`shiftLifecycleReconciliationAndConcurrency`, `orderLifecyclePricingPermissionsAndPayments`, `multiItemRollbackAndConcurrentCheckoutInventoryRaces`, `tableSeatAssignmentsAndConcurrency`) |
| **Tổng** | **35** | **0** | **0** | Toàn bộ 29 test Phase 1–3 vượt qua; 6 test Phase 4 mới (gồm 2 unit + 4 kịch bản tích hợp/cạnh tranh toàn trình) vượt qua |

> Làm rõ số liệu tồn kho trong `CoreApiCases.stockTransactionsAreAtomic`: Sản phẩm bắt đầu `0`, nhận `+5`, rút `-4` trong race 2 luồng (`stock = 1`), nạp bù `+9` (`stock = 10`) để làm tiền đề an toàn, sau đó 4 luồng đồng thời chạy `+3, +5, -2, -1` (tổng delta của 4 luồng là `+5`). Tồn kho cuối = `15` (`10 + 5`) và tổng 7 dòng `inventory_transactions` của sản phẩm = `+15`.

## 2. Kết quả Transaction & Concurrency Tests (PostgreSQL thật)

| Tình huống kiểm thử | Cơ chế bảo vệ | Kết quả thực tế |
|---|---|---|
| 2 request mở ca đồng thời (`CyclicBarrier(2)`) | `uq_single_open_shift` | Đúng một `201`, một `409`; chỉ 1 ca mở |
| 2 request đóng cùng 1 ca (`CyclicBarrier(2)`) | `SELECT ... FROM shifts FOR UPDATE` + `closed_at IS NULL` | Đúng một `200`, một `409`; chỉ 1 `cash_reconciliations` |
| 2 request checkout cùng 1 Order (`CyclicBarrier(2)`) | `shifts FOR UPDATE` → `orders FOR UPDATE` + `checkout_key` | Đúng một `200`, một `409`; chỉ 1 `payments` & 1 lần trừ kho |
| 2 Order đồng thời mua 1 đơn vị tồn cuối (`CyclicBarrier(2)`) | Khóa `products` theo UUID tăng dần `FOR UPDATE` | Đúng một `200`, một `409`; tồn kho cuối `0`, không âm |
| Checkout vs `InventoryController` trừ `-1` (`CyclicBarrier(2)`) | Cùng row-lock `products FOR UPDATE` | Đúng một `200`, một `409`; tồn kho cuối `0` |
| Hủy đơn vs Checkout cùng 1 Order (`CyclicBarrier(2)`) | Cùng row-lock `orders FOR UPDATE` | Đúng một `200`, một `409` |
| Thêm món vs Checkout cùng 1 Order (`CyclicBarrier(2)`) | Cùng row-lock `orders FOR UPDATE` | Serialized nhất quán (`200+200` hoặc `200+409`), `payment.orderTotal == order.total` |
| Đóng ca vs Checkout (`CyclicBarrier(2)`) | Khóa `shifts` trước `orders` (không deadlock) | Đóng ca `200`, checkout `200` hoặc `409`; nếu `200` thì đối soát khớp hoàn toàn |
| Rollback đa sản phẩm khi món 2 thiếu tồn (`5` & `1`, mua `2` & `2`) | `@Transactional` | Trả `409`; tồn món 1 giữ nguyên `5`, 0 `inventory_transactions`, 0 `payments`, đơn giữ `DRAFT`, 0 audit `CHECKOUT_COMPLETED` |
| 2 request phân ghế vào cùng ghế (`CyclicBarrier(2)`) | `poker_tables FOR UPDATE` + `uq_occupied_seat` | Đúng một `201`, một `409` |

## 3. Kiểm thử HTTP thực tế trên Docker Compose & PostgreSQL

### Stack `dev` (`pj-poker-p4-verify`, cổng `18476`, `postgres:17-alpine`)
1. `GET /actuator/health` → `200 UP`.
2. Bootstrap Admin đăng nhập, tạo tài khoản `CASHIER` và `PLAYER`; cả 3 role đăng nhập thành công.
3. Cashier `GET /shift-templates` → `POST /shifts/open` (`openingCash = 1,000,000`) → `201 OPEN` (`SHIFT-261126-001`).
4. Admin tạo danh mục `P4_CAT`, sản phẩm `P4-CF` (giá `35,000`), nhập kho `10` → `stock = 10`.
5. Cashier tạo đơn `DRAFT` gắn `customerId`, `tableLabel = 'Bàn 1'`, `discountPercent = 10`, thêm 2 món → `subtotal = 70,000`, `total = 63,000`.
6. Cashier `POST /orders/{id}/checkout` bằng `CASH` (`amountReceived = 100,000`) → `200 PAID`, `changeAmount = 37,000`; replay cùng `Idempotency-Key` trả payload giống hệt (`equal = True`).
7. Đối chiếu qua API & trực tiếp PostgreSQL (`psql`): `payments = 1`, `products.stock = 8`, `inventory_transactions (POS_SALE, -2) = 1`, `expectedCashSales = 63,000`, `audit_logs = 9`.
8. Cashier đóng ca với `countedCash = 1,063,000` → `200 CLOSED`, `difference = 0`.
9. Thử checkout đơn mới sau khi đóng ca → `409 CONFLICT`.
10. `PLAYER` truy cập `/api/v1/orders` và `/api/v1/shifts` → `403 FORBIDDEN`.
11. Cashier `POST /auth/logout` → `204`.

### Stack `prod` (`pj-poker-p4-prod`, `COOKIE_SECURE=true`)
- `GET /actuator/health` → `200 UP`.
- `GET /v3/api-docs` → `403`, `GET /swagger-ui/index.html` → `403`.
- Đã thu hồi toàn bộ container, network, volume và image thử nghiệm (`pj-poker-p4-verify`, `pj-poker-p4-prod`).

## 4. Giới hạn chưa kiểm chứng

- Chưa thử tải nhiều instance Backend chạy song song sau Load Balancer / Cloud Run thực tế.
- Tích hợp giao diện Frontend vẫn độc lập trên store cục bộ (dự kiến nối API ở Phase 7).
