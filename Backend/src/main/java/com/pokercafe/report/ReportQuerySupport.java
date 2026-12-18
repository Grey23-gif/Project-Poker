package com.pokercafe.report;

import com.pokercafe.common.BusinessException;
import com.pokercafe.report.ReportModels.PeriodComparison;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.*;
import java.util.Set;

public final class ReportQuerySupport {
    public static final ZoneId CLUB_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final String CLUB_ZONE_ID = "Asia/Ho_Chi_Minh";
    public static final int MAX_RANGE_DAYS = 366;
    public static final int MAX_EXPORT_ROWS = 10_000;
    public static final int DEFAULT_LOW_STOCK_THRESHOLD = 10;

    /** Single authoritative revenue predicate shared across Dashboard, Revenue, Payment, Shift, Product reports. */
    public static final String AUTHORITATIVE_REVENUE_CONDITION =
            "o.status IN ('PAID', 'COMPLETED') AND p.status = 'CONFIRMED'";

    /** Effective payment timestamp: uses confirmed payment time, with paid_at/created_at fallback for pre-V9 COMPLETED rows. */
    public static final String EFFECTIVE_PAID_AT =
            "COALESCE(p.confirmed_at, o.paid_at, p.created_at, o.created_at)";

    private ReportQuerySupport() {}

    public record DateWindow(LocalDate fromDate, LocalDate toDate, Timestamp fromTs, Timestamp toTs) {
        public long dayCount() {
            return java.time.temporal.ChronoUnit.DAYS.between(fromDate, toDate) + 1;
        }
    }

    public static DateWindow resolveWindow(Clock clock, LocalDate fromDate, LocalDate toDate, int defaultDays) {
        LocalDate today = clock.instant().atZone(CLUB_ZONE).toLocalDate();
        LocalDate resolvedTo = toDate != null ? toDate : today;
        LocalDate resolvedFrom = fromDate != null ? fromDate : resolvedTo.minusDays(defaultDays - 1L);
        if (resolvedFrom.isAfter(resolvedTo)) {
            throw new BusinessException("fromDate must not be after toDate");
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(resolvedFrom, resolvedTo) + 1;
        if (days > MAX_RANGE_DAYS) {
            throw new BusinessException("Date range exceeds maximum limit of " + MAX_RANGE_DAYS + " days");
        }
        Instant start = resolvedFrom.atStartOfDay(CLUB_ZONE).toInstant();
        Instant endExclusive = resolvedTo.plusDays(1).atStartOfDay(CLUB_ZONE).toInstant();
        return new DateWindow(resolvedFrom, resolvedTo, Timestamp.from(start), Timestamp.from(endExclusive));
    }

    public static DateWindow previousWindow(DateWindow current) {
        long days = current.dayCount();
        LocalDate prevTo = current.fromDate().minusDays(1);
        LocalDate prevFrom = prevTo.minusDays(days - 1);
        Instant start = prevFrom.atStartOfDay(CLUB_ZONE).toInstant();
        Instant endExclusive = prevTo.plusDays(1).atStartOfDay(CLUB_ZONE).toInstant();
        return new DateWindow(prevFrom, prevTo, Timestamp.from(start), Timestamp.from(endExclusive));
    }

    public static String validateGroupBy(String groupBy) {
        if (groupBy == null || groupBy.isBlank()) {
            return "DAY";
        }
        String upper = groupBy.strip().toUpperCase();
        if (!Set.of("DAY", "WEEK", "MONTH").contains(upper)) {
            throw new BusinessException("Invalid groupBy; allowed: DAY, WEEK, MONTH");
        }
        return upper;
    }

    public static String validatePaymentMethodFilter(String method) {
        if (method == null || method.isBlank()) {
            return null;
        }
        String upper = method.strip().toUpperCase();
        if (!Set.of("CASH", "BANK_TRANSFER").contains(upper)) {
            throw new BusinessException("Invalid paymentMethod; allowed: CASH, BANK_TRANSFER");
        }
        return upper;
    }

    public static int validateLowStockThreshold(Integer threshold) {
        int val = threshold == null ? DEFAULT_LOW_STOCK_THRESHOLD : threshold;
        if (val < 1 || val > 10_000) {
            throw new BusinessException("lowStockThreshold must be between 1 and 10000");
        }
        return val;
    }

    public static BigDecimal sharePercent(long part, long total) {
        if (total <= 0 || part <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(part)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    public static BigDecimal averageOrderValue(long netRevenue, long paidOrderCount) {
        if (paidOrderCount <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(netRevenue)
                .divide(BigDecimal.valueOf(paidOrderCount), 2, RoundingMode.HALF_UP);
    }

    public static PeriodComparison comparePeriods(DateWindow previousWindow, long currentRevenue,
            long previousRevenue, long previousCount) {
        long delta = currentRevenue - previousRevenue;
        BigDecimal pct;
        String status;
        if (previousRevenue == 0L) {
            if (currentRevenue == 0L) {
                pct = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                status = "NO_CHANGE";
            } else {
                pct = null;
                status = "NEW_ACTIVITY";
            }
        } else {
            pct = BigDecimal.valueOf(delta)
                    .multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(previousRevenue), 2, RoundingMode.HALF_UP);
            status = delta > 0 ? "UP" : (delta < 0 ? "DOWN" : "FLAT");
        }
        return new PeriodComparison(previousWindow.fromDate(), previousWindow.toDate(),
                previousRevenue, previousCount, delta, pct, status);
    }

    /**
     * Authoritative order-level discount allocation CTE matching exact order.total per order via largest remainder (+1 VND).
     * Expects CTE `eligible_orders` filtered cleanly before item joining to prevent duplicate multiplication.
     */
    public static final String ALLOCATED_ITEMS_SUBQUERY = """
            allocated_items AS (
                SELECT oi.id AS order_item_id,
                       oi.order_id,
                       oi.product_id,
                       oi.product_name,
                       oi.quantity,
                       (oi.unit_price::bigint * oi.quantity) AS gross_line,
                       eo.subtotal AS order_subtotal,
                       eo.total AS order_total,
                       CASE
                           WHEN eo.subtotal = 0 THEN 0::bigint
                           WHEN eo.total = eo.subtotal THEN (oi.unit_price::bigint * oi.quantity)
                           ELSE (((oi.unit_price::bigint * oi.quantity)::numeric * eo.total) / eo.subtotal)::bigint
                       END AS base_net,
                       CASE
                           WHEN eo.subtotal = 0 THEN 0::numeric
                           WHEN eo.total = eo.subtotal THEN 0::numeric
                           ELSE MOD((oi.unit_price::bigint * oi.quantity)::numeric * eo.total, eo.subtotal)
                       END AS rem_num,
                       oi.created_at AS item_created_at
                FROM eligible_orders eo
                JOIN order_items oi ON oi.order_id = eo.id
            ),
            remainder_pool AS (
                SELECT ai.*,
                       (ai.order_total - SUM(ai.base_net) OVER (PARTITION BY ai.order_id))::bigint AS order_leftover,
                       ROW_NUMBER() OVER (
                           PARTITION BY ai.order_id
                           ORDER BY ai.rem_num DESC, ai.item_created_at ASC, ai.order_item_id ASC
                       ) AS item_rn
                FROM allocated_items ai
            ),
            final_items AS (
                SELECT rp.order_item_id,
                       rp.order_id,
                       rp.product_id,
                       rp.product_name,
                       rp.quantity,
                       rp.gross_line,
                       (rp.base_net + CASE WHEN rp.item_rn <= rp.order_leftover THEN 1 ELSE 0 END) AS net_line
                FROM remainder_pool rp
            )
            """;
}
