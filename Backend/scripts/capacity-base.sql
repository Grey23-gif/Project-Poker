\set ON_ERROR_STOP on
DO $$ BEGIN
 IF current_database()!~'^phase8(qa|capacity_[a-f0-9]{8})$' OR NOT EXISTS(SELECT 1 FROM users WHERE username='phase8admin') THEN
 RAISE EXCEPTION 'Only isolated phase8qa is allowed'; END IF;
END $$;
BEGIN;
INSERT INTO users(id,username,password_hash,full_name,email,phone,role_code)
SELECT md5('capacity-user-'||n)::uuid,'capacity-player-'||n,u.password_hash,'Capacity Player '||n,'capacity'||n||'@example.test','','PLAYER'
FROM generate_series(1,99)n CROSS JOIN users u WHERE u.username='phase8admin'
ON CONFLICT DO NOTHING;
INSERT INTO player_profiles(user_id) SELECT id FROM users WHERE username LIKE 'capacity-player-%' ON CONFLICT DO NOTHING;
INSERT INTO users(id,username,password_hash,full_name,email,phone,role_code)
SELECT md5('capacity-dealer-'||n)::uuid,'capacity-dealer-'||n,u.password_hash,'Capacity Dealer '||n,'dealer'||n||'@example.test','','CASHIER'
FROM generate_series(1,3)n CROSS JOIN users u WHERE u.username='phase8admin' ON CONFLICT DO NOTHING;
INSERT INTO products(id,code,name,category,price,stock)
SELECT md5('capacity-product-'||n)::uuid,'CAP-P'||n,'Capacity drink '||n,'COFFEE',25000,0 FROM generate_series(1,19)n ON CONFLICT DO NOTHING;
INSERT INTO poker_tables(id,label,capacity) SELECT md5('capacity-table-'||n)::uuid,'Capacity table '||n,9 FROM generate_series(1,2)n ON CONFLICT DO NOTHING;
INSERT INTO tournament_templates(id,code,name,configuration)
SELECT md5('capacity-template-'||n)::uuid,'CAP-T'||n,'Capacity template '||n,t.configuration
FROM generate_series(1,7)n CROSS JOIN LATERAL(SELECT configuration FROM tournament_templates WHERE code='PROD-QA')t ON CONFLICT DO NOTHING;
INSERT INTO inventory_transactions(product_id,quantity_delta,reason,actor_id,operation,request_key,before_stock,after_stock)
SELECT p.id,1000000,'Capacity opening receipt',u.id,'RECEIPT',md5('capacity-stock-'||p.id)::uuid,0,1000000
FROM products p CROSS JOIN users u WHERE p.code LIKE 'CAP-P%' AND p.stock=0 AND u.username='phase8admin';
UPDATE products SET stock=1000000 WHERE code LIKE 'CAP-P%' AND stock=0;
UPDATE poker_tables SET capacity=9 WHERE label='QA Production Table';
COMMIT;
