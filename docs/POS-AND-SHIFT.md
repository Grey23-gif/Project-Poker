# Thiết kế POS, Ca làm việc & Xếp ghế bàn (Phase 4)

Tài liệu mô tả luồng nghiệp vụ và quy tắc xử lý cho `ShiftService`, `OrderService` và `SeatAssignmentService` (lấy thông tin từ code Phase 4 và đối chiếu `Frontend/src`).

## 1. Quản lý ca làm việc & Đối soát két tiền

- **Một ca mở toàn quán**: Bảng `shifts` có `uq_single_open_shift ON shifts ((true)) WHERE closed_at IS NULL`, bảo đảm tuyệt đối không thể mở hai ca cùng lúc dù hai thu ngân gửi request đồng thời (`409 CONFLICT`).
- **Ngày nghiệp vụ (`business_date`)**: Chuyển `opened_at` sang múi giờ `Asia/Ho_Chi_Minh`, giữ nguyên qua đêm đối với ca đêm.
- **Identity thu ngân**: `cashier_id` và `closed_by` lấy trực tiếp từ `SecurityContext` (`CoreQueries.actor()`), từ chối payload giả mạo (`fail-on-unknown-properties=true`).
- **Đơn chưa thanh toán khi đóng ca**: Không tự ý hủy đơn. `POST /shifts/{id}/close` chặn `409 CONFLICT` nếu còn bất kỳ đơn nào ở trạng thái `PENDING_PAYMENT` thuộc ca đó; đơn `DRAFT` (chưa gắn `shift_id`) không chặn đóng ca.
- **Công thức đối soát (`cash_reconciliations`)**:
  - `expectedCashSales` = tổng `orders.total` các đơn `PAID`/`COMPLETED` trong ca có `payments.method = 'CASH'` và `payments.status = 'CONFIRMED'` (không tính phần tiền thừa khách đưa).
  - `expectedBankSales` = tổng `orders.total` các đơn `PAID`/`COMPLETED` trong ca có `payments.method = 'BANK_TRANSFER'` và `payments.status = 'CONFIRMED'`.
  - `expectedCashInDrawer = openingCash + expectedCashSales` (không cộng doanh thu chuyển khoản vào tiền mặt trong két).
  - `difference = countedCash - expectedCashInDrawer`.

### Sequence Diagram — Open Shift

```mermaid
sequenceDiagram
    participant C as Cashier/Admin
    participant API as ShiftController
    participant S as ShiftService
    participant DB as PostgreSQL

    C->>API: POST /api/v1/shifts/open {templateId, openingCash, notes}
    API->>S: open(actor, input)
    S->>DB: SELECT active FROM shift_templates WHERE id=? FOR SHARE
    alt Template không tồn tại / inactive
        S-->>C: 404 / 422
    else Template hợp lệ
        S->>DB: Kiểm tra shifts WHERE closed_at IS NULL
        S->>DB: INSERT INTO shifts(..., cashier_id=actor)
        Note over DB: uq_single_open_shift chặn mọi race mở ca trùng (23505 -> 409)
        S->>DB: INSERT INTO audit_logs ('SHIFT_OPENED')
        S-->>C: 201 ShiftView (status=OPEN)
    end
```

### Sequence Diagram — Close Shift

```mermaid
sequenceDiagram
    participant C as Cashier/Admin
    participant API as ShiftController
    participant S as ShiftService
    participant DB as PostgreSQL

    C->>API: POST /api/v1/shifts/{id}/close {countedCash, handoverNotes}
    API->>S: close(actor, shiftId, input)
    S->>DB: SELECT ... FROM shifts WHERE id=? FOR UPDATE
    alt Ca không tồn tại hoặc đã đóng
        S-->>C: 404 / 409
    else Có đơn PENDING_PAYMENT thuộc ca
        S-->>C: 409 Conflict (không tự hủy đơn)
    else Hợp lệ
        S->>DB: SUM(o.total) từ orders(PAID/COMPLETED) + payments(CONFIRMED)
        S->>DB: INSERT INTO cash_reconciliations(...)
        S->>DB: UPDATE shifts SET closed_at=clock_timestamp(), closed_by=actor, version=version+1
        S->>DB: INSERT INTO audit_logs ('SHIFT_CLOSED', 'CASH_RECONCILED')
        S-->>C: 200 ShiftView (status=CLOSED, reconciliation)
    end
```

## 2. Máy trạng thái đơn hàng & Chính sách giá POS

- **Trạng thái đơn**:
  - `DRAFT` → `PAID` (khi checkout `CASH` thành công)
  - `DRAFT` → `PENDING_PAYMENT` → `PAID` (khi checkout `BANK_TRANSFER` và sau đó `PAYMENT_CONFIRM` xác nhận)
  - `DRAFT` / `PENDING_PAYMENT` → `CANCELLED`
  - Giá trị lịch sử `COMPLETED` vẫn được hỗ trợ tương thích ngược ở SQL và thống kê.
- **Tính tiền phía Server**:
  - Backend luôn tự đọc `products.name` và `products.price` (`BIGINT` VND) để ghi snapshot vào `order_items`. Client gửi `unitPrice`, `subtotal`, `total`, `status` hoặc `cashierId` bị Jackson từ chối `400`.
  - `discountAmount = round(subtotal * discountPercent / 100)` (`HALF_UP`), khớp 100% với cột `GENERATED ALWAYS AS` `orders.total` trong PostgreSQL.
  - Giảm giá `> 15%` yêu cầu quyền `POS_DISCOUNT` (`403` nếu thiếu).
- **Chính sách đổi giá khi đơn còn `DRAFT`**:
  - Khi thanh toán (`checkout` hoặc `confirmPayment`), nếu `products.price` đã thay đổi so với `order_items.unit_price` lúc tạo nháp, backend trả `409 CONFLICT` để tránh thu nhầm giá; client gọi `POST /orders/{id}/refresh-prices` hoặc `PATCH /orders/{id}/items/{itemId}` để cập nhật giá mới. Các đơn đã `PAID`/`COMPLETED`/`CANCELLED` bị khóa bất biến bởi trigger `immutable_finalized_order` và `immutable_order_items`.

### Sequence Diagram — Create Order

```mermaid
sequenceDiagram
    participant C as Cashier/Admin
    participant API as OrderController
    participant S as OrderService
    participant DB as PostgreSQL

    C->>API: POST /api/v1/orders {customerId?, tableLabel?, discountPercent?, items?}
    API->>S: create(actor, auth, input)
    S->>S: Kiểm tra discountPercent > 15% cần POS_DISCOUNT
    opt customerId != null
        S->>DB: Kiểm tra player_profiles + users đang ACTIVE
    end
    S->>DB: INSERT INTO orders(..., cashier_id=actor, status='DRAFT', subtotal=0)
    opt items != empty
        S->>DB: SELECT products WHERE id IN (...) ORDER BY id ASC FOR SHARE
        S->>DB: INSERT INTO order_items (snapshot name, unit_price)
        S->>DB: UPDATE orders SET subtotal = SUM(unit_price * quantity)
    end
    S->>DB: INSERT INTO audit_logs ('ORDER_CREATED')
    S-->>C: 201 OrderDetail
```

## 3. Xếp ghế bàn Poker (`SeatAssignmentService`)

- Bảng `table_assignments` ở V5/V7 chỉ tham chiếu `poker_tables` và `player_profiles`, chưa phụ thuộc `tournament_sessions`/`tournament_participants`, nên Phase 4 triển khai đầy đủ phân ghế (`POST /tables/{id}/assignments`), chuyển ghế/bàn nguyên tử (`POST /assignments/{id}/transfer`), trả ghế (`POST /assignments/{id}/release`) và xem danh sách (`GET /tables/{id}/assignments`).
- **Assumption giữ nguyên**: Mỗi hội viên chỉ giữ tối đa một ghế hoạt động tại một thời điểm (`uq_seated_player` partial unique index `WHERE released_at IS NULL`); giả định phạm vi một quán và chính sách khách vãng lai ngồi bàn tiếp tục giữ để rà soát ở Phase 5.
