CREATE TABLE shift_templates (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL,
    starts_at time NOT NULL,
    ends_at time NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE shifts (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text NOT NULL UNIQUE,
    template_id uuid NOT NULL REFERENCES shift_templates,
    cashier_id uuid NOT NULL REFERENCES users,
    business_date date NOT NULL,
    opened_at timestamptz NOT NULL,
    closed_at timestamptz CHECK (closed_at >= opened_at),
    opening_cash bigint NOT NULL CHECK (opening_cash >= 0),
    notes text,
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE UNIQUE INDEX uq_single_open_shift ON shifts ((true)) WHERE closed_at IS NULL;
CREATE TABLE cash_reconciliations (
    shift_id uuid PRIMARY KEY REFERENCES shifts,
    expected_cash_sales bigint NOT NULL CHECK (expected_cash_sales >= 0),
    expected_bank_sales bigint NOT NULL CHECK (expected_bank_sales >= 0),
    counted_cash bigint NOT NULL CHECK (counted_cash >= 0),
    handover_notes text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE products (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    code text UNIQUE NOT NULL,
    name text NOT NULL,
    category text NOT NULL CHECK (category IN ('COFFEE','TEA','SNACK','COLD_BEV','FOOD','POKER_SPECIAL')),
    price bigint NOT NULL CHECK (price >= 0),
    cost_price bigint CHECK (cost_price >= 0),
    description text,
    image_url text,
    available boolean NOT NULL DEFAULT true,
    stock integer CHECK (stock >= 0),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE orders (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    number text UNIQUE NOT NULL,
    checkout_key uuid UNIQUE NOT NULL,
    cashier_id uuid NOT NULL REFERENCES users,
    shift_id uuid REFERENCES shifts,
    customer_id uuid REFERENCES player_profiles,
    customer_name text,
    customer_phone text,
    table_label text,
    notes text,
    discount_percent numeric(5,2) NOT NULL DEFAULT 0 CHECK (discount_percent BETWEEN 0 AND 100),
    subtotal bigint NOT NULL CHECK (subtotal >= 0),
    total bigint GENERATED ALWAYS AS (subtotal - round(subtotal * discount_percent / 100)::bigint) STORED,
    status text NOT NULL CHECK (status IN ('COMPLETED','CANCELLED')),
    version bigint NOT NULL DEFAULT 0,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE order_items (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id uuid NOT NULL REFERENCES orders,
    product_id uuid NOT NULL REFERENCES products,
    product_name text NOT NULL,
    unit_price bigint NOT NULL CHECK (unit_price >= 0),
    quantity integer NOT NULL CHECK (quantity > 0),
    notes text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE payments (
    order_id uuid PRIMARY KEY REFERENCES orders,
    method text NOT NULL CHECK (method IN ('CASH','BANK_TRANSFER')),
    amount_received bigint NOT NULL CHECK (amount_received >= 0),
    provider_reference text UNIQUE,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE inventory_transactions (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id uuid NOT NULL REFERENCES products,
    order_item_id uuid REFERENCES order_items,
    quantity_delta integer NOT NULL CHECK (quantity_delta <> 0),
    reason text NOT NULL,
    UNIQUE (order_item_id, reason),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX ix_order_shift ON orders(shift_id, status);
CREATE INDEX ix_order_time ON orders(created_at);
CREATE INDEX ix_item_order ON order_items(order_id);
CREATE INDEX ix_inventory_product ON inventory_transactions(product_id, created_at);
