package com.pokercafe.point;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.point.PointModels.*;
import com.pokercafe.tournament.TournamentJson;
import com.pokercafe.tournament.TournamentModels.*;
import static com.pokercafe.common.CoreQueries.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PointService {
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyMMdd");

    private static final String REQUEST_SELECT = """
            SELECT r.id, r.code, r.kind, r.status, r.reason,
                   r.session_id, s.code AS session_code, s.name AS session_name,
                   r.requester_id, req.full_name AS requester_name,
                   r.reviewer_id, rev.full_name AS reviewer_name,
                   r.system_generated,
                   COALESCE((SELECT SUM(i.amount) FROM point_request_items i WHERE i.request_id = r.id), 0.00) AS total_amount,
                   (SELECT COUNT(*) FROM point_request_items i WHERE i.request_id = r.id)::int AS item_count,
                   r.created_at, r.reviewed_at
            """;
    private static final String REQUEST_FROM = """
            FROM point_requests r
            JOIN users req ON req.id = r.requester_id
            LEFT JOIN users rev ON rev.id = r.reviewer_id
            LEFT JOIN tournament_sessions s ON s.id = r.session_id
            WHERE true
            """;

    private static final String TX_SELECT = """
            SELECT pt.request_item_id, pr.id AS request_id, pr.code AS request_code, pr.kind,
                   pr.session_id, i.player_id, i.player_id::text AS member_code, u.full_name AS player_name,
                   i.top_rank, i.amount, pt.balance_after, pr.reason,
                   pr.reviewer_id, rev.full_name AS reviewer_name, pt.created_at
            """;
    private static final String TX_FROM = """
            FROM point_transactions pt
            JOIN point_request_items i ON i.id = pt.request_item_id
            JOIN point_requests pr ON pr.id = i.request_id
            JOIN users u ON u.id = i.player_id
            LEFT JOIN users rev ON rev.id = pr.reviewer_id
            WHERE true
            """;

    private record LockedRequest(UUID id, String code, String kind, String status, UUID requesterId,
            UUID sessionId, boolean systemGenerated) {}
    private record LockedItem(UUID id, UUID playerId, BigDecimal amount, Integer topRank) {}
    private record LockedProfile(UUID userId, BigDecimal balance, boolean active) {}

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    private final TournamentJson json;
    private final Clock clock;

    public PointService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit, TournamentJson json, Clock clock) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    public Page<PointRequestSummary> listRequests(int page, int size, String sort, String status,
            String kind, UUID sessionId, UUID playerId, String q) {
        var args = new ArrayList<Object>();
        String from = REQUEST_FROM
                + filter(args, "r.status = ?", status)
                + filter(args, "r.kind = ?", kind);
        if (sessionId != null) {
            args.add(sessionId);
            from += " AND r.session_id = ?";
        }
        if (playerId != null) {
            args.add(playerId);
            from += " AND EXISTS (SELECT 1 FROM point_request_items i WHERE i.request_id = r.id AND i.player_id = ?)";
        }
        from += filter(args, "strpos(lower(r.code || ' ' || r.reason || ' ' || req.full_name), lower(?)) > 0", q);
        return queries.page(PointRequestSummary.class, REQUEST_SELECT.substring("SELECT ".length()), from, args, page, size, sort,
                Map.of("createdAt", "r.created_at", "reviewedAt", "r.reviewed_at", "code", "r.code", "status", "r.status"),
                "r.id");
    }

    public PointRequestDetail requestDetail(UUID id) {
        var rows = db.query(REQUEST_SELECT + REQUEST_FROM + " AND r.id = ?",
                new org.springframework.jdbc.core.DataClassRowMapper<>(PointRequestSummary.class), id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Point request not found");
        }
        PointRequestSummary summary = rows.getFirst();
        var meta = db.query("""
                SELECT review_notes, reward_snapshot::text AS reward_snapshot
                FROM point_requests WHERE id = ?
                """, (rs, n) -> new Object[]{rs.getString("review_notes"), rs.getString("reward_snapshot")}, id).getFirst();
        List<PointRequestItemView> items = db.query("""
                SELECT i.id, i.player_id, i.player_id::text AS member_code, u.full_name,
                       i.amount, i.top_rank, pt.balance_after
                FROM point_request_items i
                JOIN users u ON u.id = i.player_id
                LEFT JOIN point_transactions pt ON pt.request_item_id = i.id
                WHERE i.request_id = ?
                ORDER BY i.top_rank ASC NULLS LAST, u.full_name ASC, i.id ASC
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(PointRequestItemView.class), id);
        Object snapshotObj = meta[1] == null ? null : json.read((String) meta[1], Object.class);
        return new PointRequestDetail(summary, (String) meta[0], snapshotObj, items);
    }

    @Transactional
    public PointRequestDetail createRequest(UUID actor, CreatePointRequestInput input) {
        if ("TOUR_REWARD".equals(input.kind())) {
            return createManualTourRewardRequest(actor, input);
        }
        if (input.sessionId() != null) {
            throw new BusinessException("sessionId is only valid for TOUR_REWARD requests");
        }
        if (input.playerId() == null || input.amount() == null) {
            throw new BusinessException("playerId and amount are required for manual point requests");
        }
        BigDecimal amount = input.amount().setScale(2, RoundingMode.HALF_UP);
        if ("PENALTY".equals(input.kind()) && amount.compareTo(BigDecimal.ZERO) >= 0) {
            throw new BusinessException("PENALTY amount must be negative");
        }
        if (!"PENALTY".equals(input.kind()) && amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException(input.kind() + " amount must be positive");
        }
        ensureActivePlayer(input.playerId());

        String code = nextCode();
        UUID requestId = db.queryForObject("""
                INSERT INTO point_requests(code, requester_id, kind, reason, status, system_generated)
                VALUES (?, ?, ?, ?, 'PENDING', false)
                RETURNING id
                """, UUID.class, code, actor, input.kind(), input.reason().strip());
        db.update("""
                INSERT INTO point_request_items(request_id, player_id, amount)
                VALUES (?, ?, ?)
                """, requestId, input.playerId(), amount);
        audit.recordDetails("POINT_REQUEST_CREATED", actor, requestId.toString(),
                Map.of("code", code, "kind", input.kind(), "playerId", input.playerId().toString(),
                        "amount", amount, "reason", input.reason().strip()));
        return requestDetail(requestId);
    }

    private PointRequestDetail createManualTourRewardRequest(UUID actor, CreatePointRequestInput input) {
        if (input.sessionId() == null || input.tourRewards() == null || input.tourRewards().isEmpty()) {
            throw new BusinessException("sessionId and tourRewards are required for TOUR_REWARD requests");
        }
        var sessions = db.query("""
                SELECT status, archived_at, final_results::text AS final_results
                FROM tournament_sessions
                WHERE id = ?
                FOR UPDATE
                """, (rs, n) -> new Object[]{
                rs.getString("status"),
                rs.getObject("archived_at", OffsetDateTime.class),
                rs.getString("final_results")}, input.sessionId());
        if (sessions.isEmpty()) {
            throw new ResourceNotFoundException("Tournament session not found");
        }
        String status = (String) sessions.getFirst()[0];
        OffsetDateTime archivedAt = (OffsetDateTime) sessions.getFirst()[1];
        String finalResultsJson = (String) sessions.getFirst()[2];
        if (!"FINISHED".equals(status) && !"COMPLETED".equals(status)) {
            throw new ConflictException("Tournament session must be finalized before requesting TOUR_REWARD");
        }
        if (archivedAt != null) {
            throw new ConflictException("Tournament reward has already been approved and archived");
        }
        if (finalResultsJson == null) {
            throw new ConflictException("Tournament session does not have frozen final results");
        }
        FinalResults results = json.read(finalResultsJson, FinalResults.class);
        Map<Integer, BigDecimal> payoutByPlace = new HashMap<>();
        for (PrizePayout p : results.payouts()) {
            payoutByPlace.put(p.place(), p.points());
        }

        Set<Integer> seenRanks = new HashSet<>();
        Set<UUID> seenPlayers = new HashSet<>();
        List<LockedItem> computedItems = new ArrayList<>();
        for (TourRewardRankInput r : input.tourRewards()) {
            if (!seenRanks.add(r.topRank())) {
                throw new BusinessException("Duplicate topRank in TOUR_REWARD: " + r.topRank());
            }
            if (!seenPlayers.add(r.playerId())) {
                throw new BusinessException("Duplicate playerId in TOUR_REWARD: " + r.playerId());
            }
            BigDecimal points = payoutByPlace.get(r.topRank());
            if (points == null || points.compareTo(BigDecimal.ZERO) <= 0) {
                throw new BusinessException("Top rank " + r.topRank() + " has no positive payout in session snapshot");
            }
            ensureActivePlayer(r.playerId());
            if (!queries.exists("""
                    SELECT 1 FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tournament_participants WHERE session_id = ? AND player_id = ?
                    """, input.sessionId(), r.playerId())) {
                throw new BusinessException("Player " + r.playerId() + " did not participate in this tournament");
            }
            computedItems.add(new LockedItem(null, r.playerId(), points, r.topRank()));
        }

        return insertTourRewardBatch(actor, input.sessionId(), input.reason().strip(), results, computedItems, false);
    }

    @Transactional
    public UUID createSystemTourRewardRequest(UUID actor, UUID sessionId, String reason,
            FinalResults results, List<RankWinnerView> winners) {
        if (winners == null || winners.isEmpty()) {
            return null;
        }
        List<LockedItem> items = winners.stream()
                .filter(w -> w.points().compareTo(BigDecimal.ZERO) > 0)
                .map(w -> new LockedItem(null, w.playerId(), w.points(), w.place()))
                .toList();
        if (items.isEmpty()) {
            return null;
        }
        PointRequestDetail detail = insertTourRewardBatch(actor, sessionId, reason, results, items, true);
        return detail.request().id();
    }

    private PointRequestDetail insertTourRewardBatch(UUID actor, UUID sessionId, String reason,
            FinalResults results, List<LockedItem> items, boolean systemGenerated) {
        String code = nextCode();
        UUID requestId;
        try {
            requestId = db.queryForObject("""
                    INSERT INTO point_requests(code, requester_id, session_id, kind, reason, reward_snapshot, status, system_generated)
                    VALUES (?, ?, ?, 'TOUR_REWARD', ?, cast(? as jsonb), 'PENDING', ?)
                    RETURNING id
                    """, UUID.class, code, actor, sessionId, reason, json.write(results), systemGenerated);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Active or approved tournament reward request already exists for this session");
        }
        for (LockedItem item : items) {
            db.update("""
                    INSERT INTO point_request_items(request_id, player_id, amount, top_rank)
                    VALUES (?, ?, ?, ?)
                    """, requestId, item.playerId(), item.amount(), item.topRank());
        }
        audit.recordDetails("POINT_REQUEST_CREATED", actor, requestId.toString(),
                Map.of("code", code, "kind", "TOUR_REWARD", "sessionId", sessionId.toString(),
                        "itemCount", items.size(), "systemGenerated", systemGenerated));
        return requestDetail(requestId);
    }

    @Transactional
    public PointRequestDetail approve(UUID actor, UUID requestId, ApprovePointRequestInput input) {
        LockedRequest req = lockRequest(requestId);
        if (!"PENDING".equals(req.status())) {
            throw new ConflictException("Point request is already " + req.status());
        }
        if (!req.systemGenerated() && req.requesterId().equals(actor)) {
            throw new ConflictException("Requester cannot approve their own point request");
        }
        Instant now = clock.instant();
        if (req.sessionId() != null) {
            var sessions = db.query("""
                    SELECT status, archived_at
                    FROM tournament_sessions
                    WHERE id = ?
                    FOR UPDATE
                    """, (rs, n) -> new Object[]{rs.getString("status"), rs.getObject("archived_at", OffsetDateTime.class)},
                    req.sessionId());
            if (sessions.isEmpty()) {
                throw new ResourceNotFoundException("Linked tournament session not found");
            }
            String sStatus = (String) sessions.getFirst()[0];
            OffsetDateTime archivedAt = (OffsetDateTime) sessions.getFirst()[1];
            if (!"FINISHED".equals(sStatus) && !"COMPLETED".equals(sStatus)) {
                throw new ConflictException("Linked tournament session is not finalized");
            }
            if (archivedAt != null) {
                throw new ConflictException("Linked tournament session is already archived");
            }
        }

        List<LockedItem> items = db.query("""
                SELECT id, player_id, amount, top_rank
                FROM point_request_items
                WHERE request_id = ?
                ORDER BY player_id ASC
                """, (rs, n) -> new LockedItem(
                rs.getObject("id", UUID.class),
                rs.getObject("player_id", UUID.class),
                rs.getBigDecimal("amount"),
                rs.getObject("top_rank", Integer.class)), requestId);
        if (items.isEmpty()) {
            throw new ConflictException("Point request has no items");
        }

        // Lock all distinct player profiles in deterministic ascending UUID order to avoid deadlocks.
        Map<UUID, LockedProfile> profiles = new HashMap<>();
        for (LockedItem item : items) {
            profiles.computeIfAbsent(item.playerId(), this::lockProfile);
        }

        Map<UUID, BigDecimal> runningBalances = new HashMap<>();
        for (var e : profiles.entrySet()) {
            if (!e.getValue().active()) {
                throw new ConflictException("Target player account is inactive: " + e.getKey());
            }
            runningBalances.put(e.getKey(), e.getValue().balance());
        }

        for (LockedItem item : items) {
            BigDecimal currentBal = runningBalances.get(item.playerId());
            BigDecimal nextBal = currentBal.add(item.amount()).setScale(2, RoundingMode.HALF_UP);
            if (nextBal.compareTo(BigDecimal.ZERO) < 0) {
                throw new ConflictException("Insufficient point balance; negative balance is not permitted");
            }
            runningBalances.put(item.playerId(), nextBal);
            db.update("""
                    UPDATE player_profiles
                    SET balance = ?, version = version + 1
                    WHERE user_id = ?
                    """, nextBal, item.playerId());
            db.update("""
                    INSERT INTO point_transactions(request_item_id, balance_after)
                    VALUES (?, ?)
                    """, item.id(), nextBal);
        }

        String notes = input != null && input.reviewNotes() != null ? input.reviewNotes().strip() : null;
        db.update("""
                UPDATE point_requests
                SET status = 'APPROVED',
                    reviewer_id = ?,
                    reviewed_at = ?,
                    review_notes = ?,
                    version = version + 1
                WHERE id = ?
                """, actor, Timestamp.from(now), notes, requestId);

        if (req.sessionId() != null) {
            db.update("""
                    UPDATE tournament_sessions
                    SET archived_at = ?,
                        version = version + 1
                    WHERE id = ?
                    """, Timestamp.from(now), req.sessionId());
        }

        audit.recordDetails("POINT_REQUEST_APPROVED", actor, requestId.toString(),
                Map.of("code", req.code(), "kind", req.kind(), "itemCount", items.size()));
        return requestDetail(requestId);
    }

    @Transactional
    public PointRequestDetail reject(UUID actor, UUID requestId, RejectPointRequestInput input) {
        LockedRequest req = lockRequest(requestId);
        if (!"PENDING".equals(req.status())) {
            throw new ConflictException("Point request is already " + req.status());
        }
        if (!req.systemGenerated() && req.requesterId().equals(actor)) {
            throw new ConflictException("Requester cannot reject their own point request");
        }
        Instant now = clock.instant();
        String notes = input.reviewNotes().strip();
        db.update("""
                UPDATE point_requests
                SET status = 'REJECTED',
                    reviewer_id = ?,
                    reviewed_at = ?,
                    review_notes = ?,
                    version = version + 1
                WHERE id = ?
                """, actor, Timestamp.from(now), notes, requestId);
        audit.recordDetails("POINT_REQUEST_REJECTED", actor, requestId.toString(),
                Map.of("code", req.code(), "kind", req.kind(), "reviewNotes", notes));
        return requestDetail(requestId);
    }

    public Page<PointTransactionView> listTransactions(int page, int size, String sort, UUID playerId,
            String kind, UUID sessionId, String q) {
        var args = new ArrayList<Object>();
        String from = TX_FROM
                + filter(args, "pr.kind = ?", kind)
                + filter(args, "strpos(lower(pr.code || ' ' || pr.reason || ' ' || u.full_name), lower(?)) > 0", q);
        if (playerId != null) {
            args.add(playerId);
            from += " AND i.player_id = ?";
        }
        if (sessionId != null) {
            args.add(sessionId);
            from += " AND pr.session_id = ?";
        }
        return queries.page(PointTransactionView.class, TX_SELECT.substring("SELECT ".length()), from, args, page, size, sort,
                Map.of("createdAt", "pt.created_at", "amount", "i.amount", "balanceAfter", "pt.balance_after"),
                "pt.request_item_id");
    }

    public PlayerPointsSummary playerPoints(UUID playerId, int page, int size, String sort) {
        var playerRows = db.query("""
                SELECT u.id, u.id::text AS member_code, u.full_name, p.balance,
                       COALESCE((
                           SELECT COUNT(DISTINCT tp.session_id)
                           FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                           JOIN tournament_sessions ts ON ts.id = tp.session_id
                           WHERE tp.player_id = u.id AND ts.status <> 'CANCELLED'
                       ), 0) AS total_tours_played,
                       COALESCE((
                           SELECT COUNT(DISTINCT pri.id)
                           FROM point_request_items pri
                           JOIN point_requests pr ON pr.id = pri.request_id
                           WHERE pri.player_id = u.id AND pr.kind = 'TOUR_REWARD' AND pr.status = 'APPROVED' AND pri.top_rank = 1
                       ), 0) AS tours_won
                FROM player_profiles p
                JOIN users u ON u.id = p.user_id
                WHERE u.id = ? AND u.role_code = 'PLAYER'
                """, (rs, n) -> new Object[]{
                rs.getObject("id", UUID.class),
                rs.getString("member_code"),
                rs.getString("full_name"),
                rs.getBigDecimal("balance"),
                rs.getLong("total_tours_played"),
                rs.getLong("tours_won")}, playerId);
        if (playerRows.isEmpty()) {
            throw new ResourceNotFoundException("Player not found");
        }
        Object[] row = playerRows.getFirst();
        BigDecimal balance = (BigDecimal) row[3];
        Page<PointTransactionView> txPage = listTransactions(page, size, sort, playerId, null, null, null);
        return new PlayerPointsSummary(
                (UUID) row[0],
                (String) row[1],
                (String) row[2],
                balance,
                tierForBalance(balance),
                (Long) row[5],
                (Long) row[4],
                txPage);
    }

    public Page<LeaderboardEntry> leaderboard(int page, int size, String sort, String q, String tier) {
        if (tier != null && !tier.isBlank() && !Set.of("BRONZE", "SILVER", "GOLD", "PLATINUM", "DIAMOND").contains(tier.strip())) {
            throw new BusinessException("Invalid leaderboard tier filter");
        }
        var args = new ArrayList<Object>();
        String baseCte = """
                FROM (
                    SELECT RANK() OVER (ORDER BY p.balance DESC, COALESCE(w.tours_won, 0) DESC) AS rank,
                           u.id AS player_id,
                           u.id::text AS member_code,
                           u.full_name,
                           u.avatar_url,
                           p.balance,
                           CASE
                               WHEN p.balance >= 15000 THEN 'DIAMOND'
                               WHEN p.balance >= 10000 THEN 'PLATINUM'
                               WHEN p.balance >= 6000 THEN 'GOLD'
                               WHEN p.balance >= 3000 THEN 'SILVER'
                               ELSE 'BRONZE'
                           END AS tier,
                           COALESCE(w.tours_won, 0)::bigint AS tours_won,
                           COALESCE(tp.total_tours_played, 0)::bigint AS total_tours_played
                    FROM player_profiles p
                    JOIN users u ON u.id = p.user_id
                    LEFT JOIN (
                        SELECT tp.player_id, COUNT(DISTINCT tp.session_id) AS total_tours_played
                        FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                        JOIN tournament_sessions ts ON ts.id = tp.session_id
                        WHERE ts.status <> 'CANCELLED'
                        GROUP BY tp.player_id
                    ) tp ON tp.player_id = u.id
                    LEFT JOIN (
                        SELECT pri.player_id, COUNT(DISTINCT pri.id) AS tours_won
                        FROM point_request_items pri
                        JOIN point_requests pr ON pr.id = pri.request_id
                        WHERE pr.kind = 'TOUR_REWARD' AND pr.status = 'APPROVED' AND pri.top_rank = 1
                        GROUP BY pri.player_id
                    ) w ON w.player_id = u.id
                    WHERE u.role_code = 'PLAYER' AND u.active AND p.active
                ) lb
                WHERE true
                """
                + filter(args, "strpos(lower(lb.full_name || ' ' || lb.member_code), lower(?)) > 0", q)
                + filter(args, "lb.tier = ?", tier);
        return queries.page(LeaderboardEntry.class,
                "lb.rank, lb.player_id, lb.member_code, lb.full_name, lb.avatar_url, lb.balance, lb.tier, lb.tours_won, lb.total_tours_played",
                baseCte, args, page, size, sort,
                Map.of("rank", "lb.rank", "balance", "lb.balance", "toursWon", "lb.tours_won", "fullName", "lb.full_name"),
                "lb.balance DESC, lb.tours_won DESC, lb.player_id ASC");
    }

    public LeaderboardMeView leaderboardMe(UUID playerId) {
        var entries = db.query("""
                WITH ranked AS (
                    SELECT RANK() OVER (ORDER BY p.balance DESC, COALESCE(w.tours_won, 0) DESC) AS rank,
                           u.id AS player_id,
                           u.id::text AS member_code,
                           u.full_name,
                           u.avatar_url,
                           p.balance,
                           CASE
                               WHEN p.balance >= 15000 THEN 'DIAMOND'
                               WHEN p.balance >= 10000 THEN 'PLATINUM'
                               WHEN p.balance >= 6000 THEN 'GOLD'
                               WHEN p.balance >= 3000 THEN 'SILVER'
                               ELSE 'BRONZE'
                           END AS tier,
                           COALESCE(w.tours_won, 0)::bigint AS tours_won,
                           COALESCE(tp.total_tours_played, 0)::bigint AS total_tours_played
                    FROM player_profiles p
                    JOIN users u ON u.id = p.user_id
                    LEFT JOIN (
                        SELECT tp.player_id, COUNT(DISTINCT tp.session_id) AS total_tours_played
                        FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                        JOIN tournament_sessions ts ON ts.id = tp.session_id
                        WHERE ts.status <> 'CANCELLED'
                        GROUP BY tp.player_id
                    ) tp ON tp.player_id = u.id
                    LEFT JOIN (
                        SELECT pri.player_id, COUNT(DISTINCT pri.id) AS tours_won
                        FROM point_request_items pri
                        JOIN point_requests pr ON pr.id = pri.request_id
                        WHERE pr.kind = 'TOUR_REWARD' AND pr.status = 'APPROVED' AND pri.top_rank = 1
                        GROUP BY pri.player_id
                    ) w ON w.player_id = u.id
                    WHERE u.role_code = 'PLAYER' AND u.active AND p.active
                )
                SELECT rank, player_id, member_code, full_name, avatar_url, balance, tier, tours_won, total_tours_played,
                       (SELECT COUNT(*) FROM ranked) AS total_ranked
                FROM ranked
                WHERE player_id = ?
                """, (rs, n) -> new Object[]{
                new LeaderboardEntry(
                        rs.getLong("rank"),
                        rs.getObject("player_id", UUID.class),
                        rs.getString("member_code"),
                        rs.getString("full_name"),
                        rs.getString("avatar_url"),
                        rs.getBigDecimal("balance"),
                        rs.getString("tier"),
                        rs.getLong("tours_won"),
                        rs.getLong("total_tours_played")),
                rs.getLong("total_ranked")}, playerId);
        if (entries.isEmpty()) {
            throw new ResourceNotFoundException("Player leaderboard profile not found");
        }
        return new LeaderboardMeView((LeaderboardEntry) entries.getFirst()[0], (Long) entries.getFirst()[1]);
    }

    public static String tierForBalance(BigDecimal balance) {
        if (balance.compareTo(new BigDecimal("15000")) >= 0) return "DIAMOND";
        if (balance.compareTo(new BigDecimal("10000")) >= 0) return "PLATINUM";
        if (balance.compareTo(new BigDecimal("6000")) >= 0) return "GOLD";
        if (balance.compareTo(new BigDecimal("3000")) >= 0) return "SILVER";
        return "BRONZE";
    }

    private void ensureActivePlayer(UUID playerId) {
        var rows = db.query("""
                SELECT (u.active AND p.active) AS active
                FROM player_profiles p
                JOIN users u ON u.id = p.user_id
                WHERE u.id = ? AND u.role_code = 'PLAYER'
                """, (rs, n) -> rs.getBoolean("active"), playerId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Player not found");
        }
        if (!rows.getFirst()) {
            throw new ConflictException("Player account is inactive");
        }
    }

    private LockedRequest lockRequest(UUID requestId) {
        return db.query("""
                SELECT id, code, kind, status, requester_id, session_id, system_generated
                FROM point_requests
                WHERE id = ?
                FOR UPDATE
                """, (rs, n) -> new LockedRequest(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("kind"),
                rs.getString("status"),
                rs.getObject("requester_id", UUID.class),
                rs.getObject("session_id", UUID.class),
                rs.getBoolean("system_generated")), requestId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Point request not found"));
    }

    private LockedProfile lockProfile(UUID playerId) {
        return db.query("""
                SELECT p.user_id, p.balance, (u.active AND p.active) AS active
                FROM player_profiles p
                JOIN users u ON u.id = p.user_id
                WHERE p.user_id = ?
                FOR UPDATE OF p
                """, (rs, n) -> new LockedProfile(
                rs.getObject("user_id", UUID.class),
                rs.getBigDecimal("balance"),
                rs.getBoolean("active")), playerId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Player profile not found"));
    }

    private String nextCode() {
        Long seq = db.queryForObject("SELECT nextval('point_request_code_seq')", Long.class);
        String day = ZonedDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Ho_Chi_Minh")).format(CODE_DATE);
        return String.format("PTS-%s-%04d", day, seq == null ? 1L : seq);
    }
}
