# Thiết kế Giao dịch & Chống Race Condition (Phase 4)

## 1. Thứ tự khóa toàn cục (Deadlock Prevention)

Toàn bộ service giao dịch trong Phase 3–4 tuân thủ thứ tự lấy row-lock từ trên xuống dưới, bảo đảm không tạo chu trình khóa khi chạy nhiều request song song hoặc nhiều instance Cloud Run:

1. `shifts` (`FOR UPDATE` trên ca đang mở) — khóa đầu tiên tại `ShiftService.close`, `OrderService.checkout`, `OrderService.confirmPayment`.
2. `orders` (`FOR UPDATE`) — khóa kế tiếp tại `OrderService.*`.
3. `payments` (`FOR UPDATE`) — khóa sau `orders` khi cập nhật xác nhận chuyển khoản hoặc hủy thanh toán chờ.
4. `products` (`FOR UPDATE` theo thứ tự **UUID tăng dần** `TreeSet<UUID>`) — khóa tại `OrderService.checkout`, `OrderService.confirmPayment`, `InventoryController` (1 sản phẩm).
5. Với chuyển ghế (`SeatAssignmentService.transfer`): khóa `table_assignments` (`FOR UPDATE`), sau đó khóa `poker_tables` nguồn và đích theo thứ tự **UUID tăng dần** (`ORDER BY id`).

## 2. Tích hợp Inventory Ledger & `trackInventory`

- Sản phẩm theo dõi tồn kho (`stock != null`): trừ kho nguyên tử, ghi 1 dòng `inventory_transactions` cho mỗi `order_item` với `operation = 'POS_SALE'`, `order_item_id`, `quantity_delta = -quantity`, `reason = 'POS_CHECKOUT'`, `before_stock`, `after_stock`. Ràng buộc `UNIQUE (order_item_id, reason)` ngăn trừ kho hai lần.
- Sản phẩm không theo dõi tồn kho (`stock IS NULL` khi tạo với `trackInventory = false`): bỏ qua bước trừ kho và **không** tạo bản ghi `inventory_transactions` giả, không chặn thanh toán.

### Sequence Diagram — Inventory Deduction

```mermaid
sequenceDiagram
    participant S as OrderService
    participant DB as PostgreSQL

    S->>DB: SELECT id, code, price, available, stock FROM products WHERE id IN (sorted UUIDs) FOR UPDATE
    loop Mỗi order_item
        alt product.stock IS NULL (untracked)
            S->>S: Bỏ qua trừ kho và không ghi ledger
        else product.stock != null
            S->>S: Tính after = before - quantity (nếu < 0 -> ConflictException 409)
            S->>DB: INSERT INTO inventory_transactions (operation='POS_SALE', order_item_id, delta, before, after)
        end
    end
    loop Mỗi product đã trừ
        S->>DB: UPDATE products SET stock = after, version = version + 1 WHERE id = ?
    end
```

### Sequence Diagram — Transaction Rollback (Multi-item Out of Stock)

```mermaid
sequenceDiagram
    participant C as Client
    participant TX as Spring @Transactional
    participant S as OrderService
    participant DB as PostgreSQL

    C->>TX: POST /orders/{id}/checkout (Item1 qty=2 [stock=5], Item2 qty=2 [stock=1])
    TX->>S: BEGIN Transaction
    S->>DB: Lock shift & order FOR UPDATE
    S->>DB: Lock Product1, Product2 (sorted UUID) FOR UPDATE
    S->>S: Kiểm tra tổng số lượng theo productId -> Product2 thiếu tồn (1 < 2)
    S-->>TX: Throw ConflictException (409)
    TX->>DB: ROLLBACK Transaction
    Note over DB: Product1.stock giữ nguyên 5, 0 inventory_transactions, 0 payments, order giữ DRAFT, 0 audit_logs thành công
    TX-->>C: 409 CONFLICT
```

## 3. Ràng buộc bất biến ở tầng Database (`V9`)

- `uq_single_open_shift`: ngăn hai ca cùng `closed_at IS NULL`.
- `payments.order_id` (PK) + `payments.confirm_key` (UNIQUE) + `orders.checkout_key` (UNIQUE): ngăn thanh toán trùng hoặc xác nhận trùng.
- Trigger `immutable_payment`: chặn `DELETE` payment và chặn `UPDATE` khi payment đã `CONFIRMED`/`CANCELLED`.
- Trigger `immutable_finalized_order`: chặn `UPDATE`/`DELETE` đơn hàng đã `PAID`/`COMPLETED`/`CANCELLED`.
- Trigger `immutable_order_items`: chặn `INSERT`/`UPDATE`/`DELETE` dòng hàng nếu đơn cha không còn ở trạng thái `DRAFT`.
- Trigger `immutable_inventory` (từ V7) + `chk_inventory_operation` (V9): giữ lịch sử sổ kho bất biến và bắt buộc `before_stock + quantity_delta = after_stock`.

## 4. Mở rộng Phase 5 — Tournament Clock, Finalize & Player Points

- **Thứ tự khóa Tournament & Seat**: `tournament_sessions (FOR UPDATE)` → `tournament_clock_states (FOR UPDATE)` / `tournament_participants (FOR UPDATE)` → `table_assignments` → `poker_tables` → `player_profiles`.
- **Thứ tự khóa Point Approval**: `point_requests (FOR UPDATE)` → `tournament_sessions (FOR UPDATE nếu có)` → `player_profiles (FOR UPDATE theo user_id UUID tăng dần)`.
- **Trigger bất biến DB (`V10`)**: `immutable_finalized_tournament`, `immutable_point_request_items`, `immutable_point_transaction`. Xem chi tiết trong [TOURNAMENT-MANAGEMENT.md](TOURNAMENT-MANAGEMENT.md), [TOURNAMENT-CLOCK-DESIGN.md](TOURNAMENT-CLOCK-DESIGN.md) và [POINT-TRANSACTION-DESIGN.md](POINT-TRANSACTION-DESIGN.md).
