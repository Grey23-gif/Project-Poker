\set ON_ERROR_STOP on
BEGIN;
SELECT pg_advisory_xact_lock(1707);
DO $seed$
DECLARE
  day_no int;
  slot int;
  n int;
  item_count int;
  stamp timestamptz;
  day_date date;
  shift_code text;
  shift_key uuid;
  order_key uuid;
  staff uuid[];
  actor uuid;
  shift_template uuid;
  member uuid;
  product_codes text[] := ARRAY['D-COFFEE-4','D-TEA-4','D-FOOD-4','D-COLD_BEV-4'];
  cash bigint;
  bank bigint;
  invoice bigint;
  method text;
BEGIN
  IF current_database() <> 'pjpoker_demo' THEN RAISE EXCEPTION 'Wrong database'; END IF;
  IF EXISTS (SELECT 1 FROM shifts WHERE code='DEMO-H-01-1') THEN RETURN; END IF;
  SELECT array_agg(id ORDER BY username) INTO staff FROM users
   WHERE username IN ('cashier01','dealer01','dealer02','dealer03') AND role_code='CASHIER';
  SELECT id INTO STRICT shift_template FROM shift_templates WHERE active ORDER BY starts_at LIMIT 1;
  FOR day_no IN 1..30 LOOP
    day_date := (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date - (31-day_no);
    FOR slot IN 1..2 LOOP
      actor := staff[1+(day_no+slot)%4];
      stamp := (day_date + make_time(8+(slot-1)*6,0,0)) AT TIME ZONE 'Asia/Ho_Chi_Minh';
      shift_code := 'DEMO-H-' || lpad(day_no::text,2,'0') || '-' || slot;
      INSERT INTO shifts(code,template_id,cashier_id,business_date,opened_at,closed_at,closed_by,opening_cash,created_at,version)
      VALUES(shift_code,shift_template,actor,day_date,stamp,stamp+interval '5 hours',actor,500000,stamp,1) RETURNING id INTO shift_key;
      cash := 0;
      bank := 0;
      FOR n IN 1..20 LOOP
        item_count := 1+(day_no*day_no+n+slot)%4;
        SELECT id INTO member FROM users WHERE username='player'||lpad((1+(day_no*7+n*3)%97)::text,3,'0');
        INSERT INTO orders(number,cashier_id,shift_id,customer_id,subtotal,discount_percent,status,created_at)
        VALUES(shift_code || '-' || n,actor,shift_key,CASE WHEN n%3=0 THEN member END,0,
               CASE WHEN n%5=0 THEN 10 ELSE 0 END,'DRAFT',stamp+make_interval(mins=>n*12))
        RETURNING id INTO order_key;
        INSERT INTO order_items(order_id,product_id,product_name,unit_price,quantity,created_at)
        SELECT order_key,p.id,p.name,p.price,1+(day_no+n*j)%3,stamp+make_interval(mins=>n*12)
        FROM generate_series(1,item_count) j JOIN products p ON p.code=product_codes[1+(j+n)%4] AND p.stock IS NULL;
        UPDATE orders SET subtotal=(SELECT sum(unit_price*quantity) FROM order_items WHERE order_id=order_key)
         WHERE id=order_key RETURNING total INTO invoice;
        IF (n+day_no)%17=0 THEN
          UPDATE orders SET status='CANCELLED',cancelled_by=actor,cancelled_at=stamp+make_interval(mins=>n*12),
                 cancel_reason='Demo cancellation' WHERE id=order_key;
        ELSE
          method := CASE WHEN (n+slot+day_no)%10<7 THEN 'CASH' ELSE 'BANK_TRANSFER' END;
          INSERT INTO payments(order_id,method,status,amount_received,change_amount,confirmed_at,created_by,confirmed_by,shift_id,created_at)
          VALUES(order_key,method,'CONFIRMED',invoice,0,stamp+make_interval(mins=>n*12),actor,actor,shift_key,stamp+make_interval(mins=>n*12));
          UPDATE orders SET status='PAID',paid_at=stamp+make_interval(mins=>n*12) WHERE id=order_key;
          IF method='CASH' THEN cash:=cash+invoice; ELSE bank:=bank+invoice; END IF;
        END IF;
        INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
        VALUES(actor,'DEMO_ORDER_IMPORTED',order_key::text,gen_random_uuid(),'{"source":"local-demo"}',stamp+make_interval(mins=>n*12));
      END LOOP;
      INSERT INTO cash_reconciliations(shift_id,expected_cash_sales,expected_bank_sales,counted_cash,created_at)
      VALUES(shift_key,cash,bank,500000+cash+((day_no+slot)%3-1)*10000,stamp+interval '5 hours');
      INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
      VALUES(actor,'DEMO_SHIFT_IMPORTED',shift_key::text,gen_random_uuid(),'{"source":"local-demo"}',stamp+interval '5 hours');
    END LOOP;
  END LOOP;
END
$seed$;
COMMIT;
