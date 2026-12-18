CREATE INDEX ix_payments_confirmed_effective_at
    ON payments (COALESCE(confirmed_at, created_at))
    WHERE status = 'CONFIRMED';

CREATE INDEX ix_orders_paid_status_time
    ON orders (paid_at, status)
    WHERE status IN ('PAID', 'COMPLETED');

CREATE INDEX ix_inventory_tx_created_op
    ON inventory_transactions (created_at DESC, operation);

CREATE INDEX ix_shifts_opened_at_business
    ON shifts (opened_at DESC, business_date);
