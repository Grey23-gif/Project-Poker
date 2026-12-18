\set ON_ERROR_STOP on
BEGIN;
DO $$ BEGIN IF current_database()!~'^phase8(qa|capacity_[a-f0-9]{8})$' THEN RAISE EXCEPTION 'QA only'; END IF; END $$;
CREATE TEMP TABLE cap_context ON COMMIT DROP AS SELECT id actor,(SELECT id FROM users WHERE username='prod-cashier') cashier,
 ('2023-11-01'::date + (:month - 1)*interval '30 days') started FROM users WHERE username='phase8admin';
CREATE TEMP TABLE cap_orders ON COMMIT DROP AS
SELECT n,md5('cap-order-'||:month||'-'||n)::uuid id,md5('cap-shift-'||:month||'-'||((n-1)/40+1))::uuid shift_id,
 started+(n-1)*interval '36 minutes' event_at FROM generate_series(1,1200)n CROSS JOIN cap_context;
INSERT INTO shifts(id,code,template_id,cashier_id,business_date,opened_at,closed_at,closed_by,opening_cash)
SELECT md5('cap-shift-'||:month||'-'||n)::uuid,'CAP-S-'||:month||'-'||n,t.id,c.cashier,(c.started+(n-1)*interval '1 day')::date,
 c.started+(n-1)*interval '1 day',c.started+n*interval '1 day'-interval '1 second',c.actor,500000
FROM generate_series(1,30)n CROSS JOIN cap_context c CROSS JOIN LATERAL(SELECT id FROM shift_templates ORDER BY code LIMIT 1)t;
INSERT INTO orders(id,number,cashier_id,shift_id,subtotal,status,created_at)
SELECT o.id,'CAP-O-'||:month||'-'||n,c.cashier,o.shift_id,(1+n%4)*25000,'DRAFT',o.event_at FROM cap_orders o CROSS JOIN cap_context c;
CREATE TEMP TABLE cap_items ON COMMIT DROP AS
SELECT md5('cap-item-'||o.id||'-'||i)::uuid id,o.id order_id,md5('capacity-product-'||((o.n+i)%19+1))::uuid product_id,o.event_at
FROM cap_orders o CROSS JOIN LATERAL generate_series(1,1+o.n%4)i;
INSERT INTO order_items(id,order_id,product_id,product_name,unit_price,quantity,created_at)
SELECT id,order_id,product_id,'Capacity drink',25000,1,event_at FROM cap_items;
INSERT INTO inventory_transactions(product_id,order_item_id,quantity_delta,reason,actor_id,operation,before_stock,after_stock,created_at)
SELECT i.product_id,i.id,-1,'POS sale',c.cashier,'POS_SALE',p.stock-row_number()OVER(PARTITION BY i.product_id ORDER BY i.event_at,i.id)+1,
 p.stock-row_number()OVER(PARTITION BY i.product_id ORDER BY i.event_at,i.id),i.event_at
FROM cap_items i JOIN products p ON p.id=i.product_id CROSS JOIN cap_context c;
UPDATE products p SET stock=p.stock-x.qty FROM(SELECT product_id,count(*)::int qty FROM cap_items GROUP BY product_id)x WHERE p.id=x.product_id;
INSERT INTO payments(order_id,method,amount_received,created_by,confirmed_by,confirmed_at,shift_id,created_at)
SELECT o.id,CASE WHEN o.n%10<7 THEN 'CASH' ELSE 'BANK_TRANSFER' END,(1+n%4)*25000,c.cashier,c.actor,o.event_at,o.shift_id,o.event_at
FROM cap_orders o CROSS JOIN cap_context c;
UPDATE orders SET status='PAID',paid_at=created_at WHERE id IN(SELECT id FROM cap_orders);
INSERT INTO cash_reconciliations(shift_id,expected_cash_sales,expected_bank_sales,counted_cash)
SELECT s.id,sum(CASE WHEN p.method='CASH' THEN p.amount_received ELSE 0 END),sum(CASE WHEN p.method='BANK_TRANSFER' THEN p.amount_received ELSE 0 END),
 s.opening_cash+sum(CASE WHEN p.method='CASH' THEN p.amount_received ELSE 0 END)
FROM shifts s JOIN payments p ON p.shift_id=s.id WHERE s.code LIKE 'CAP-S-'||:month||'-%' GROUP BY s.id;
CREATE TEMP TABLE cap_tours ON COMMIT DROP AS SELECT n tour_no,md5('cap-tour-'||:month||'-'||n)::uuid id,c.started+(n-1)*interval '12 hours' event_at,
 md5('capacity-template-'||(n%7+1))::uuid template_id FROM generate_series(1,60)n CROSS JOIN cap_context c;
INSERT INTO tournament_sessions(id,template_id,created_by,template_snapshot,status,entries,unique_players,remaining,code,name,started_at,ended_at,finalized_at,finalized_by,issued_chips,final_results,created_at)
SELECT x.id,t.id,c.actor,jsonb_build_object('id',t.id,'code',t.code,'name',t.name)||t.configuration,'COMPLETED',50,38,1,
 'CAP-T-'||:month||'-'||x.tour_no,'Capacity historical tournament',x.event_at,x.event_at+interval '3 hours',x.event_at+interval '3 hours',c.actor,500000,
 jsonb_build_object('entries',50,'uniquePlayers',38,'remaining',1,'totalStack',500000),x.event_at
FROM cap_tours x JOIN tournament_templates t ON t.id=x.template_id CROSS JOIN cap_context c;
INSERT INTO tournament_clock_states(session_id,stage_index,remaining_seconds,elapsed_seconds,last_synced_at)
SELECT id,2,0,10800,event_at+interval '3 hours' FROM cap_tours;
CREATE TEMP TABLE cap_entries ON COMMIT DROP AS
SELECT x.id session_id,n,md5('cap-entry-'||x.id||'-'||n)::uuid id,md5('capacity-user-'||CASE WHEN n>38 THEN n-38 ELSE n END)::uuid player_id,
 x.event_at+CASE WHEN n>38 THEN interval '90 minutes' WHEN n>27 THEN interval '45 minutes' ELSE interval '0 minutes' END event_at,
 x.event_at+CASE WHEN n<=12 THEN interval '30 minutes' WHEN n=13 THEN interval '3 hours' WHEN n<=27 THEN interval '60 minutes' WHEN n<=38 THEN interval '75 minutes' ELSE interval '150 minutes' END eliminated
FROM cap_tours x CROSS JOIN generate_series(1,50)n;
INSERT INTO table_assignments(id,table_id,seat_number,player_id,created_at,released_at,assigned_by,released_by)
SELECT e.id,t.ids[((CASE WHEN e.n>38 THEN e.n-38 WHEN e.n>27 THEN e.n-27 ELSE e.n END)-1)/9+1],((CASE WHEN e.n>38 THEN e.n-38 WHEN e.n>27 THEN e.n-27 ELSE e.n END)-1)%9+1,e.player_id,e.event_at,e.eliminated,c.cashier,c.cashier FROM cap_entries e CROSS JOIN cap_context c CROSS JOIN (SELECT array_agg(id ORDER BY label)ids FROM poker_tables)t;
INSERT INTO tournament_participants(id,session_id,player_id,initial_chips,current_chips,eliminated_at,checked_in_at,registered_by,eliminated_by,entry_type,seat_assignment_id,created_at)
SELECT e.id,e.session_id,e.player_id,10000,CASE WHEN n=13 THEN 500000 ELSE 0 END,CASE WHEN n=13 THEN NULL ELSE e.eliminated END,
 e.event_at,c.cashier,CASE WHEN n=13 THEN NULL ELSE c.cashier END,CASE WHEN n>38 THEN 'RE_ENTRY' ELSE 'BUY_IN' END,e.id,e.event_at
FROM cap_entries e CROSS JOIN cap_context c;
INSERT INTO point_requests(id,code,requester_id,session_id,kind,reason,reward_snapshot,status,system_generated,created_at)
SELECT id,'CAP-R-'||:month||'-'||tour_no,c.cashier,id,'TOUR_REWARD','QA historical award',jsonb_build_object('entries',50,'totalPrize',500),'PENDING',true,event_at+interval '3 hours'
FROM cap_tours CROSS JOIN cap_context c;
CREATE TEMP TABLE cap_points ON COMMIT DROP AS
SELECT md5('cap-point-'||x.id||'-'||n)::uuid id,x.id request_id,md5('capacity-user-'||(n+12))::uuid player_id,
 CASE n WHEN 1 THEN 250 WHEN 2 THEN 150 ELSE 100 END amount,n rank,x.event_at+interval '3 hours' event_at
FROM cap_tours x CROSS JOIN generate_series(1,3)n;
INSERT INTO point_request_items(id,request_id,player_id,amount,top_rank,created_at) SELECT id,request_id,player_id,amount,rank,event_at FROM cap_points;
INSERT INTO point_transactions(request_item_id,balance_after,created_at)
SELECT x.id,p.balance+sum(x.amount)OVER(PARTITION BY x.player_id ORDER BY x.event_at,x.id),x.event_at FROM cap_points x JOIN player_profiles p ON p.user_id=x.player_id;
UPDATE player_profiles p SET balance=p.balance+x.amount FROM(SELECT player_id,sum(amount)amount FROM cap_points GROUP BY player_id)x WHERE p.user_id=x.player_id;
UPDATE point_requests SET status='APPROVED',reviewer_id=c.actor,reviewed_at=created_at FROM cap_context c WHERE id IN(SELECT id FROM cap_tours);
INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
SELECT c.cashier,event,'order:'||o.id,gen_random_uuid(),jsonb_build_object('status','PAID','amount',(1+o.n%4)*25000),o.event_at
FROM cap_orders o CROSS JOIN cap_context c CROSS JOIN unnest(ARRAY['ORDER_CREATED','ORDER_CHECKOUT','PAYMENT_CONFIRMED'])event;
INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
SELECT c.cashier,event,'participant:'||e.id,gen_random_uuid(),jsonb_build_object('sessionId',e.session_id,'entryType',CASE WHEN n>38 THEN 'RE_ENTRY' ELSE 'BUY_IN' END),e.event_at
FROM cap_entries e CROSS JOIN cap_context c CROSS JOIN unnest(ARRAY['PARTICIPANT_REGISTERED','SEAT_ASSIGNED','PARTICIPANT_ELIMINATED'])event;
INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
SELECT c.actor,'POINT_REQUEST_APPROVED','point_request:'||t.id,gen_random_uuid(),jsonb_build_object('amount',500,'items',3),t.event_at FROM cap_tours t CROSS JOIN cap_context c;
INSERT INTO auth_sessions(user_id,created_at,expires_at,revoked_at)
SELECT u.id,c.started+(n-1)*interval '1 day',c.started+n*interval '1 day',c.started+n*interval '1 day'
FROM users u CROSS JOIN generate_series(1,30)n CROSS JOIN cap_context c;
INSERT INTO audit_logs(actor_id,action,target,request_id,details,created_at)
SELECT u.id,'LOGIN_SUCCEEDED','user:'||u.id,gen_random_uuid(),'{}',c.started+(n-1)*interval '1 day'
FROM users u CROSS JOIN generate_series(1,30)n CROSS JOIN cap_context c;
COMMIT;
