CREATE TABLE categories (
    code text PRIMARY KEY, name text NOT NULL CHECK (btrim(name) <> ''),
    sort_order integer NOT NULL DEFAULT 0 CHECK (sort_order >= 0), active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_category_name ON categories(lower(btrim(name)));
INSERT INTO categories(code,name,sort_order) VALUES
 ('COFFEE','Cà phê',1),('TEA','Trà',2),('SNACK','Đồ ăn nhẹ',3),('COLD_BEV','Nước lạnh',4),
 ('FOOD','Đồ ăn',5),('POKER_SPECIAL','Poker Special',6);
ALTER TABLE products DROP CONSTRAINT products_category_check,
    ADD CONSTRAINT fk_product_category FOREIGN KEY(category) REFERENCES categories(code);
CREATE INDEX ix_product_category_available ON products(category,available);
CREATE TRIGGER touch_categories BEFORE UPDATE ON categories FOR EACH ROW EXECUTE FUNCTION touch_updated_at();
ALTER TABLE player_profiles ADD COLUMN active boolean NOT NULL DEFAULT true;
ALTER TABLE poker_tables ADD COLUMN capacity integer, ADD COLUMN active boolean NOT NULL DEFAULT true;
UPDATE poker_tables t SET capacity=greatest(9,coalesce((SELECT max(seat_number) FROM table_assignments a
    WHERE a.table_id=t.id AND released_at IS NULL),0));
ALTER TABLE poker_tables ALTER COLUMN capacity SET DEFAULT 9, ALTER COLUMN capacity SET NOT NULL,
    ADD CHECK(capacity>0);
ALTER TABLE inventory_transactions ADD COLUMN actor_id uuid REFERENCES users,
    ADD COLUMN operation text, ADD COLUMN request_key uuid,
    ADD COLUMN before_stock integer, ADD COLUMN after_stock integer,
    ADD UNIQUE(actor_id,request_key),
    ADD CHECK(operation IS NULL OR (operation IN ('RECEIPT','ADJUSTMENT') AND actor_id IS NOT NULL
      AND request_key IS NOT NULL AND before_stock IS NOT NULL AND after_stock IS NOT NULL
      AND before_stock >= 0 AND after_stock >= 0 AND before_stock::bigint+quantity_delta=after_stock
      AND (operation <> 'RECEIPT' OR quantity_delta>0)));
CREATE FUNCTION immutable_inventory() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Inventory history is immutable' USING ERRCODE='23514';
END;
$$;
CREATE TRIGGER immutable_inventory BEFORE UPDATE OR DELETE ON inventory_transactions
    FOR EACH ROW EXECUTE FUNCTION immutable_inventory();
CREATE FUNCTION validate_occupied_seat() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.released_at IS NULL AND NOT EXISTS (
        SELECT 1 FROM poker_tables WHERE id=NEW.table_id AND active AND capacity>=NEW.seat_number FOR UPDATE
    ) THEN RAISE EXCEPTION 'Seat unavailable' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER validate_seat BEFORE INSERT OR UPDATE ON table_assignments
    FOR EACH ROW EXECUTE FUNCTION validate_occupied_seat();
