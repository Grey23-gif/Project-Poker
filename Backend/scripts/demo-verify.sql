\set ON_ERROR_STOP on
DO $check$
BEGIN
  IF current_database() <> 'pjpoker_demo' THEN RAISE EXCEPTION 'Wrong database'; END IF;
  IF EXISTS (SELECT 1 FROM products p WHERE p.stock IS NOT NULL AND p.stock <>
    (SELECT coalesce(sum(quantity_delta),0) FROM inventory_transactions t WHERE t.product_id=p.id))
    THEN RAISE EXCEPTION 'Stock does not match ledger'; END IF;
  IF EXISTS (SELECT 1 FROM player_profiles p WHERE p.balance <>
    (SELECT coalesce(sum(i.amount),0) FROM point_transactions t JOIN point_request_items i
      ON i.id=t.request_item_id WHERE i.player_id=p.user_id))
    THEN RAISE EXCEPTION 'Points do not match ledger'; END IF;
  IF EXISTS (SELECT 1 FROM payments p JOIN orders o ON o.id=p.order_id
    WHERE p.status='CONFIRMED' AND (o.status NOT IN ('PAID','COMPLETED') OR p.amount_received-p.change_amount<>o.total))
    THEN RAISE EXCEPTION 'Payment does not match order'; END IF;
  IF EXISTS (
    SELECT 1 FROM cash_reconciliations r JOIN shifts s ON s.id=r.shift_id
    LEFT JOIN LATERAL (
        SELECT coalesce(sum(o.total) FILTER (WHERE p.method='CASH'),0) cash,
               coalesce(sum(o.total) FILTER (WHERE p.method='BANK_TRANSFER'),0) bank
        FROM orders o JOIN payments p ON p.order_id=o.id
        WHERE o.shift_id=s.id AND o.status IN ('PAID','COMPLETED') AND p.status='CONFIRMED'
    ) totals ON true
    WHERE r.expected_cash_sales<>totals.cash OR r.expected_bank_sales<>totals.bank
  ) THEN RAISE EXCEPTION 'Shift does not match payments'; END IF;
END
$check$;
SELECT (SELECT count(*) FROM users) AS accounts,
 (SELECT count(*) FROM player_profiles) AS members,
 (SELECT count(*) FROM products) AS products,
 (SELECT count(*) FROM tournament_sessions) AS tournaments,
 (SELECT count(*) FROM tournament_participants) AS participants,
 (SELECT count(*) FROM shifts) AS shifts,
 (SELECT count(*) FROM orders) AS orders,
 (SELECT count(*) FROM payments) AS payments,
 (SELECT coalesce(sum(total),0) FROM orders WHERE status IN ('PAID','COMPLETED')) AS revenue_vnd,
 pg_size_pretty(pg_database_size(current_database())) AS database_size;
