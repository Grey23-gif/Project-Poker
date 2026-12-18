package com.pokercafe.report;

import com.pokercafe.point.PointModels.LeaderboardMeView;
import com.pokercafe.point.PointService;
import com.pokercafe.report.ReportModels.*;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import com.pokercafe.tournament.TournamentClockService;
import com.pokercafe.tournament.TournamentJson;
import com.pokercafe.tournament.TournamentModels.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class DashboardService {
    private final JdbcTemplate db;
    private final Clock clock;
    private final RevenueAndPaymentReportService revenueService;
    private final ProductAndInventoryReportService productInventoryService;
    private final ClubActivityReportService activityService;
    private final TournamentClockService clockService;
    private final TournamentJson tournamentJson;
    private final PointService pointService;

    public DashboardService(JdbcTemplate db, Clock clock,
            RevenueAndPaymentReportService revenueService,
            ProductAndInventoryReportService productInventoryService,
            ClubActivityReportService activityService,
            TournamentClockService clockService,
            TournamentJson tournamentJson,
            PointService pointService) {
        this.db = db;
        this.clock = clock;
        this.revenueService = revenueService;
        this.productInventoryService = productInventoryService;
        this.activityService = activityService;
        this.clockService = clockService;
        this.tournamentJson = tournamentJson;
        this.pointService = pointService;
    }

    public DashboardReport adminDashboard(Authentication auth, LocalDate fromDate, LocalDate toDate,
            Integer lowStockThreshold) {
        LocalDate today = clock.instant().atZone(ReportQuerySupport.CLUB_ZONE).toLocalDate();
        DateWindow periodWindow = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 7);
        int threshold = ReportQuerySupport.validateLowStockThreshold(lowStockThreshold);

        RevenueSummary todaySummary = revenueService.revenueSummary(today, today, null, null);
        RevenueSummary periodSummary = revenueService.revenueSummary(periodWindow.fromDate(), periodWindow.toDate(), null, null);
        RevenueTrendReport trendReport = revenueService.revenueTrend(
                periodWindow.fromDate(), periodWindow.toDate(), "DAY", null, null);
        PaymentReport paymentReport = revenueService.paymentReport(
                periodWindow.fromDate(), periodWindow.toDate(), null);
        List<ProductSalesRow> topProducts = productInventoryService.topSelling(
                periodWindow.fromDate(), periodWindow.toDate(), "revenue", 6, null);
        InventoryReportSummary invSummary = productInventoryService.inventoryReport(
                0, 1, "productName,asc", periodWindow.fromDate(), periodWindow.toDate(),
                null, null, null, threshold).summary();
        TournamentReportSummary tourSummary = activityService.tournamentReport(
                0, 1, "createdAt,desc", periodWindow.fromDate(), periodWindow.toDate(), null).summary();

        long[] memberCounts = db.queryForObject("""
                SELECT COUNT(*)::bigint AS total_members,
                       COUNT(*) FILTER (WHERE u.active AND p.active)::bigint AS active_members
                FROM users u
                JOIN player_profiles p ON p.user_id = u.id
                WHERE u.role_code = 'PLAYER'
                """, (rs, n) -> new long[]{rs.getLong("total_members"), rs.getLong("active_members")});

        long[] tableStats = db.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE active)::bigint AS active_tables,
                       COUNT(*)::bigint AS total_tables,
                       COALESCE(SUM(capacity) FILTER (WHERE active), 0)::bigint AS total_capacity,
                       (SELECT COUNT(*) FROM table_assignments ta
                        JOIN poker_tables pt ON pt.id = ta.table_id
                        WHERE ta.released_at IS NULL AND pt.active)::bigint AS occupied_seats
                FROM poker_tables
                """, (rs, n) -> new long[]{
                rs.getLong("active_tables"), rs.getLong("total_tables"),
                rs.getLong("total_capacity"), rs.getLong("occupied_seats")});

        BigDecimal tableUtil = ReportQuerySupport.sharePercent(tableStats[3], tableStats[2]);

        long pendingPointsCount = db.queryForObject(
                "SELECT COUNT(*)::bigint FROM point_requests WHERE status = 'PENDING'", Long.class);

        ActiveShiftSnapshot activeShift = loadActiveShift();
        RunningTournamentSnapshot runningTour = loadRunningTournament();
        List<MemberGrowthPoint> memberGrowth = loadMemberGrowth(periodWindow);

        boolean canViewOrders = hasAuthority(auth, "POS_ORDER") || hasAuthority(auth, "PAYMENT_VIEW")
                || hasAuthority(auth, "REPORT_VIEW");
        List<RecentPaidOrderSnapshot> recentOrders = canViewOrders ? loadRecentPaidOrders() : List.of();

        boolean canViewPoints = hasAuthority(auth, "POINT_VIEW");
        List<PendingPointRequestSnapshot> pendingPoints = canViewPoints ? loadPendingPointRequests() : List.of();

        return new DashboardReport(
                today, periodWindow.fromDate(), periodWindow.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                todaySummary.netRevenue(), todaySummary.paidOrderCount(), todaySummary.comparison(),
                periodSummary.netRevenue(), periodSummary.paidOrderCount(), periodSummary.averageOrderValue(),
                periodSummary.cashRevenue(), periodSummary.bankRevenue(),
                memberCounts[0], memberCounts[1],
                tourSummary.totalSessions(), tourSummary.activeSessions(), runningTour,
                tableStats[0], tableStats[1], tableStats[3], tableStats[2], tableUtil,
                invSummary.lowStockCount(), invSummary.outOfStockCount(), pendingPointsCount,
                activeShift, trendReport.series(), paymentReport.byMethod(), topProducts,
                tourSummary, memberGrowth, recentOrders, pendingPoints);
    }

    public PlayerDashboardReport playerDashboard(UUID playerId) {
        LeaderboardMeView lbMe = pointService.leaderboardMe(playerId);
        var entry = lbMe.me();
        BigDecimal winRate = entry.totalToursPlayed() > 0
                ? BigDecimal.valueOf(entry.toursWon()).multiply(BigDecimal.valueOf(100))
                        .divide(BigDecimal.valueOf(entry.totalToursPlayed()), 1, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);

        RunningTournamentSnapshot runningTour = loadRunningTournament();

        List<PlayerParticipationSnapshot> myTours = db.query("""
                SELECT * FROM (
                    SELECT DISTINCT ON (ts.id)
                           ts.id AS session_id, ts.code, ts.name, ts.status,
                           tp.current_chips, tp.eliminated_rank,
                           (tp.eliminated_at IS NOT NULL) AS eliminated,
                           ts.created_at AS joined_at
                    FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                    JOIN tournament_sessions ts ON ts.id = tp.session_id
                    WHERE tp.player_id = ? AND ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'
                    ORDER BY ts.id, tp.created_at DESC
                ) t
                ORDER BY joined_at DESC
                LIMIT 10
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(PlayerParticipationSnapshot.class),
                playerId);

        List<PlayerTransactionSnapshot> recentTx = db.query("""
                SELECT pt.request_item_id, pr.code AS request_code, pr.kind, pr.reason,
                       pri.amount, pt.balance_after, pt.created_at
                FROM point_transactions pt
                JOIN point_request_items pri ON pri.id = pt.request_item_id
                JOIN point_requests pr ON pr.id = pri.request_id
                WHERE pri.player_id = ?
                ORDER BY pt.created_at DESC, pt.request_item_id ASC
                LIMIT 10
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(PlayerTransactionSnapshot.class),
                playerId);

        return new PlayerDashboardReport(
                entry.playerId(), entry.memberCode(), entry.fullName(),
                entry.balance(), entry.tier(), entry.rank(), lbMe.totalRankedPlayers(),
                entry.toursWon(), entry.totalToursPlayed(), winRate,
                runningTour, myTours, recentTx);
    }

    private ActiveShiftSnapshot loadActiveShift() {
        return db.query("""
                SELECT s.id AS shift_id, s.code, st.name AS template_name, u.full_name AS cashier_name,
                       s.opened_at, s.opening_cash,
                       COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'CASH'), 0)::bigint AS cash_sales,
                       COALESCE(SUM(o.total) FILTER (WHERE %s AND p.method = 'BANK_TRANSFER'), 0)::bigint AS bank_sales,
                       COUNT(o.id) FILTER (WHERE %s)::bigint AS paid_order_count
                FROM shifts s
                JOIN shift_templates st ON st.id = s.template_id
                JOIN users u ON u.id = s.cashier_id
                LEFT JOIN orders o ON o.shift_id = s.id
                LEFT JOIN payments p ON p.order_id = o.id
                WHERE s.closed_at IS NULL
                GROUP BY s.id, s.code, st.name, u.full_name, s.opened_at, s.opening_cash
                LIMIT 1
                """.formatted(
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION),
                new org.springframework.jdbc.core.DataClassRowMapper<>(ActiveShiftSnapshot.class))
                .stream().findFirst().orElse(null);
    }

    private RunningTournamentSnapshot loadRunningTournament() {
        var rows = db.query("""
                SELECT id, code, name, status, entries, unique_players, remaining,
                       template_snapshot::text AS template_snapshot
                FROM tournament_sessions
                WHERE status = 'RUNNING' AND reset_from_id IS NULL
                ORDER BY started_at DESC NULLS LAST, created_at DESC
                LIMIT 1
                """, (rs, n) -> new Object[]{
                rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getString("status"), rs.getInt("entries"), rs.getInt("unique_players"),
                rs.getInt("remaining"), rs.getString("template_snapshot")});
        if (rows.isEmpty()) return null;
        Object[] r = rows.getFirst();
        UUID sessionId = (UUID) r[0];
        ClockView liveClock = clockService.getClock(sessionId);
        StageConfig stage = liveClock.currentStage();
        if (stage == null && r[7] != null) {
            TemplateConfig cfg = tournamentJson.read((String) r[7], TemplateConfig.class);
            if (cfg != null && cfg.structure() != null && !cfg.structure().stages().isEmpty()) {
                stage = cfg.structure().stages().getFirst();
            }
        }
        return new RunningTournamentSnapshot(
                sessionId, (String) r[1], (String) r[2], (String) r[3],
                (Integer) r[4], (Integer) r[5], (Integer) r[6],
                stage == null ? "Level 1" : stage.label(),
                stage == null ? null : stage.smallBlind(),
                stage == null ? null : stage.bigBlind());
    }

    private List<MemberGrowthPoint> loadMemberGrowth(DateWindow w) {
        return db.query("""
                WITH series AS (
                    SELECT gs::date AS bucket_date
                    FROM generate_series(?::date, ?::date, interval '1 day') gs
                ),
                agg AS (
                    SELECT date_trunc('day', u.created_at AT TIME ZONE '%s')::date AS bucket_date,
                           COUNT(u.id)::bigint AS cnt
                    FROM users u
                    WHERE u.role_code = 'PLAYER' AND u.created_at >= ? AND u.created_at < ?
                    GROUP BY 1
                )
                SELECT s.bucket_date, COALESCE(a.cnt, 0)::bigint AS new_members
                FROM series s
                LEFT JOIN agg a ON a.bucket_date = s.bucket_date
                ORDER BY s.bucket_date ASC
                """.formatted(ReportQuerySupport.CLUB_ZONE_ID),
                new org.springframework.jdbc.core.DataClassRowMapper<>(MemberGrowthPoint.class),
                w.fromDate(), w.toDate(), w.fromTs(), w.toTs());
    }

    private List<RecentPaidOrderSnapshot> loadRecentPaidOrders() {
        return db.query("""
                SELECT o.id AS order_id,
                       o.number AS order_number,
                       o.table_label,
                       o.customer_name,
                       o.total,
                       p.method AS payment_method,
                       o.status,
                       (%s) AS paid_at
                FROM orders o
                JOIN payments p ON p.order_id = o.id
                WHERE %s
                ORDER BY (%s) DESC, o.id DESC
                LIMIT 5
                """.formatted(
                ReportQuerySupport.EFFECTIVE_PAID_AT,
                ReportQuerySupport.AUTHORITATIVE_REVENUE_CONDITION,
                ReportQuerySupport.EFFECTIVE_PAID_AT),
                new org.springframework.jdbc.core.DataClassRowMapper<>(RecentPaidOrderSnapshot.class));
    }

    private List<PendingPointRequestSnapshot> loadPendingPointRequests() {
        return db.query("""
                SELECT r.id AS request_id, r.code, r.kind, r.reason,
                       u.full_name AS requester_name,
                       COALESCE((SELECT SUM(i.amount) FROM point_request_items i WHERE i.request_id = r.id), 0.00) AS total_amount,
                       (SELECT COUNT(*) FROM point_request_items i WHERE i.request_id = r.id)::int AS item_count,
                       r.created_at
                FROM point_requests r
                JOIN users u ON u.id = r.requester_id
                WHERE r.status = 'PENDING'
                ORDER BY r.created_at DESC, r.id DESC
                LIMIT 5
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(PendingPointRequestSnapshot.class));
    }

    private static boolean hasAuthority(Authentication auth, String authority) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> authority.equals(a.getAuthority()));
    }
}
