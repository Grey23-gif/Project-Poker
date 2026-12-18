CREATE UNIQUE INDEX uq_product_code_ci ON products (lower(btrim(code)));
CREATE UNIQUE INDEX uq_poker_table_label_ci ON poker_tables (lower(btrim(label)));
