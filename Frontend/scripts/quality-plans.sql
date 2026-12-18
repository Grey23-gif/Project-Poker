\set ON_ERROR_STOP on
BEGIN READ ONLY;
SELECT count(*) AS applied_migrations FROM flyway_schema_history WHERE success;
SELECT count(*) AS business_tables FROM pg_tables WHERE schemaname='public' AND tablename <> 'flyway_schema_history';
-- Read paths exercised by the fixture. Timing excludes mutations and lock contention.
EXPLAIN (ANALYZE, BUFFERS) SELECT product_id,quantity FROM order_items WHERE order_id=(SELECT id FROM orders LIMIT 1);
EXPLAIN (ANALYZE, BUFFERS) SELECT stock FROM products WHERE code='VISUAL';
EXPLAIN (ANALYZE, BUFFERS) SELECT status, sum(total) FROM orders WHERE shift_id=(SELECT id FROM shifts LIMIT 1) GROUP BY status;
EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM tournament_clock_states WHERE session_id=(SELECT id FROM tournament_sessions LIMIT 1);
EXPLAIN (ANALYZE, BUFFERS) SELECT * FROM point_request_items WHERE request_id=(SELECT id FROM point_requests LIMIT 1) ORDER BY player_id;
EXPLAIN (ANALYZE, BUFFERS) SELECT user_id,rank() OVER (ORDER BY balance DESC) FROM player_profiles ORDER BY balance DESC LIMIT 20;
EXPLAIN (ANALYZE, BUFFERS) SELECT count(*) FROM shifts WHERE closed_at IS NULL;
EXPLAIN (ANALYZE, BUFFERS) SELECT count(*), sum(o.total) FROM orders o JOIN payments p ON p.order_id=o.id
 WHERE o.status IN ('PAID','COMPLETED') AND p.status='CONFIRMED' AND coalesce(p.confirmed_at,p.created_at)>=current_date-7;
COMMIT;
