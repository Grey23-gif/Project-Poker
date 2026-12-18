package com.pokercafe.report;

import com.pokercafe.common.BusinessException;
import com.pokercafe.common.CoreQueries;
import com.pokercafe.point.PointService;
import com.pokercafe.report.ReportModels.*;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class ClubActivityReportService {
    private final JdbcTemplate db;
    private final Clock clock;

    public ClubActivityReportService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    public TournamentReport tournamentReport(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, String status) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        String cleanStatus = validateTourStatus(status);
        String orderClause = resolveTourSort(sort);

        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        String statusSql = CoreQueries.filter(args, "ts.status = ?", cleanStatus);

        String summarySql = """
                SELECT COUNT(*) FILTER (WHERE ts.reset_from_id IS NULL)::bigint AS total_sessions,
                       COUNT(*) FILTER (WHERE ts.reset_from_id IS NULL AND ts.status IN ('FINISHED', 'COMPLETED'))::bigint AS completed_sessions,
                       COUNT(*) FILTER (WHERE ts.reset_from_id IS NULL AND ts.status IN ('CREATED', 'PAUSED', 'RUNNING'))::bigint AS active_sessions,
                       COUNT(*) FILTER (WHERE ts.reset_from_id IS NULL AND ts.status = 'CANCELLED')::bigint AS cancelled_sessions,
                       COUNT(*) FILTER (WHERE ts.reset_from_id IS NOT NULL)::bigint AS reset_history_sessions,
                       COALESCE(SUM(ts.entries) FILTER (WHERE ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'), 0)::bigint AS total_entries,
                       COALESCE(SUM(ts.unique_players) FILTER (WHERE ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'), 0)::bigint AS unique_player_entries,
                       COALESCE((
                           SELECT COUNT(*)
                           FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                           JOIN tournament_sessions ts2 ON ts2.id = tp.session_id
                           WHERE ts2.created_at >= ? AND ts2.created_at < ?
                             AND ts2.reset_from_id IS NULL
                             AND ts2.status <> 'CANCELLED'
                             AND tp.entry_type = 'RE_ENTRY'
                             %s
                       ), 0)::bigint AS re_entry_count,
                       COALESCE((
                           SELECT SUM(pri.amount)
                           FROM point_requests pr
                           JOIN point_request_items pri ON pri.request_id = pr.id
                           JOIN tournament_sessions ts3 ON ts3.id = pr.session_id
                           WHERE ts3.created_at >= ? AND ts3.created_at < ?
                             AND ts3.reset_from_id IS NULL
                             AND pr.kind = 'TOUR_REWARD'
                             AND pr.status IN ('PENDING', 'APPROVED')
                             %s
                       ), 0.00) AS total_proposed_points,
                       COALESCE((
                           SELECT SUM(pri.amount)
                           FROM point_requests pr
                           JOIN point_request_items pri ON pri.request_id = pr.id
                           JOIN tournament_sessions ts4 ON ts4.id = pr.session_id
                           WHERE ts4.created_at >= ? AND ts4.created_at < ?
                             AND ts4.reset_from_id IS NULL
                             AND pr.kind = 'TOUR_REWARD'
                             AND pr.status = 'APPROVED'
                             %s
                       ), 0.00) AS total_approved_points
                FROM tournament_sessions ts
                WHERE ts.created_at >= ? AND ts.created_at < ?
                  %s
                """.formatted(
                cleanStatus == null ? "" : "AND ts2.status = ?",
                cleanStatus == null ? "" : "AND ts3.status = ?",
                cleanStatus == null ? "" : "AND ts4.status = ?",
                statusSql);

        var sumArgs = new ArrayList<Object>();
        sumArgs.add(w.fromTs());
        sumArgs.add(w.toTs());
        if (cleanStatus != null) sumArgs.add(cleanStatus);
        sumArgs.add(w.fromTs());
        sumArgs.add(w.toTs());
        if (cleanStatus != null) sumArgs.add(cleanStatus);
        sumArgs.add(w.fromTs());
        sumArgs.add(w.toTs());
        if (cleanStatus != null) sumArgs.add(cleanStatus);
        sumArgs.addAll(args);

        TournamentReportSummary summary = db.queryForObject(summarySql, (rs, n) -> new TournamentReportSummary(
                rs.getLong("total_sessions"), rs.getLong("completed_sessions"),
                rs.getLong("active_sessions"), rs.getLong("cancelled_sessions"),
                rs.getLong("reset_history_sessions"), rs.getLong("total_entries"),
                rs.getLong("unique_player_entries"), rs.getLong("re_entry_count"),
                rs.getBigDecimal("total_proposed_points"), rs.getBigDecimal("total_approved_points")),
                sumArgs.toArray());

        String filterWhere = "ts.reset_from_id IS NULL AND ts.created_at >= ? AND ts.created_at < ?" + statusSql;
        long total = db.queryForObject("SELECT COUNT(*) FROM tournament_sessions ts WHERE " + filterWhere,
                Long.class, args.toArray());
        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);

        String listSql = """
                SELECT ts.id AS session_id,
                       ts.code,
                       ts.name,
                       ts.status,
                       ts.created_at,
                       ts.started_at,
                       ts.ended_at,
                       ts.archived_at,
                       ts.entries,
                       ts.unique_players,
                       (SELECT COUNT(*) FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                        WHERE tp.session_id = ts.id AND tp.entry_type = 'RE_ENTRY')::int AS re_entries,
                       ts.remaining,
                       (ts.entries::bigint * COALESCE((ts.template_snapshot->'structure'->>'startingChips')::bigint, 0) + ts.issued_chips) AS total_stack,
                       COALESCE((ts.final_results->>'totalPrizePoints')::numeric, 0.00) AS snapshot_total_prize_points,
                       COALESCE((
                           SELECT SUM(pri.amount)
                           FROM point_requests pr
                           JOIN point_request_items pri ON pri.request_id = pr.id
                           WHERE pr.session_id = ts.id AND pr.kind = 'TOUR_REWARD' AND pr.status = 'APPROVED'
                       ), 0.00) AS approved_reward_points,
                       (
                           SELECT pr.status FROM point_requests pr
                           WHERE pr.session_id = ts.id AND pr.kind = 'TOUR_REWARD'
                           ORDER BY pr.created_at DESC LIMIT 1
                       ) AS reward_status
                FROM tournament_sessions ts
                WHERE %s
                ORDER BY %s, ts.id ASC
                LIMIT ? OFFSET ?
                """.formatted(filterWhere, orderClause);

        List<TournamentReportSessionRow> rows = db.query(listSql,
                new org.springframework.jdbc.core.DataClassRowMapper<>(TournamentReportSessionRow.class),
                pageArgs.toArray());

        return new TournamentReport(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                summary, new CoreQueries.Page<>(rows, page, size, total));
    }

    public CoreQueries.Page<TournamentParticipantReportRow> tournamentParticipantsReport(
            int page, int size, String sort, LocalDate fromDate, LocalDate toDate, String q) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        String orderClause = resolveParticipantReportSort(sort);
        var args = new ArrayList<Object>();
        args.add(w.fromTs());
        args.add(w.toTs());
        args.add(w.fromTs());
        args.add(w.toTs());
        String qFilter = CoreQueries.filter(args, "strpos(lower(u.full_name||' '||u.id::text), lower(?)) > 0", q);

        String cte = """
                WITH period_entries AS (
                    SELECT tp.player_id,
                           COUNT(DISTINCT tp.session_id)::bigint AS tournaments_played,
                           COUNT(tp.id)::bigint AS total_entries,
                           COUNT(tp.id) FILTER (WHERE tp.entry_type = 'BUY_IN')::bigint AS buy_ins,
                           COUNT(tp.id) FILTER (WHERE tp.entry_type = 'RE_ENTRY')::bigint AS re_entries
                    FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                    JOIN tournament_sessions ts ON ts.id = tp.session_id
                    WHERE ts.created_at >= ? AND ts.created_at < ?
                      AND ts.reset_from_id IS NULL
                      AND ts.status <> 'CANCELLED'
                    GROUP BY tp.player_id
                ),
                period_rewards AS (
                    SELECT pri.player_id,
                           COUNT(DISTINCT pri.id) FILTER (WHERE pri.top_rank = 1)::bigint AS wins,
                           COALESCE(SUM(pri.amount), 0.00) AS approved_points
                    FROM point_request_items pri
                    JOIN point_requests pr ON pr.id = pri.request_id
                    JOIN tournament_sessions ts ON ts.id = pr.session_id
                    WHERE ts.created_at >= ? AND ts.created_at < ?
                      AND ts.reset_from_id IS NULL
                      AND pr.kind = 'TOUR_REWARD'
                      AND pr.status = 'APPROVED'
                    GROUP BY pri.player_id
                )
                """;

        long total = db.queryForObject(cte + """
                SELECT COUNT(*)
                FROM period_entries pe
                JOIN users u ON u.id = pe.player_id
                WHERE u.role_code = 'PLAYER' %s
                """.formatted(qFilter), Long.class, args.toArray());

        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<TournamentParticipantReportRow> rows = db.query(cte + """
                SELECT u.id AS player_id,
                       u.id::text AS member_code,
                       u.full_name,
                       pe.tournaments_played,
                       pe.total_entries,
                       pe.buy_ins,
                       pe.re_entries,
                       COALESCE(pr.wins, 0)::bigint AS wins,
                       COALESCE(pr.approved_points, 0.00) AS total_approved_reward_points
                FROM period_entries pe
                JOIN users u ON u.id = pe.player_id
                LEFT JOIN period_rewards pr ON pr.player_id = pe.player_id
                WHERE u.role_code = 'PLAYER' %s
                ORDER BY %s, u.id ASC
                LIMIT ? OFFSET ?
                """.formatted(qFilter, orderClause),
                new org.springframework.jdbc.core.DataClassRowMapper<>(TournamentParticipantReportRow.class),
                pageArgs.toArray());

        return new CoreQueries.Page<>(rows, page, size, total);
    }

    public PlayerReport playerReport(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, String tier, String q) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        if (tier != null && !tier.isBlank() && !Set.of("BRONZE", "SILVER", "GOLD", "PLATINUM", "DIAMOND").contains(tier.strip())) {
            throw new BusinessException("Invalid player tier filter");
        }
        String orderClause = resolvePlayerSort(sort);

        long[] counts = db.queryForObject("""
                SELECT COUNT(*)::bigint AS total_members,
                       COUNT(*) FILTER (WHERE u.active AND p.active)::bigint AS active_members,
                       COUNT(*) FILTER (WHERE NOT (u.active AND p.active))::bigint AS inactive_members,
                       COUNT(*) FILTER (WHERE u.created_at >= ? AND u.created_at < ?)::bigint AS new_members,
                       COALESCE((
                           SELECT COUNT(DISTINCT tp.player_id)
                           FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                           JOIN tournament_sessions ts ON ts.id = tp.session_id
                           WHERE ts.created_at >= ? AND ts.created_at < ?
                             AND ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'
                       ), 0)::bigint AS participated_members
                FROM users u
                JOIN player_profiles p ON p.user_id = u.id
                WHERE u.role_code = 'PLAYER'
                """, (rs, n) -> new long[]{
                rs.getLong("total_members"), rs.getLong("active_members"),
                rs.getLong("inactive_members"), rs.getLong("new_members"),
                rs.getLong("participated_members")},
                w.fromTs(), w.toTs(), w.fromTs(), w.toTs());

        List<TierBreakdownRow> tierBreakdown = db.query("""
                WITH t AS (
                    SELECT CASE
                               WHEN p.balance >= 15000 THEN 'DIAMOND'
                               WHEN p.balance >= 10000 THEN 'PLATINUM'
                               WHEN p.balance >= 6000 THEN 'GOLD'
                               WHEN p.balance >= 3000 THEN 'SILVER'
                               ELSE 'BRONZE'
                           END AS tier
                    FROM player_profiles p
                    JOIN users u ON u.id = p.user_id
                    WHERE u.role_code = 'PLAYER' AND u.active AND p.active
                )
                SELECT tier, COUNT(*)::bigint AS member_count
                FROM t
                GROUP BY tier
                ORDER BY CASE tier WHEN 'DIAMOND' THEN 1 WHEN 'PLATINUM' THEN 2 WHEN 'GOLD' THEN 3 WHEN 'SILVER' THEN 4 ELSE 5 END
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(TierBreakdownRow.class));

        var args = new ArrayList<Object>();
        String tierFilter = CoreQueries.filter(args, """
                (CASE WHEN p.balance >= 15000 THEN 'DIAMOND'
                      WHEN p.balance >= 10000 THEN 'PLATINUM'
                      WHEN p.balance >= 6000 THEN 'GOLD'
                      WHEN p.balance >= 3000 THEN 'SILVER'
                      ELSE 'BRONZE' END) = ?
                """, tier);
        String qFilter = CoreQueries.filter(args, "strpos(lower(u.full_name||' '||u.id::text), lower(?)) > 0", q);

        long total = db.queryForObject("""
                SELECT COUNT(*)
                FROM users u
                JOIN player_profiles p ON p.user_id = u.id
                WHERE u.role_code = 'PLAYER' %s %s
                """.formatted(tierFilter, qFilter), Long.class, args.toArray());

        var pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<PlayerReportMemberRow> rows = db.query("""
                SELECT u.id AS player_id,
                       u.id::text AS member_code,
                       u.full_name,
                       (u.active AND p.active) AS active,
                       p.balance,
                       COALESCE((
                           SELECT COUNT(DISTINCT tp.session_id)
                           FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                           JOIN tournament_sessions ts ON ts.id = tp.session_id
                           WHERE tp.player_id = u.id AND ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'
                       ), 0)::bigint AS tournaments_played,
                       COALESCE((
                           SELECT COUNT(tp.id)
                           FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                           JOIN tournament_sessions ts ON ts.id = tp.session_id
                           WHERE tp.player_id = u.id AND ts.reset_from_id IS NULL AND ts.status <> 'CANCELLED'
                       ), 0)::bigint AS total_entries,
                       COALESCE((
                           SELECT COUNT(DISTINCT pri.id)
                           FROM point_request_items pri
                           JOIN point_requests pr ON pr.id = pri.request_id
                           WHERE pri.player_id = u.id AND pr.kind = 'TOUR_REWARD' AND pr.status = 'APPROVED' AND pri.top_rank = 1
                       ), 0)::bigint AS wins,
                       u.created_at AS joined_at
                FROM users u
                JOIN player_profiles p ON p.user_id = u.id
                WHERE u.role_code = 'PLAYER' %s %s
                ORDER BY %s, u.id ASC
                LIMIT ? OFFSET ?
                """.formatted(tierFilter, qFilter, orderClause),
                (rs, n) -> {
                    BigDecimal bal = rs.getBigDecimal("balance");
                    return new PlayerReportMemberRow(
                            rs.getObject("player_id", UUID.class),
                            rs.getString("member_code"),
                            rs.getString("full_name"),
                            rs.getBoolean("active"),
                            PointService.tierForBalance(bal),
                            bal,
                            rs.getLong("tournaments_played"),
                            rs.getLong("total_entries"),
                            rs.getLong("wins"),
                            rs.getObject("joined_at", OffsetDateTime.class));
                }, pageArgs.toArray());

        return new PlayerReport(w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                counts[0], counts[1], counts[2], counts[3], counts[4], tierBreakdown,
                new CoreQueries.Page<>(rows, page, size, total));
    }

    public PointReport pointReport(int page, int size, String sort,
            LocalDate fromDate, LocalDate toDate, String kind, UUID playerId) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid page or size");
        }
        DateWindow w = ReportQuerySupport.resolveWindow(clock, fromDate, toDate, 30);
        String cleanKind = validatePointKind(kind);
        String orderClause = resolvePointSort(sort);

        var txArgs = new ArrayList<Object>();
        txArgs.add(w.fromTs());
        txArgs.add(w.toTs());
        String txFilter = CoreQueries.filter(txArgs, "pr.kind = ?", cleanKind);
        if (playerId != null) {
            txArgs.add(playerId);
            txFilter += " AND pri.player_id = ?";
        }

        var reqArgs = new ArrayList<Object>();
        reqArgs.add(w.fromTs());
        reqArgs.add(w.toTs());
        String reqFilter = CoreQueries.filter(reqArgs, "pr.kind = ?", cleanKind);

        var txStats = db.queryForObject("""
                SELECT COALESCE(SUM(pri.amount) FILTER (WHERE pri.amount > 0), 0.00) AS total_credited,
                       COALESCE(SUM(ABS(pri.amount)) FILTER (WHERE pri.amount < 0), 0.00) AS total_deducted,
                       COALESCE(SUM(pri.amount), 0.00) AS net_change,
                       COUNT(pt.request_item_id)::bigint AS approved_tx_count,
                       COALESCE(SUM(pri.amount) FILTER (WHERE pr.kind = 'TOUR_REWARD'), 0.00) AS tour_rewards,
                       COALESCE(SUM(pri.amount) FILTER (WHERE pr.kind IN ('MANUAL_BONUS', 'EVENT', 'PENALTY')), 0.00) AS manual_net
                FROM point_transactions pt
                JOIN point_request_items pri ON pri.id = pt.request_item_id
                JOIN point_requests pr ON pr.id = pri.request_id
                WHERE pt.created_at >= ? AND pt.created_at < ?
                  %s
                """.formatted(txFilter),
                (rs, n) -> new Object[]{
                        rs.getBigDecimal("total_credited"), rs.getBigDecimal("total_deducted"),
                        rs.getBigDecimal("net_change"), rs.getLong("approved_tx_count"),
                        rs.getBigDecimal("tour_rewards"), rs.getBigDecimal("manual_net")},
                txArgs.toArray());

        long[] reqCounts = db.queryForObject("""
                SELECT COUNT(*) FILTER (WHERE pr.status = 'PENDING')::bigint AS pend_cnt,
                       COUNT(*) FILTER (WHERE pr.status = 'APPROVED')::bigint AS app_cnt,
                       COUNT(*) FILTER (WHERE pr.status = 'REJECTED')::bigint AS rej_cnt
                FROM point_requests pr
                WHERE pr.created_at >= ? AND pr.created_at < ?
                  %s
                """.formatted(reqFilter),
                (rs, n) -> new long[]{rs.getLong("pend_cnt"), rs.getLong("app_cnt"), rs.getLong("rej_cnt")},
                reqArgs.toArray());

        var recon = db.queryForObject("""
                SELECT COALESCE((SELECT SUM(balance) FROM player_profiles), 0.00) AS sum_balance,
                       COALESCE((
                           SELECT SUM(pri.amount)
                           FROM point_transactions pt
                           JOIN point_request_items pri ON pri.id = pt.request_item_id
                       ), 0.00) AS sum_ledger
                """, (rs, n) -> new BigDecimal[]{rs.getBigDecimal("sum_balance"), rs.getBigDecimal("sum_ledger")});

        BigDecimal sumBalance = recon[0];
        BigDecimal sumLedger = recon[1];
        PointReportSummary summary = new PointReportSummary(
                w.fromDate(), w.toDate(), ReportQuerySupport.CLUB_ZONE_ID,
                (BigDecimal) txStats[0], (BigDecimal) txStats[1], (BigDecimal) txStats[2],
                (Long) txStats[3], reqCounts[0], reqCounts[1], reqCounts[2],
                (BigDecimal) txStats[4], (BigDecimal) txStats[5],
                sumBalance, sumLedger.subtract(sumBalance));

        long totalRows = (Long) txStats[3];
        var pageArgs = new ArrayList<>(txArgs);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<PointReportRow> rows = db.query("""
                SELECT pt.request_item_id, pr.code AS request_code, pr.kind, pr.reason,
                       pr.session_id, pri.player_id, pri.player_id::text AS member_code, u.full_name,
                       pri.top_rank, pri.amount, pt.balance_after,
                       pr.reviewer_id, rev.full_name AS reviewer_name, pt.created_at
                FROM point_transactions pt
                JOIN point_request_items pri ON pri.id = pt.request_item_id
                JOIN point_requests pr ON pr.id = pri.request_id
                JOIN users u ON u.id = pri.player_id
                LEFT JOIN users rev ON rev.id = pr.reviewer_id
                WHERE pt.created_at >= ? AND pt.created_at < ?
                  %s
                ORDER BY %s, pt.request_item_id ASC
                LIMIT ? OFFSET ?
                """.formatted(txFilter, orderClause),
                new org.springframework.jdbc.core.DataClassRowMapper<>(PointReportRow.class),
                pageArgs.toArray());

        return new PointReport(summary, new CoreQueries.Page<>(rows, page, size, totalRows));
    }

    private static String validateTourStatus(String status) {
        if (status == null || status.isBlank()) return null;
        String upper = status.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("CREATED", "PAUSED", "RUNNING", "FINISHED", "COMPLETED", "CANCELLED").contains(upper)) {
            throw new BusinessException("Invalid tournament status filter");
        }
        return upper;
    }

    private static String validatePointKind(String kind) {
        if (kind == null || kind.isBlank()) return null;
        String upper = kind.strip().toUpperCase(Locale.ROOT);
        if (!Set.of("TOUR_REWARD", "MANUAL_BONUS", "EVENT", "PENALTY").contains(upper)) {
            throw new BusinessException("Invalid point request kind filter");
        }
        return upper;
    }

    private static String resolveTourSort(String sort) {
        Map<String, String> allowed = Map.of(
                "createdAt", "ts.created_at",
                "entries", "ts.entries",
                "uniquePlayers", "ts.unique_players",
                "status", "ts.status",
                "code", "ts.code");
        return parseSort(sort, allowed);
    }

    private static String resolveParticipantReportSort(String sort) {
        Map<String, String> allowed = Map.of(
                "totalEntries", "pe.total_entries",
                "tournamentsPlayed", "pe.tournaments_played",
                "wins", "COALESCE(pr.wins, 0)",
                "approvedPoints", "COALESCE(pr.approved_points, 0)",
                "fullName", "u.full_name");
        return parseSort(sort, allowed);
    }

    private static String resolvePlayerSort(String sort) {
        Map<String, String> allowed = Map.of(
                "balance", "p.balance",
                "fullName", "u.full_name",
                "joinedAt", "u.created_at");
        return parseSort(sort, allowed);
    }

    private static String resolvePointSort(String sort) {
        Map<String, String> allowed = Map.of(
                "createdAt", "pt.created_at",
                "amount", "pri.amount",
                "balanceAfter", "pt.balance_after");
        return parseSort(sort, allowed);
    }

    private static String parseSort(String sort, Map<String, String> allowed) {
        String[] parts = sort.split(",", -1);
        String col = allowed.get(parts[0]);
        if (col == null || parts.length > 2 || (parts.length == 2 && !Set.of("asc", "desc").contains(parts[1]))) {
            throw new BusinessException("Invalid sort field");
        }
        String dir = parts.length == 2 ? parts[1] : "desc";
        return col + " " + dir;
    }
}
