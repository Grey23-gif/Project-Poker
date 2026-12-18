package com.pokercafe.shift;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import jakarta.validation.constraints.*;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ShiftService {
    public static final ZoneId CLUB_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyMMdd");

    public record ShiftTemplateView(UUID id, String code, String name, LocalTime startsAt, LocalTime endsAt,
            boolean overnight, boolean active) {}
    public record ReconciliationView(long openingCash, long expectedCashSales, long expectedBankSales,
            long totalSales, long expectedCashInDrawer, long countedCash, long difference, String handoverNotes,
            OffsetDateTime reconciledAt) {}
    public record ShiftSummary(UUID shiftId, long openingCash, long expectedCashSales, long expectedBankSales,
            long totalSales, long expectedCashInDrawer, long completedOrderCount, long cancelledOrderCount,
            long pendingPaymentOrderCount, ReconciliationView reconciliation) {}
    public record ShiftView(UUID id, String code, UUID templateId, String templateName, UUID cashierId,
            String cashierName, LocalDate businessDate, String status, OffsetDateTime openedAt,
            OffsetDateTime closedAt, UUID closedBy, String closedByName, long openingCash, String notes,
            ReconciliationView reconciliation) {}
    public record OpenInput(@NotNull UUID templateId, @NotNull @PositiveOrZero Long openingCash,
            @Size(max = 1000) String notes) {}
    public record CloseInput(@NotNull @PositiveOrZero Long countedCash, @Size(max = 1000) String handoverNotes) {}

    private static final String SHIFT_BASE = """
            FROM shifts s
            JOIN shift_templates t ON t.id = s.template_id
            JOIN users u ON u.id = s.cashier_id
            LEFT JOIN users cu ON cu.id = s.closed_by
            LEFT JOIN cash_reconciliations r ON r.shift_id = s.id
            WHERE true
            """;

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;

    public ShiftService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
    }

    public List<ShiftTemplateView> templates() {
        return db.query("""
                SELECT id, code, name, starts_at, ends_at, (ends_at < starts_at) AS overnight, active
                FROM shift_templates WHERE active ORDER BY starts_at, name
                """, (rs, n) -> new ShiftTemplateView(
                rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getTime("starts_at").toLocalTime(), rs.getTime("ends_at").toLocalTime(),
                rs.getBoolean("overnight"), rs.getBoolean("active")));
    }

    public CoreQueries.Page<ShiftView> list(int page, int size, String sort, String q, String status, LocalDate businessDate) {
        if (status != null && !status.isBlank() && !Set.of("OPEN", "CLOSED").contains(status)) {
            throw new BusinessException("Invalid shift status filter");
        }
        var args = new ArrayList<Object>();
        StringBuilder from = new StringBuilder(SHIFT_BASE);
        from.append(CoreQueries.filter(args, "strpos(lower(s.code||' '||t.name||' '||u.full_name||' '||u.username),lower(?))>0", q));
        if ("OPEN".equals(status)) from.append(" AND s.closed_at IS NULL");
        if ("CLOSED".equals(status)) from.append(" AND s.closed_at IS NOT NULL");
        if (businessDate != null) {
            args.add(businessDate);
            from.append(" AND s.business_date=?");
        }
        // Validate paging/sort before querying.
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid page or size");
        Map<String, String> allowed = Map.of("openedAt", "s.opened_at", "closedAt", "s.closed_at",
                "businessDate", "s.business_date", "code", "s.code");
        String[] parts = sort.split(",", -1);
        String col = allowed.get(parts[0]);
        if (col == null || parts.length > 2 || (parts.length == 2 && !Set.of("asc", "desc").contains(parts[1])))
            throw new BusinessException("Invalid sort");
        String dir = parts.length == 2 ? parts[1] : "desc";
        long total = db.queryForObject("SELECT count(*) " + from, Long.class, args.toArray());
        var values = new ArrayList<>(args);
        values.add(size);
        values.add((long) page * size);
        String sql = """
                SELECT s.id, s.code, s.template_id, t.name AS template_name, s.cashier_id, u.full_name AS cashier_name,
                       s.business_date, s.opened_at, s.closed_at, s.closed_by, cu.full_name AS closed_by_name,
                       s.opening_cash, s.notes,
                       r.expected_cash_sales, r.expected_bank_sales, r.counted_cash, r.handover_notes, r.created_at AS reconciled_at
                """ + from + " ORDER BY " + col + " " + dir + ", s.id LIMIT ? OFFSET ?";
        var rows = db.query(sql, (rs, n) -> mapShift(rs), values.toArray());
        return new CoreQueries.Page<>(rows, page, size, total);
    }

    public ShiftView current() {
        return queryShift("AND s.closed_at IS NULL")
                .orElseThrow(() -> new ResourceNotFoundException("No active open shift"));
    }

    public ShiftView detail(UUID id) {
        return queryShift("AND s.id = ?", id)
                .orElseThrow(() -> new ResourceNotFoundException("Shift not found"));
    }

    public ShiftSummary summary(UUID shiftId) {
        ShiftView shift = detail(shiftId);
        return computeSummary(shift);
    }

    @Transactional
    public ShiftView open(UUID actor, OpenInput input) {
        var tpl = db.query("SELECT id, active FROM shift_templates WHERE id = ? FOR SHARE",
                (rs, n) -> rs.getBoolean("active"), input.templateId());
        if (tpl.isEmpty()) throw new ResourceNotFoundException("Shift template not found");
        if (!tpl.getFirst()) throw new BusinessException("Shift template is inactive");
        if (queries.exists("SELECT 1 FROM shifts WHERE closed_at IS NULL")) {
            throw new ConflictException("An active shift is already open");
        }
        Instant now = Instant.now();
        LocalDate businessDate = now.atZone(CLUB_ZONE).toLocalDate();
        long seq = db.queryForObject("SELECT nextval('shift_number_seq')", Long.class);
        String code = "SHIFT-" + businessDate.format(CODE_DATE) + "-" + String.format("%03d", seq);
        String cleanNotes = input.notes() == null ? null : input.notes().strip();
        UUID id = db.queryForObject("""
                INSERT INTO shifts(code, template_id, cashier_id, business_date, opened_at, opening_cash, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, code, input.templateId(), actor, businessDate, Timestamp.from(now), input.openingCash(), cleanNotes);
        audit.record("SHIFT_OPENED", actor, id.toString(), true);
        return detail(id);
    }

    @Transactional
    public ShiftView close(UUID actor, UUID shiftId, CloseInput input) {
        var locked = db.query("""
                SELECT id, opening_cash, closed_at, version FROM shifts WHERE id = ? FOR UPDATE
                """, (rs, n) -> new Object[]{rs.getLong("opening_cash"), rs.getTimestamp("closed_at"), rs.getLong("version")}, shiftId);
        if (locked.isEmpty()) throw new ResourceNotFoundException("Shift not found");
        Object[] row = locked.getFirst();
        if (row[1] != null) throw new ConflictException("Shift is already closed");
        if (queries.exists("SELECT 1 FROM orders WHERE shift_id = ? AND status = 'PENDING_PAYMENT'", shiftId)) {
            throw new ConflictException("Cannot close shift while orders are pending payment");
        }
        long openingCash = (Long) row[0];
        long version = (Long) row[2];
        ShiftSummary stats = computeSummary(detail(shiftId));
        String handover = (input.handoverNotes() == null || input.handoverNotes().isBlank())
                ? null : input.handoverNotes().strip();
        db.update("""
                INSERT INTO cash_reconciliations(shift_id, expected_cash_sales, expected_bank_sales, counted_cash, handover_notes)
                VALUES (?, ?, ?, ?, ?)
                """, shiftId, stats.expectedCashSales(), stats.expectedBankSales(), input.countedCash(), handover);
        int updated = db.update("""
                UPDATE shifts SET closed_at = clock_timestamp(), closed_by = ?, version = version + 1
                WHERE id = ? AND closed_at IS NULL AND version = ?
                """, actor, shiftId, version);
        if (updated == 0) throw new ConflictException("Shift state changed concurrently");
        audit.record("SHIFT_CLOSED", actor, shiftId.toString(), true);
        audit.record("CASH_RECONCILED", actor, shiftId.toString(), true);
        return detail(shiftId);
    }

    /** Computes actual cash and bank sales from confirmed PAID/COMPLETED orders in PostgreSQL. */
    private ShiftSummary computeSummary(ShiftView shift) {
        return db.queryForObject("""
                SELECT
                    COALESCE(SUM(o.total) FILTER (WHERE o.status IN ('PAID', 'COMPLETED') AND p.method = 'CASH' AND p.status = 'CONFIRMED'), 0) AS cash_sales,
                    COALESCE(SUM(o.total) FILTER (WHERE o.status IN ('PAID', 'COMPLETED') AND p.method = 'BANK_TRANSFER' AND p.status = 'CONFIRMED'), 0) AS bank_sales,
                    COUNT(*) FILTER (WHERE o.status IN ('PAID', 'COMPLETED')) AS completed_cnt,
                    COUNT(*) FILTER (WHERE o.status = 'CANCELLED') AS cancelled_cnt,
                    COUNT(*) FILTER (WHERE o.status = 'PENDING_PAYMENT') AS pending_cnt
                FROM orders o
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE o.shift_id = ?
                """, (rs, n) -> {
            long cashSales = rs.getLong("cash_sales");
            long bankSales = rs.getLong("bank_sales");
            long expectedDrawer = shift.openingCash() + cashSales;
            return new ShiftSummary(shift.id(), shift.openingCash(), cashSales, bankSales,
                    cashSales + bankSales, expectedDrawer,
                    rs.getLong("completed_cnt"), rs.getLong("cancelled_cnt"), rs.getLong("pending_cnt"),
                    shift.reconciliation());
        }, shift.id());
    }

    private Optional<ShiftView> queryShift(String extraWhere, Object... args) {
        String sql = """
                SELECT s.id, s.code, s.template_id, t.name AS template_name, s.cashier_id, u.full_name AS cashier_name,
                       s.business_date, s.opened_at, s.closed_at, s.closed_by, cu.full_name AS closed_by_name,
                       s.opening_cash, s.notes,
                       r.expected_cash_sales, r.expected_bank_sales, r.counted_cash, r.handover_notes, r.created_at AS reconciled_at
                """ + SHIFT_BASE + " " + extraWhere;
        return db.query(sql, (rs, n) -> mapShift(rs), args).stream().findFirst();
    }

    private static ShiftView mapShift(java.sql.ResultSet rs) throws java.sql.SQLException {
        long openingCash = rs.getLong("opening_cash");
        OffsetDateTime openedAt = rs.getObject("opened_at", OffsetDateTime.class);
        OffsetDateTime closedAt = rs.getObject("closed_at", OffsetDateTime.class);
        ReconciliationView recon = null;
        if (rs.getObject("counted_cash") != null) {
            long expCash = rs.getLong("expected_cash_sales");
            long expBank = rs.getLong("expected_bank_sales");
            long counted = rs.getLong("counted_cash");
            long expectedDrawer = openingCash + expCash;
            recon = new ReconciliationView(openingCash, expCash, expBank, expCash + expBank,
                    expectedDrawer, counted, counted - expectedDrawer,
                    rs.getString("handover_notes"), rs.getObject("reconciled_at", OffsetDateTime.class));
        }
        return new ShiftView(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getObject("template_id", UUID.class),
                rs.getString("template_name"),
                rs.getObject("cashier_id", UUID.class),
                rs.getString("cashier_name"),
                rs.getObject("business_date", LocalDate.class),
                closedAt == null ? "OPEN" : "CLOSED",
                openedAt,
                closedAt,
                rs.getObject("closed_by", UUID.class),
                rs.getString("closed_by_name"),
                openingCash,
                rs.getString("notes"),
                recon);
    }
}
