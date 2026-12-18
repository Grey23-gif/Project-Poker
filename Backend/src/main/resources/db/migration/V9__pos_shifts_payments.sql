-- Phase 4: POS orders, payments, shifts, cash reconciliation and seat assignment actor tracking.

INSERT INTO permissions(code) VALUES ('POS_DISCOUNT'), ('PAYMENT_CONFIRM'), ('PAYMENT_VIEW')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions(role_code, permission_code)
SELECT 'ADMIN', code FROM permissions WHERE code IN ('POS_DISCOUNT', 'PAYMENT_CONFIRM', 'PAYMENT_VIEW')
ON CONFLICT DO NOTHING;

ALTER TABLE shift_templates
    ADD COLUMN code text UNIQUE,
    ADD COLUMN active boolean NOT NULL DEFAULT true;

INSERT INTO shift_templates(code, name, starts_at, ends_at) VALUES
    ('MORNING', 'Ca Sáng (08:00 - 14:00)', '08:00', '14:00'),
    ('AFTERNOON', 'Ca Chiều (14:00 - 20:00)', '14:00', '20:00'),
    ('NIGHT', 'Ca Đêm (20:00 - 02:00 hôm sau)', '20:00', '02:00');

ALTER TABLE shifts
    ADD COLUMN closed_by uuid REFERENCES users,
    ADD CONSTRAINT chk_shifts_closed_by CHECK ((closed_at IS NULL AND closed_by IS NULL) OR closed_at IS NOT NULL);

CREATE SEQUENCE shift_number_seq START 1;
CREATE SEQUENCE order_number_seq START 1;

ALTER TABLE orders ALTER COLUMN checkout_key DROP NOT NULL;

DO $$
DECLARE
    c text;
BEGIN
    SELECT conname INTO c
    FROM pg_constraint
    WHERE conrelid = 'orders'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%COMPLETED%'
      AND pg_get_constraintdef(oid) LIKE '%CANCELLED%';
    IF c IS NOT NULL THEN
        EXECUTE 'ALTER TABLE orders DROP CONSTRAINT ' || quote_ident(c);
    END IF;
END $$;

ALTER TABLE orders
    ADD CONSTRAINT chk_orders_status CHECK (status IN ('DRAFT', 'PENDING_PAYMENT', 'PAID', 'COMPLETED', 'CANCELLED')),
    ADD COLUMN paid_at timestamptz,
    ADD COLUMN cancelled_by uuid REFERENCES users,
    ADD COLUMN cancelled_at timestamptz,
    ADD COLUMN cancel_reason text;

CREATE INDEX ix_orders_status_created ON orders(status, created_at DESC);
CREATE INDEX ix_orders_customer ON orders(customer_id) WHERE customer_id IS NOT NULL;

ALTER TABLE payments
    ADD COLUMN status text NOT NULL DEFAULT 'CONFIRMED' CHECK (status IN ('PENDING', 'CONFIRMED', 'CANCELLED')),
    ADD COLUMN change_amount bigint NOT NULL DEFAULT 0 CHECK (change_amount >= 0),
    ADD COLUMN created_by uuid REFERENCES users,
    ADD COLUMN confirmed_by uuid REFERENCES users,
    ADD COLUMN confirmed_at timestamptz,
    ADD COLUMN confirm_key uuid UNIQUE,
    ADD COLUMN shift_id uuid REFERENCES shifts,
    ADD CONSTRAINT chk_payments_bank_confirm CHECK (
        status <> 'CONFIRMED' OR method <> 'BANK_TRANSFER' OR confirmed_at IS NOT NULL OR created_by IS NULL
    );

CREATE INDEX ix_payments_shift_status ON payments(shift_id, status);

CREATE FUNCTION guard_immutable_payment() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Payments cannot be deleted' USING ERRCODE = '23514';
    END IF;
    IF OLD.status IN ('CONFIRMED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Closed payment is immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER immutable_payment BEFORE UPDATE OR DELETE ON payments
    FOR EACH ROW EXECUTE FUNCTION guard_immutable_payment();

CREATE FUNCTION guard_finalized_order() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'Non-draft order cannot be deleted' USING ERRCODE = '23514';
        END IF;
        RETURN OLD;
    END IF;
    IF OLD.status IN ('PAID', 'COMPLETED', 'CANCELLED') THEN
        RAISE EXCEPTION 'Finalized order is immutable' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER immutable_finalized_order BEFORE UPDATE OR DELETE ON orders
    FOR EACH ROW EXECUTE FUNCTION guard_finalized_order();

CREATE FUNCTION guard_draft_order_items() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    target_order_id uuid;
    order_status text;
BEGIN
    target_order_id := CASE WHEN TG_OP = 'DELETE' THEN OLD.order_id ELSE NEW.order_id END;
    SELECT status INTO order_status FROM orders WHERE id = target_order_id;
    IF order_status IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'Order items can only be modified while order is DRAFT' USING ERRCODE = '23514';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;

CREATE TRIGGER immutable_order_items BEFORE INSERT OR UPDATE OR DELETE ON order_items
    FOR EACH ROW EXECUTE FUNCTION guard_draft_order_items();

DO $$
DECLARE
    c text;
BEGIN
    SELECT conname INTO c
    FROM pg_constraint
    WHERE conrelid = 'inventory_transactions'::regclass
      AND contype = 'c'
      AND pg_get_constraintdef(oid) LIKE '%RECEIPT%';
    IF c IS NOT NULL THEN
        EXECUTE 'ALTER TABLE inventory_transactions DROP CONSTRAINT ' || quote_ident(c);
    END IF;
END $$;

ALTER TABLE inventory_transactions
    ADD CONSTRAINT chk_inventory_operation CHECK (
        operation IS NULL OR (
            actor_id IS NOT NULL AND before_stock IS NOT NULL AND after_stock IS NOT NULL
            AND before_stock >= 0 AND after_stock >= 0 AND before_stock::bigint + quantity_delta = after_stock
            AND (
                (operation = 'RECEIPT' AND request_key IS NOT NULL AND quantity_delta > 0)
                OR (operation = 'ADJUSTMENT' AND request_key IS NOT NULL)
                OR (operation = 'POS_SALE' AND order_item_id IS NOT NULL AND quantity_delta < 0)
            )
        )
    );

ALTER TABLE table_assignments
    ADD COLUMN assigned_by uuid REFERENCES users,
    ADD COLUMN released_by uuid REFERENCES users;
