# Luồng thanh toán & Idempotency (Phase 4)

## 1. Quy tắc thanh toán POS

- **Phạm vi**: Chỉ phục vụ thanh toán bán hàng Cafe/POS (`CASH` và `BANK_TRANSFER`). Không triển khai đặt cược hay trả thưởng Poker.
- **Yêu cầu ca mở**: Mọi lệnh `checkout` mới hoặc `confirmPayment` đều bắt buộc có ca đang mở (`closed_at IS NULL`); thiếu hoặc ca đã đóng trả `409 CONFLICT`.
- **CASH**:
  - Bắt buộc `amountReceived >= order.total` (`422` nếu thiếu).
  - Backend tự tính `changeAmount = amountReceived - order.total`; doanh thu chỉ ghi nhận `order.total`.
  - Tạo `payments` với `status = 'CONFIRMED'`, trừ tồn kho và chốt đơn `PAID` trong cùng một transaction.
- **BANK_TRANSFER**:
  - `POST /orders/{id}/checkout` với `method = 'BANK_TRANSFER'` chỉ tạo bản ghi `payments` (`status = 'PENDING'`, `provider_reference = 'ROYAL-...'`) và chuyển đơn sang `PENDING_PAYMENT`. **Không** tự xác nhận thanh toán khi tạo QR, **không** trừ kho và **không** tính doanh thu lúc này.
  - Xác nhận thủ công qua `POST /orders/{id}/payment/confirm` yêu cầu quyền riêng `PAYMENT_CONFIRM` (mặc định chỉ `ADMIN`, `CASHIER` mặc định bị `403`). Khi xác nhận mới khóa sản phẩm, trừ kho, cập nhật `payments.status = 'CONFIRMED'`, `orders.status = 'PAID'` và ghi audit.
- **Hủy đơn & Hoàn tiền**:
  - Chỉ hủy được đơn `DRAFT` hoặc `PENDING_PAYMENT` (`POST /orders/{id}/cancel` với quyền `POS_CANCEL`); nếu ở trạng thái `PENDING_PAYMENT` sẽ đánh dấu `payments.status = 'CANCELLED'` (không xóa dòng payment).
  - Khóa hủy đối với đơn đã `PAID`/`COMPLETED` (`409 CONFLICT`) vì nghiệp vụ hoàn tiền và chính sách hoàn kho sau kết ca chưa chốt; trigger `immutable_payment` chặn sửa/xóa bản ghi payment đã đóng.

## 2. Idempotency & Chống thanh toán trùng

- Bảng `orders` dùng cột `checkout_key uuid UNIQUE` cho `POST /orders/{id}/checkout`.
- Bảng `payments` dùng PK `order_id` (tối đa 1 bản ghi thanh toán/đơn) và `confirm_key uuid UNIQUE` cho `POST /orders/{id}/payment/confirm`.
- Nếu retry cùng `Idempotency-Key` và cùng payload trên cùng đơn hàng: trả về `OrderDetail` đã lưu (`200`), không tạo giao dịch hay trừ kho lần hai (kể cả khi ca đó đã đóng về sau).
- Nếu cùng key nhưng lệch `method`/`amountReceived`/`providerReference`, hoặc dùng key trên đơn khác, hoặc checkout đơn đã thanh toán bằng key khác: trả `409 CONFLICT`.

### Sequence Diagram — Checkout (`CASH` & `BANK_TRANSFER`)

```mermaid
sequenceDiagram
    participant C as Client
    participant API as OrderController
    participant S as OrderService
    participant DB as PostgreSQL

    C->>API: POST /orders/{id}/checkout + Header Idempotency-Key
    API->>S: checkout(actor, orderId, key, input)
    S->>DB: Kiểm tra replay trên orders.checkout_key
    S->>DB: SELECT id FROM shifts WHERE closed_at IS NULL FOR UPDATE
    S->>DB: SELECT ... FROM orders WHERE id=? FOR UPDATE
    S->>DB: SELECT ... FROM products WHERE id IN (...) ORDER BY id ASC FOR UPDATE
    S->>S: Kiểm tra available, price == snapshot, stock >= qty
    alt method == CASH
        S->>S: Kiểm tra amountReceived >= total, tính changeAmount
        S->>DB: Trừ products.stock & INSERT inventory_transactions (POS_SALE)
        S->>DB: INSERT payments (CONFIRMED) & UPDATE orders (status='PAID')
        S->>DB: INSERT audit_logs (INVENTORY_DEDUCTED, PAYMENT_CREATED, PAYMENT_CONFIRMED, CHECKOUT_COMPLETED)
        S-->>C: 200 OrderDetail (PAID)
    else method == BANK_TRANSFER
        S->>DB: INSERT payments (PENDING, provider_reference) & UPDATE orders (PENDING_PAYMENT)
        S->>DB: INSERT audit_logs (PAYMENT_CREATED)
        S-->>C: 200 OrderDetail (PENDING_PAYMENT)
    end
```

### Sequence Diagram — Payment Confirmation (`BANK_TRANSFER`)

```mermaid
sequenceDiagram
    participant A as Admin (PAYMENT_CONFIRM)
    participant API as OrderController
    participant S as OrderService
    participant DB as PostgreSQL

    A->>API: POST /orders/{id}/payment/confirm + Header Idempotency-Key
    API->>S: confirmPayment(actor, orderId, key, input)
    S->>DB: Kiểm tra replay trên payments.confirm_key
    S->>DB: SELECT id FROM shifts WHERE id=order.shift_id AND closed_at IS NULL FOR UPDATE
    S->>DB: SELECT ... FROM orders WHERE id=? FOR UPDATE
    S->>DB: SELECT ... FROM payments WHERE order_id=? FOR UPDATE
    S->>DB: SELECT ... FROM products WHERE id IN (...) ORDER BY id ASC FOR UPDATE
    S->>DB: Trừ products.stock & INSERT inventory_transactions (POS_SALE)
    S->>DB: UPDATE payments (CONFIRMED) & UPDATE orders (PAID)
    S->>DB: INSERT audit_logs (INVENTORY_DEDUCTED, PAYMENT_CONFIRMED, CHECKOUT_COMPLETED)
    S-->>A: 200 OrderDetail (PAID)
```
