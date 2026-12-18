# Thiết kế Truy vấn Báo cáo & Tối ưu PostgreSQL (Phase 6)

## 1. Chiến lược truy vấn & Zero N+1

Toàn bộ báo cáo tổng hợp được đẩy xuống PostgreSQL thông qua SQL CTE, `FILTER (WHERE ...)`, `GROUP BY`, `generate_series`, `Window Functions` và phân trang DB (`COUNT(*) + LIMIT/OFFSET`):

1. **Không đọc toàn bộ bảng vào Java**: Không dùng JPA `findAll()` hay vòng lặp theo ngày. Một màn hình `GET /api/v1/reports/revenue/trend` thực thi duy nhất 1 truy vấn SQL dù dải ngày là 7, 30 hay 366 ngày.
2. **Không nhân bản doanh thu khi JOIN 1–nhiều**:
   - Quan hệ `orders` ↔ `payments` là **1–1** (`payments.order_id` là `PRIMARY KEY`).
   - Quan hệ `orders` ↔ `order_items` là **1–N**: Không bao giờ `SUM(o.total)` trên bảng kết nối trực tiếp với `order_items`. Mọi chỉ số sản phẩm và danh mục đi qua CTE `eligible_orders` rồi phân bổ `o.total` về `order_items` bằng `ALLOCATED_ITEMS_SUBQUERY` (số học nguyên + `ROW_NUMBER()` cho phần dư `+1 VND`).
3. **Sơ đồ luồng truy vấn & đối soát nhất quán**:

```mermaid
flowchart LR
    OP["orders (PAID/COMPLETED) + payments (CONFIRMED)"] --> EP["effective_paid_at >= fromTs AND < toTs (Asia/Ho_Chi_Minh)"]
    EP --> REV["/reports/revenue, /trend, /by-payment-method"]
    EP --> EO["CTE eligible_orders"]
    EO --> AL["ALLOCATED_ITEMS_SUBQUERY (+1 VND largest remainder per order)"]
    AL --> CAT["/reports/revenue/by-category"]
    AL --> PROD["/reports/products & /top-selling"]
    SH["shifts LEFT JOIN cash_reconciliations"] --> SHP["/reports/shifts (CLOSED=reconciled, OPEN=live confirmed)"]
    INV["products LEFT JOIN inventory_transactions"] --> INVR["/reports/inventory (stock IS NULL => UNTRACKED)"]
    PT["point_transactions JOIN point_request_items JOIN point_requests"] --> PTR["/reports/points (reconcile SUM ledger vs SUM balance)"]
```

## 2. Phân tích `V11__reporting_indexes.sql` & Kế hoạch thực thi (`EXPLAIN ANALYZE`)

Migration `V11__reporting_indexes.sql` không tạo bảng mới hay Materialized View; chỉ bổ sung 4 index phục vụ range scan và filter:

| Index (`V11`) | Định nghĩa SQL | Mục đích & API hưởng lợi |
|---|---|---|
| `ix_payments_confirmed_effective_at` | `ON payments (COALESCE(confirmed_at, created_at)) WHERE status = 'CONFIRMED'` | Lọc dải thời gian doanh thu trên `/dashboard`, `/reports/revenue*`, `/reports/payments` |
| `ix_orders_paid_status_time` | `ON orders (paid_at, status) WHERE status IN ('PAID', 'COMPLETED')` | Lọc nhanh đơn đã thanh toán & lấy 5 hóa đơn gần nhất trên Dashboard |
| `ix_inventory_tx_created_op` | `ON inventory_transactions (created_at DESC, operation)` | Tổng hợp nhập/xuất/điều chỉnh và phân trang `/reports/inventory/movements` |
| `ix_shifts_opened_at_business` | `ON shifts (opened_at DESC, business_date)` | Phân trang lịch sử & lọc ngày nghiệp vụ `/reports/shifts` |

Trong bộ kiểm thử tự động `Phase6Cases.emptyWindowValidationGuardsAndExplainPlans`, câu lệnh `EXPLAIN (ANALYZE, FORMAT TEXT)` trên `orders JOIN payments` được thực thi trực tiếp trên PostgreSQL 17 để xác nhận query plan hợp lệ và không phát sinh lỗi cú pháp hoặc planner regression.

## 3. Bảo mật Truy vấn & Chống tấn công

- **Parameterized SQL 100%**: Mọi bộ lọc ngày (`Timestamp`), `UUID`, `q`, `category`, `status` đi qua JDBC bind parameters `?`.
- **Allowlist `sort` & `groupBy`**: Các tham số `sort` và `groupBy` chỉ được ánh xạ qua `Map.of(...)` / `Set.of(...)` cố định; input lạ như `"DROP TABLE orders;"` bị từ chối với HTTP `422`.
- **Giới hạn phạm vi (DoS protection)**: `fromDate..toDate` tối đa `366` ngày; CSV Export giới hạn tối đa `10,000` dòng (`MAX_EXPORT_ROWS`), ném `422` nếu vượt ngưỡng.
- **CSV Formula Injection**: `CsvExporter.safeCell` thêm tiền tố `'` trước bất kỳ chuỗi nào bắt đầu bằng `=`, `+`, `-`, `@`, `\t`, `\r` (trừ số âm thuần dạng `-500.00`).
