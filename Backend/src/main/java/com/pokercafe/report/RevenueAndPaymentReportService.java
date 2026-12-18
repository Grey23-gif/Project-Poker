package com.pokercafe.report;

import com.pokercafe.common.BusinessException;
import com.pokercafe.common.CoreQueries;
import com.pokercafe.report.ReportModels.*;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class RevenueAndPaymentReportService {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final JdbcTemplate db;
    private final Clock clock;

    public RevenueAndPaymentReportService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public RevenueSummary revenueSummary(LocalDate fromDate, LocalDate toDate, UUID shiftId, String paymentMethod) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        String method = ReportQuerySupport.validatePaymentMethodFilter(paymentMethod);
        DateWindow prev = ReportQuerySupport.previousWindow(w);

        long[] cur = queryTotals(w, shiftId, method);
        long[] prevTotals = queryTotals(prev, shiftId, method);
        long[] nonRev = queryCancelledAndPending(w, shiftId, method);

        long gross = cur[0], discount = cur[1], net = cur[2], paidCount = cur[3];
        long cashRev = cur[4], cashCnt = cur[5], bankRev = cur[6], bankCnt = cur[7];
        BigDecimal aov = ReportQuerySupport.averageOrderValue(net, paidCount);
        PeriodComparison cmp = ReportQuerySupport.comparePeriods(prev, net, prevTotals[2], prevTotals[3]);

        return new RevenueSummary(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                gross, discount, net, paidCount, aov,
                cashRev, cashCnt, bankRev, bankCnt,
                nonRev[0], nonRev[1], nonRev[2], nonRev[3], cmp);
    }

    public RevenueTrendReport revenueTrend(LocalDate fromDate, LocalDate toDate, String groupBy,
            UUID shiftId, String paymentMethod) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        String bucket = ReportQuerySupport.validateGroupBy(groupBy);
        String method = ReportQuerySupport.validatePaymentMethodFilter(paymentMethod);

        String stepInterval = switch (bucket) {
            case "DAY" -> "1 day";
            case "WEEK" -> "1 week";
            default -> "1 month";
        };
        String truncUnit = bucket.toLowerCase(Locale.ROOT);
        String startExpr = bucket.equals("DAY") ? "?::date" : "date_trunc('" + truncUnit + "', ?::date)::date";
        String bucketExpr = "date_trunc('" + truncUnit + "', (" + ReportQuerySupport.EFFECTIVE_PAID_AT
                + ") AT TIME ZONE '" + ReportQuerySupport.CLUB_ZONE_ID + "')::date";

        var args = new ArrayList<Object>();
        args.add(w.fromDate());
        args.add(w.toDate());
        args.add(w.fromTs());
        args.add(w.toTs());
        String extra = appendOrderFilter(args, shiftId, method);

        String sql = String.format("""
                WITH series AS (
                    SELECT gs::date AS bucket_date
                    FROM generate_series(%s, %s, interval '%s') gs
                ),
                agg AS (
                    SELECT %s AS bucket_date,
                           COALESCE(SUM(o.subtotal), 0)::bigint AS gross_sales,
                           COALESCE(SUM(o.subtotal - o.total), 0)::bigint AS discount_amount,
                           COALESCE(SUM(o.total), 0)::bigint AS net_revenue,
                           COALESCE(SUM(o.total) FILTER (WHERE p.method = 'CASH'), 0)::bigint AS cash_revenue,
                           COALESCE(SUM(o.total) FILTER (WHERE p.method = 'BANK_TRANSFER'), 0)::bigint AS bank_revenue,
                           COUNT(o.id)::bigint AS paid_order_count
                    FROM orders o
                    JOIN payments p ON p.order_id = o.id
                    WHERE %s
                      AND (%s) >= ? AND (%s) < ?
                      %s
                    GROUP BY 1
                )
                SELECT s.bucket_date,
                       COALESCE(a.gross_sales, 0)::bigint AS gross_sales,
                       COALESCE(a.discount_amount, 0)::bigint AS discount_amount,
                       COALESCE(a.net_revenue, 0)::bigint AS net_revenue,
                       COALESCE(a.cash_revenue, 0)::bigint AS cash_revenue,
                       COALESCE(a.bank_revenue, 0)::bigint AS bank_revenue,
                       COALESCE(a.paid_order_count, 0)::bigint AS paid_order_count
                FROM series s
                LEFT JOIN agg a ON a.bucket_date = s.bucket_date
                ORDER BY s.bucket_date ASC
                """, startExpr, startExpr, stepInterval, bucketExpr,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT, extra);

        List<RevenueTrendPoint> points = db.query(sql, (rs, n) -> {
            LocalDate d = rs.getObject("bucket_date", LocalDate.class);
            return new RevenueTrendPoint(d, formatBucketLabel(bucket, d),
                    rs.getLong("gross_sales"), rs.getLong("discount_amount"), rs.getLong("net_revenue"),
                    rs.getLong("cash_revenue"), rs.getLong("bank_revenue"), rs.getLong("paid_order_count"));
        }, args.toArray());

        long totalNet = points.stream().mapToLong(RevenueTrendPoint::netRevenue).sum();
        long totalCount = points.stream().mapToLong(RevenueTrendPoint::paidOrderCount).sum();
        return new RevenueTrendReport(w.fromDate(), w.toDate(), bucket, ReportQuerySupport.CLUB_ZONE_ID,
                totalNet, totalCount, points);
    }

    public PaymentReport paymentReport(LocalDate fromDate, LocalDate toDate, UUID shiftId) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String shiftSql = CoreQueries.filter(args, "o.shift_id = ?", shiftId);

        String confirmedSql = """
                SELECT p.method, COUNT(o.id)::bigint AS cnt, COALESCE(SUM(o.total), 0)::bigint AS total
                FROM orders o
                JOIN payments p ON p.order_id = o.id
                WHERE %s
                  AND (%s) >= ? AND (%s) < ?
                  %s
                GROUP BY p.method
                """.formatted(ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT, shiftSql);

        Map<String, long[]> map = new LinkedHashMap<>();
        map.put("CASH", new long[]{0L, 0L});
        map.put("BANK_TRANSFER", new long[]{0L, 0L});
        db.query(confirmedSql, rs -> {
            String m = rs.getString("method");
            map.put(m, new long[]{rs.getLong("cnt"), rs.getLong("total")});
        }, args.toArray());

        long confirmedCount = map.values().stream().mapToLong(v -> v[0]).sum();
        long confirmedTotal = map.values().stream().mapToLong(v -> v[1]).sum();

        List<PaymentMethodBreakdownRow> byMethod = map.entrySet().stream()
                .map(e -> new PaymentMethodBreakdownRow(
                        e.getKey(),
                        e.getValue()[0],
                        e.getValue()[1],
                        ReportQuerySupport.sharePercent(e.getValue()[1], confirmedTotal)))
                .toList();

        var pendArgs = new ArrayList<Object>();
        pendArgs.add(w.fromTs());
        pendArgs.add(w.toTs());
        String pendShift = CoreQueries.filter(pendArgs, "o.shift_id = ?", shiftId);
        long[] pending = db.queryForObject("""
                SELECT COUNT(o.id)::bigint AS cnt, COALESCE(SUM(o.total), 0)::bigint AS total
                FROM orders o
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE (o.status = 'PENDING_PAYMENT' OR p.status = 'PENDING')
                  AND o.status <> 'CANCELLED'
                  AND o.created_at >= ? AND o.created_at < ?
                  %s
                """.formatted(pendShift),
                (rs, n) -> new long[]{rs.getLong("cnt"), rs.getLong("total")},
                pendArgs.toArray());

        return new PaymentReport(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                confirmedCount, confirmedTotal, byMethod,
                new PendingPaymentInfo(pending != null ? pending[0] : 0L, pending != null ? pending[1] : 0L));
    }

    public CategoryRevenueReport byCategory(LocalDate fromDate, LocalDate toDate, UUID shiftId, String paymentMethod) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        String method = ReportQuerySupport.validatePaymentMethodFilter(paymentMethod);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String extra = appendOrderFilter(args, shiftId, method);

        String sql = """
                WITH eligible_orders AS (
                    SELECT o.id, o.subtotal, o.total
                    FROM orders o
                    JOIN payments p ON p.order_id = o.id
                    WHERE %s
                      AND (%s) >= ? AND (%s) < ?
                      %s
                ),
                %s
                SELECT c.code AS category_code,
                       c.name AS category_name,
                       COUNT(DISTINCT fi.order_id)::bigint AS order_count,
                       COALESCE(SUM(fi.quantity), 0)::bigint AS quantity_sold,
                       COALESCE(SUM(fi.gross_line), 0)::bigint AS gross_sales,
                       COALESCE(SUM(fi.gross_line - fi.net_line), 0)::bigint AS discount_allocated,
                       COALESCE(SUM(fi.net_line), 0)::bigint AS net_revenue
                FROM final_items fi
                JOIN products pr ON pr.id = fi.product_id
                JOIN categories c ON c.code = pr.category
                GROUP BY c.code, c.name
                ORDER BY net_revenue DESC, c.code ASC
                """.formatted(ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT, extra,
                ReportQuerySupport.ALLOCATED_ITEMS_SUBQUERY);

        List<CategoryRevenueRow> raw = db.query(sql, (rs, n) -> new CategoryRevenueRow(
                rs.getString("category_code"),
                rs.getString("category_name"),
                rs.getLong("order_count"),
                rs.getLong("quantity_sold"),
                rs.getLong("gross_sales"),
                rs.getLong("discount_allocated"),
                rs.getLong("net_revenue"),
                BigDecimal.ZERO), args.toArray());

        long totalNet = raw.stream().mapToLong(CategoryRevenueRow::netRevenue).sum();
        List<CategoryRevenueRow> rows = raw.stream()
                .map(r -> new CategoryRevenueRow(
                        r.categoryCode(), r.categoryName(), r.orderCount(), r.quantitySold(),
                        r.grossSales(), r.discountAllocated(), r.netRevenue(),
                        ReportQuerySupport.sharePercent(r.netRevenue(), totalNet)))
                .toList();

        return new CategoryRevenueReport(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID, totalNet, rows);
    }

    public ResponseEntity<byte[]> exportRevenueCsv(LocalDate fromDate, LocalDate toDate,
            UUID shiftId, String paymentMethod) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        String method = ReportQuerySupport.validatePaymentMethodFilter(paymentMethod);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String extra = appendOrderFilter(args, shiftId, method);
        args.add(ReportQuerySupport.MAX_EXPORT_ROWS + 1);

        String sql = """
                SELECT o.number,
                       (%s) AS effective_paid_at,
                       COALESCE(s.code, '') AS shift_code,
                       u.full_name AS cashier_name,
                       COALESCE(o.table_label, '') AS table_label,
                       COALESCE(o.customer_name, '') AS customer_name,
                       p.method,
                       o.subtotal,
                       (o.subtotal - o.total) AS discount_amount,
                       o.total,
                       o.status
                FROM orders o
                JOIN payments p ON p.order_id = o.id
                JOIN users u ON u.id = o.cashier_id
                LEFT JOIN shifts s ON s.id = o.shift_id
                WHERE %s
                  AND (%s) >= ? AND (%s) < ?
                  %s
                ORDER BY effective_paid_at ASC, o.id ASC
                LIMIT ?
                """.formatted(ReportQuerySupport.EFFECTIVE_PAID_AT,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT, extra);

        List<List<Object>> rows = db.query(sql, (rs, n) -> {
            Timestamp ts = rs.getTimestamp("effective_paid_at");
            String localTime = ts == null ? "" : ts.toInstant().atZone(ReportQuerySupport.CLUB_ZONE).format(TS_FMT);
            return List.<Object>of(
                    rs.getString("number"),
                    localTime,
                    rs.getString("shift_code"),
                    rs.getString("cashier_name"),
                    rs.getString("table_label"),
                    rs.getString("customer_name"),
                    rs.getString("method"),
                    rs.getLong("subtotal"),
                    rs.getLong("discount_amount"),
                    rs.getLong("total"),
                    rs.getString("status"));
        }, args.toArray());

        if (rows.size() > ReportQuerySupport.MAX_EXPORT_ROWS) {
            throw new BusinessException("Export exceeds maximum limit of " + ReportQuerySupport.MAX_EXPORT_ROWS + " rows; narrow date range");
        }
        List<String> headers = List.of(
                "Order Number", "Paid At (Asia/Ho_Chi_Minh)", "Shift Code", "Cashier",
                "Table", "Customer", "Payment Method", "Gross Sales (VND)", "Discount (VND)",
                "Net Revenue (VND)", "Status");
        String filename = String.format("revenue-report_%s_%s.csv", w.fromDate(), w.toDate());
        return CsvExporter.csvResponse(filename, headers, rows);
    }

    private long[] queryTotals(DateWindow w, UUID shiftId, String method) {
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String extra = appendOrderFilter(args, shiftId, method);
        String sql = """
                SELECT COALESCE(SUM(o.subtotal), 0)::bigint AS gross_sales,
                       COALESCE(SUM(o.subtotal - o.total), 0)::bigint AS discount_amount,
                       COALESCE(SUM(o.total), 0)::bigint AS net_revenue,
                       COUNT(o.id)::bigint AS paid_count,
                       COALESCE(SUM(o.total) FILTER (WHERE p.method = 'CASH'), 0)::bigint AS cash_rev,
                       COUNT(o.id) FILTER (WHERE p.method = 'CASH')::bigint AS cash_cnt,
                       COALESCE(SUM(o.total) FILTER (WHERE p.method = 'BANK_TRANSFER'), 0)::bigint AS bank_rev,
                       COUNT(o.id) FILTER (WHERE p.method = 'BANK_TRANSFER')::bigint AS bank_cnt
                FROM orders o
                JOIN payments p ON p.order_id = o.id
                WHERE %s
                  AND (%s) >= ? AND (%s) < ?
                  %s
                """.formatted(ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT, ReportQuerySupport.EFFECTIVE_PAID_AT, extra);
        return db.queryForObject(sql, (rs, n) -> new long[]{
                rs.getLong("gross_sales"), rs.getLong("discount_amount"), rs.getLong("net_revenue"),
                rs.getLong("paid_count"), rs.getLong("cash_rev"), rs.getLong("cash_cnt"),
                rs.getLong("bank_rev"), rs.getLong("bank_cnt")}, args.toArray());
    }

    private long[] queryCancelledAndPending(DateWindow w, UUID shiftId, String method) {
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String shiftSql = CoreQueries.filter(args, "o.shift_id = ?", shiftId);
        String methodSql = CoreQueries.filter(args, "p.method = ?", method);
        return db.queryForObject("""
                SELECT COUNT(o.id) FILTER (WHERE o.status = 'CANCELLED')::bigint AS cancelled_cnt,
                       COALESCE(SUM(o.total) FILTER (WHERE o.status = 'CANCELLED'), 0)::bigint AS cancelled_amt,
                       COUNT(o.id) FILTER (WHERE o.status = 'PENDING_PAYMENT')::bigint AS pending_cnt,
                       COALESCE(SUM(o.total) FILTER (WHERE o.status = 'PENDING_PAYMENT'), 0)::bigint AS pending_amt
                FROM orders o
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE o.created_at >= ? AND o.created_at < ?
                  %s %s
                """.formatted(shiftSql, methodSql),
                (rs, n) -> new long[]{
                        rs.getLong("cancelled_cnt"), rs.getLong("cancelled_amt"),
                        rs.getLong("pending_cnt"), rs.getLong("pending_amt")}, args.toArray());
    }

    private static String appendOrderFilter(List<Object> args, UUID shiftId, String method) {
        var sb = new StringBuilder();
        if (shiftId != null) {
            args.add(shiftId);
            sb.append(" AND o.shift_id = ?");
        }
        if (method != null) {
            args.add(method);
            sb.append(" AND p.method = ?");
        }
        return sb.toString();
    }

    private static String formatBucketLabel(String bucket, LocalDate date) {
        return switch (bucket) {
            case "MONTH" -> date.format(DateTimeFormatter.ofPattern("MM/yyyy"));
            case "WEEK" -> "W " + date.format(DateTimeFormatter.ofPattern("dd/MM"));
            default -> date.format(DateTimeFormatter.ofPattern("dd/MM"));
        };
    }
}
