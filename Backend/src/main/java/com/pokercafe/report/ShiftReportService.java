package com.pokercafe.report;

import com.pokercafe.common.BusinessException;
import com.pokercafe.common.CoreQueries;
import com.pokercafe.report.ReportModels.*;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ShiftReportService {
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private final JdbcTemplate db;
    private final Clock clock;

    public record ShiftReportResponse(
            LocalDate fromDate, LocalDate toDate, String timezone,
            ShiftReportSummary summary, CoreQueries.Page<ShiftReportRow> shifts) {}

    public ShiftReportService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public ShiftReportResponse report(int page, int size, String sort, LocalDate fromDate, LocalDate toDate,
            String status, UUID cashierId, String q) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        String cleanStatus = validateShiftStatus(status);
        String orderClause = resolveSort(sort);

        var args = new ArrayList<Object>();
        String where = buildWhere(args, w, cleanStatus, cashierId, q);

        String summarySql = """
                WITH shift_agg AS (
                    SELECT s.id,
                           s.closed_at,
                           s.opening_cash,
                           COALESCE(r.expected_cash_sales,
                               COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'CASH'), 0))::bigint AS cash_rev,
                           COALESCE(r.expected_bank_sales,
                               COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'BANK_TRANSFER'), 0))::bigint AS bank_rev,
                           COUNT(o.id) FILTER (WHERE %s)::bigint AS paid_cnt
                    FROM shifts s
                    JOIN shift_templates st ON st.id = s.template_id
                    JOIN users u ON u.id = s.cashier_id
                    LEFT JOIN cash_reconciliations r ON r.shift_id = s.id
                    LEFT JOIN orders o ON o.shift_id = s.id
                    LEFT JOIN payments p ON p.order_id = o.id
                    WHERE %s
                    GROUP BY s.id, s.closed_at, s.opening_cash, r.expected_cash_sales, r.expected_bank_sales
                )
                SELECT COUNT(*)::bigint AS shift_cnt,
                       COUNT(*) FILTER (WHERE closed_at IS NULL)::bigint AS open_cnt,
                       COUNT(*) FILTER (WHERE closed_at IS NOT NULL)::bigint AS closed_cnt,
                       COALESCE(SUM(cash_rev), 0)::bigint AS total_cash,
                       COALESCE(SUM(bank_rev), 0)::bigint AS total_bank,
                       COALESCE(SUM(cash_rev + bank_rev), 0)::bigint AS total_rev,
                       COALESCE(SUM(paid_cnt), 0)::bigint AS total_orders
                FROM shift_agg
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                where);

        ShiftReportSummary summary = db.queryForObject(summarySql, (rs, n) -> new ShiftReportSummary(
                rs.getLong("shift_cnt"), rs.getLong("open_cnt"), rs.getLong("closed_cnt"),
                rs.getLong("total_cash"), rs.getLong("total_bank"), rs.getLong("total_rev"),
                rs.getLong("total_orders")), args.toArray());

        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);

        String listSql = """
                SELECT s.id AS shift_id,
                       s.code AS shift_code,
                       st.name AS template_name,
                       s.business_date,
                       CASE WHEN s.closed_at IS NULL THEN 'OPEN' ELSE 'CLOSED' END AS status,
                       (r.shift_id IS NOT NULL) AS reconciled,
                       s.cashier_id,
                       u.full_name AS cashier_name,
                       s.opened_at,
                       s.closed_at,
                       s.opening_cash,
                       COALESCE(r.expected_cash_sales,
                           COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'CASH'), 0))::bigint AS cash_revenue,
                       COALESCE(r.expected_bank_sales,
                           COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'BANK_TRANSFER'), 0))::bigint AS bank_revenue,
                       COUNT(o.id) FILTER (WHERE %s)::bigint AS paid_order_count,
                       COUNT(o.id) FILTER (WHERE o.status = 'PENDING_PAYMENT')::bigint AS pending_order_count,
                       r.counted_cash,
                       r.handover_notes
                FROM shifts s
                JOIN shift_templates st ON st.id = s.template_id
                JOIN users u ON u.id = s.cashier_id
                LEFT JOIN cash_reconciliations r ON r.shift_id = s.id
                LEFT JOIN orders o ON o.shift_id = s.id
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE %s
                GROUP BY s.id, s.code, st.name, s.business_date, s.closed_at, s.cashier_id, u.full_name,
                         s.opened_at, s.opening_cash, r.shift_id, r.expected_cash_sales, r.expected_bank_sales,
                         r.counted_cash, r.handover_notes
                ORDER BY %s, s.id ASC
                LIMIT ? OFFSET ?
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                where, orderClause);

        List<ShiftReportRow> items = db.query(listSql, (rs, n) -> mapShiftRow(rs), pageArgs.toArray());
        long total = summary != null ? summary.shiftCount() : 0L;
        return new ShiftReportResponse(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                summary, new CoreQueries.Page<>(items, page, size, total));
    }

    public ResponseEntity<byte[]> exportCsv(LocalDate fromDate, LocalDate toDate, String status, UUID cashierId, String q) {
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        String cleanStatus = validateShiftStatus(status);
        var args = new ArrayList<Object>();
        String where = buildWhere(args, w, cleanStatus, cashierId, q);
        args.add(ReportQuerySupport.MAX_EXPORT_ROWS + 1);

        String sql = """
                SELECT s.id AS shift_id,
                       s.code AS shift_code,
                       st.name AS template_name,
                       s.business_date,
                       CASE WHEN s.closed_at IS NULL THEN 'OPEN' ELSE 'CLOSED' END AS status,
                       (r.shift_id IS NOT NULL) AS reconciled,
                       s.cashier_id,
                       u.full_name AS cashier_name,
                       s.opened_at,
                       s.closed_at,
                       s.opening_cash,
                       COALESCE(r.expected_cash_sales,
                           COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'CASH'), 0))::bigint AS cash_revenue,
                       COALESCE(r.expected_bank_sales,
                           COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'BANK_TRANSFER'), 0))::bigint AS bank_revenue,
                       COUNT(o.id) FILTER (WHERE %s)::bigint AS paid_order_count,
                       COUNT(o.id) FILTER (WHERE o.status = 'PENDING_PAYMENT')::bigint AS pending_order_count,
                       r.counted_cash,
                       r.handover_notes
                FROM shifts s
                JOIN shift_templates st ON st.id = s.template_id
                JOIN users u ON u.id = s.cashier_id
                LEFT JOIN cash_reconciliations r ON r.shift_id = s.id
                LEFT JOIN orders o ON o.shift_id = s.id
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE %s
                GROUP BY s.id, s.code, st.name, s.business_date, s.closed_at, s.cashier_id, u.full_name,
                         s.opened_at, s.opening_cash, r.shift_id, r.expected_cash_sales, r.expected_bank_sales,
                         r.counted_cash, r.handover_notes
                ORDER BY s.opened_at DESC, s.id ASC
                LIMIT ?
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                where);

        List<ShiftReportRow> list = db.query(sql, (rs, n) -> mapShiftRow(rs), args.toArray());
        if (list.size() > ReportQuerySupport.MAX_EXPORT_ROWS) {
            throw new BusinessException("Shift export exceeds limit of " + ReportQuerySupport.MAX_EXPORT_ROWS + " rows");
        }
        List<List<Object>> rows = list.stream().map(s -> List.<Object>of(
                s.shiftCode(),
                s.businessDate().toString(),
                s.templateName(),
                s.cashierName(),
                s.status(),
                s.reconciled() ? "RECONCILED" : "PROVISIONAL",
                s.openedAt().atZoneSameInstant(ReportQuerySupport.CLUB_ZONE).format(TS_FMT),
                s.closedAt() == null ? "" : s.closedAt().atZoneSameInstant(ReportQuerySupport.CLUB_ZONE).format(TS_FMT),
                s.openingCash(),
                s.cashRevenue(),
                s.bankTransferRevenue(),
                s.totalRevenue(),
                s.paidOrderCount(),
                s.expectedCash(),
                s.countedCash() == null ? "" : s.countedCash(),
                s.cashDifference() == null ? "" : s.cashDifference(),
                s.handoverNotes() == null ? "" : s.handoverNotes())).toList();

        List<String> headers = List.of(
                "Shift Code", "Business Date", "Template", "Cashier", "Status", "Reconciliation State",
                "Opened At (Asia/Ho_Chi_Minh)", "Closed At (Asia/Ho_Chi_Minh)", "Opening Cash (VND)",
                "Cash Revenue (VND)", "Bank Revenue (VND)", "Total Revenue (VND)", "Paid Orders",
                "Expected Cash In Drawer (VND)", "Counted Cash (VND)", "Cash Difference (VND)", "Handover Notes");
        return CsvExporter.csvResponse(String.format("shifts-report_%s_%s.csv", w.fromDate(), w.toDate()), headers, rows);
    }

    private static ShiftReportRow mapShiftRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        long opening = rs.getLong("opening_cash");
        long cash = rs.getLong("cash_revenue");
        long bank = rs.getLong("bank_revenue");
        long expectedDrawer = opening + cash;
        Long counted = rs.getObject("counted_cash") == null ? null : rs.getLong("counted_cash");
        Long diff = counted == null ? null : (counted - expectedDrawer);
        return new ShiftReportRow(
                rs.getObject("shift_id", UUID.class),
                rs.getString("shift_code"),
                rs.getString("template_name"),
                rs.getObject("business_date", LocalDate.class),
                rs.getString("status"),
                rs.getBoolean("reconciled"),
                rs.getObject("cashier_id", UUID.class),
                rs.getString("cashier_name"),
                rs.getObject("opened_at", OffsetDateTime.class),
                rs.getObject("closed_at", OffsetDateTime.class),
                opening, cash, bank, cash + bank,
                rs.getLong("paid_order_count"), rs.getLong("pending_order_count"),
                expectedDrawer, counted, diff, rs.getString("handover_notes"));
    }

    private static String buildWhere(List<Object> args, DateWindow w, String cleanStatus, UUID cashierId, String q) {
        var sb = new StringBuilder("s.business_date >= ? AND s.business_date <= ?");
        args.add(w.fromDate());
        args.add(w.toDate());
        if ("OPEN".equals(cleanStatus)) sb.append(" AND s.closed_at IS NULL");
        if ("CLOSED".equals(cleanStatus)) sb.append(" AND s.closed_at IS NOT NULL");
        if (cashierId != null) {
            args.add(cashierId);
            sb.append(" AND s.cashier_id = ?");
        }
        sb.append(CoreQueries.filter(args, "strpos(lower(s.code||' '||st.name||' '||u.full_name), lower(?)) > 0", q));
        return sb.toString();
    }

    private static String validateShiftStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String upper = status.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("OPEN", "CLOSED").contains(upper)) {
            throw new BusinessException("Invalid shift status; allowed: OPEN, CLOSED");
        }
        return upper;
    }

    private static String resolveSort(String sort) {
        Map<String, String> allowed = Map.of(
                "openedAt", "s.opened_at",
                "closedAt", "s.closed_at",
                "businessDate", "s.business_date",
                "code", "s.code");
        String[] parts = sort.split(",", -1);
        String col = allowed.get(parts[0]);
        if (col == null || parts.length > 2 || (parts.length == 2 && !Set.of("asc", "desc").contains(parts[1]))) {
            throw new BusinessException("Invalid sort field");
        }
        String dir = parts.length == 2 ? parts[1] : "desc";
        return col + " " + dir;
    }
}
