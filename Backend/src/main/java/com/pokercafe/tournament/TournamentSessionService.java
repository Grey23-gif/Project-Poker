package com.pokercafe.tournament;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.point.PointService;
import com.pokercafe.table.SeatAssignmentService;
import com.pokercafe.tournament.TournamentModels.*;
import static com.pokercafe.common.CoreQueries.*;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentSessionService {
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyMMdd");

    public record SessionListRow(
            UUID id, String code, UUID templateId, String name, String status,
            int entries, int uniquePlayers, int remaining, long issuedChips,
            String templateSnapshot, String finalResults, OffsetDateTime buyInClosedAt, OffsetDateTime startedAt,
            OffsetDateTime pausedAt, OffsetDateTime endedAt, OffsetDateTime finalizedAt,
            OffsetDateTime archivedAt, UUID resetFromId, long version, OffsetDateTime createdAt) {}

    private record LockedSession(
            UUID id, String code, UUID templateId, String name, String notes, String status,
            int entries, int uniquePlayers, int remaining, long issuedChips,
            String templateSnapshot, OffsetDateTime buyInClosedAt, String finalResults,
            OffsetDateTime archivedAt, long version, OffsetDateTime createdAt,
            OffsetDateTime startedAt, OffsetDateTime pausedAt, OffsetDateTime endedAt,
            OffsetDateTime finalizedAt, UUID resetFromId) {}

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    private final TournamentJson json;
    private final TournamentTemplateService templateService;
    private final TournamentClockService clockService;
    private final SeatAssignmentService seatService;
    private final PointService pointService;
    private final Clock clock;

    public TournamentSessionService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit,
            TournamentJson json, TournamentTemplateService templateService,
            TournamentClockService clockService, SeatAssignmentService seatService,
            PointService pointService, Clock clock) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
        this.json = json;
        this.templateService = templateService;
        this.clockService = clockService;
        this.seatService = seatService;
        this.pointService = pointService;
        this.clock = clock;
    }

    public Page<SessionView> list(int page, int size, String sort, String q, String status, Boolean archived) {
        var args = new ArrayList<Object>();
        String from = """
                FROM tournament_sessions s
                WHERE true
                """
                + filter(args, "strpos(lower(s.code || ' ' || s.name), lower(?)) > 0", q)
                + filter(args, "s.status = ?", status);
        if (archived != null) {
            from += archived ? " AND s.archived_at IS NOT NULL" : " AND s.archived_at IS NULL";
        }
        String projection = """
                s.id, s.code, s.template_id, s.name, s.status,
                s.entries, s.unique_players, s.remaining, s.issued_chips,
                s.template_snapshot::text AS template_snapshot, s.final_results::text AS final_results,
                s.buy_in_closed_at, s.started_at, s.paused_at, s.ended_at,
                s.finalized_at, s.archived_at, s.reset_from_id, s.version, s.created_at
                """;
        Page<SessionListRow> raw = queries.page(SessionListRow.class, projection, from, args, page, size, sort,
                Map.of("createdAt", "s.created_at", "name", "s.name", "code", "s.code",
                        "status", "s.status", "entries", "s.entries", "remaining", "s.remaining"),
                "s.id");
        List<SessionView> items = raw.items().stream().map(this::toSummaryView).toList();
        return new Page<>(items, raw.page(), raw.size(), raw.totalElements());
    }

    public SessionDetail detail(UUID id) {
        LockedSession row = loadSession(id, false);
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        ClockView clockView = clockService.getClock(id);
        FinalResults finalResults = row.finalResults() == null ? null : json.read(row.finalResults(), FinalResults.class);
        List<ParticipantView> participants = listParticipants(id);
        RewardSummary reward = loadRewardSummary(id);
        return new SessionDetail(toSessionView(row, cfg, clockView.buyInClosed(), finalResults), cfg, clockView,
                finalResults, participants, reward);
    }

    public List<SessionHistoryEvent> history(UUID id) {
        loadSession(id, false);
        return db.query("""
                SELECT a.id, a.action, a.actor_id, COALESCE(u.full_name, 'System') AS actor_name,
                       a.created_at AS occurred_at, a.details::text AS details
                FROM audit_logs a
                LEFT JOIN users u ON u.id = a.actor_id
                WHERE a.target = ? OR a.details->>'sessionId' = ?
                ORDER BY a.created_at DESC, a.id DESC
                LIMIT 200
                """, (rs, n) -> new SessionHistoryEvent(
                rs.getObject("id", UUID.class),
                rs.getString("action"),
                rs.getObject("actor_id", UUID.class),
                rs.getString("actor_name"),
                rs.getObject("occurred_at", OffsetDateTime.class),
                json.read(rs.getString("details"), Object.class)), id.toString(), id.toString());
    }

    @Transactional
    public SessionDetail create(UUID actor, CreateSessionInput input) {
        TemplateDetail template = templateService.lockActiveForSession(input.templateId());
        String name = (input.name() != null && !input.name().isBlank()) ? input.name().strip() : template.name();
        TemplateConfig snapshot = TournamentValidation.validateAndNormalize(name, template.configuration());
        int firstIndex = TournamentValidation.firstLevelStageIndex(snapshot);
        int initialSeconds = snapshot.structure().stages().get(firstIndex).durationMinutes() * 60;
        String code = nextSessionCode();
        String notes = TournamentValidation.blankToNull(input.notes());

        UUID sessionId = db.queryForObject("""
                INSERT INTO tournament_sessions(template_id, created_by, code, name, notes, template_snapshot, status)
                VALUES (?, ?, ?, ?, ?, cast(? as jsonb), 'CREATED')
                RETURNING id
                """, UUID.class, template.id(), actor, code, name, notes, json.write(snapshot));

        db.update("""
                INSERT INTO tournament_clock_states(session_id, stage_index, remaining_seconds, elapsed_seconds, running_since, last_synced_at)
                VALUES (?, ?, ?, 0, NULL, ?)
                """, sessionId, firstIndex, initialSeconds, Timestamp.from(clock.instant()));

        audit.recordDetails("TOURNAMENT_CREATED", actor, sessionId.toString(),
                Map.of("code", code, "name", name, "templateId", template.id().toString()));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail update(UUID actor, UUID sessionId, UpdateSessionInput input) {
        LockedSession row = loadSession(sessionId, true);
        if (!"CREATED".equals(row.status())) {
            throw new ConflictException("Tournament session metadata can only be updated before start (CREATED)");
        }
        String name = input.name() != null ? input.name().strip() : row.name();
        String notes = input.notes() != null ? TournamentValidation.blankToNull(input.notes()) : row.notes();
        TemplateConfig currentCfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        TemplateConfig updatedCfg = input.templateSnapshot() != null
                ? TournamentValidation.validateAndNormalize(name, input.templateSnapshot())
                : TournamentValidation.validateAndNormalize(name, currentCfg);

        db.update("""
                UPDATE tournament_sessions
                SET name = ?,
                    notes = ?,
                    template_snapshot = cast(? as jsonb),
                    version = version + 1
                WHERE id = ?
                """, name, notes, json.write(updatedCfg), sessionId);

        if (input.templateSnapshot() != null && row.entries() == 0) {
            int firstIndex = TournamentValidation.firstLevelStageIndex(updatedCfg);
            int initialSeconds = updatedCfg.structure().stages().get(firstIndex).durationMinutes() * 60;
            db.update("""
                    UPDATE tournament_clock_states
                    SET stage_index = ?, remaining_seconds = ?, elapsed_seconds = 0, version = version + 1
                    WHERE session_id = ?
                    """, firstIndex, initialSeconds, sessionId);
        }

        audit.recordDetails("TOURNAMENT_UPDATED", actor, sessionId.toString(), Map.of("name", name));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail closeBuyIn(UUID actor, UUID sessionId, CloseBuyInInput input) {
        LockedSession row = loadSession(sessionId, true);
        ensureMutableStatus(row.status());
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        clockService.syncLockedClock(sessionId, cfg);
        row = loadSession(sessionId, true);
        if (row.buyInClosedAt() != null) {
            throw new ConflictException("Buy-in is already closed for this tournament session");
        }
        Instant now = clock.instant();
        db.update("""
                UPDATE tournament_sessions
                SET buy_in_closed_at = ?,
                    version = version + 1
                WHERE id = ?
                """, Timestamp.from(now), sessionId);
        audit.recordDetails("TOURNAMENT_BUY_IN_CLOSED", actor, sessionId.toString(),
                Map.of("reason", input != null && input.reason() != null ? input.reason().strip() : "Manual close"));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail adjustStatistics(UUID actor, UUID sessionId, StatisticsAdjustmentInput input) {
        LockedSession row = loadSession(sessionId, true);
        ensureMutableStatus(row.status());
        int entries = input.entries() != null ? input.entries() : row.entries();
        int uniquePlayers = input.uniquePlayers() != null ? input.uniquePlayers() : row.uniquePlayers();
        int remaining = input.remaining() != null ? input.remaining() : row.remaining();
        long issuedChips = input.issuedChips() != null ? input.issuedChips() : row.issuedChips();

        if (uniquePlayers > entries) {
            throw new BusinessException("uniquePlayers cannot exceed total entries");
        }
        if (remaining > uniquePlayers) {
            throw new BusinessException("remaining players cannot exceed uniquePlayers");
        }
        db.update("""
                UPDATE tournament_sessions
                SET entries = ?, unique_players = ?, remaining = ?, issued_chips = ?, version = version + 1
                WHERE id = ?
                """, entries, uniquePlayers, remaining, issuedChips, sessionId);

        Map<String, Object> before = Map.of(
                "entries", row.entries(), "uniquePlayers", row.uniquePlayers(),
                "remaining", row.remaining(), "issuedChips", row.issuedChips());
        Map<String, Object> after = Map.of(
                "entries", entries, "uniquePlayers", uniquePlayers,
                "remaining", remaining, "issuedChips", issuedChips);
        audit.recordDetails("TOURNAMENT_STATISTICS_ADJUSTED", actor, sessionId.toString(),
                Map.of("reason", input.reason().strip(),
                        "before", before,
                        "after", after,
                        "deltaEntries", entries - row.entries(),
                        "deltaUniquePlayers", uniquePlayers - row.uniquePlayers(),
                        "deltaRemaining", remaining - row.remaining()));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail reset(UUID actor, UUID sessionId, ResetSessionInput input) {
        LockedSession row = loadSession(sessionId, true);
        ensureMutableStatus(row.status());
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        clockService.stopClockOnFinishOrCancel(sessionId, cfg);
        releaseActiveParticipantSeats(actor, sessionId);

        Instant now = clock.instant();
        String historyCode = nextSessionCode();
        UUID historyId = db.queryForObject("""
                INSERT INTO tournament_sessions(
                    template_id, created_by, code, name, notes, template_snapshot,
                    status, entries, unique_players, remaining, issued_chips,
                    buy_in_closed_at, started_at, paused_at, ended_at, archived_at, reset_from_id)
                VALUES (?, ?, ?, ?, ?, cast(? as jsonb), 'CANCELLED', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class,
                row.templateId(), actor, historyCode, row.name() + " (Reset History)",
                input.reason().strip(), row.templateSnapshot(),
                row.entries(), row.uniquePlayers(), row.remaining(), row.issuedChips(),
                row.buyInClosedAt() == null ? null : Timestamp.from(row.buyInClosedAt().toInstant()),
                row.startedAt() == null ? null : Timestamp.from(row.startedAt().toInstant()),
                row.pausedAt() == null ? null : Timestamp.from(row.pausedAt().toInstant()),
                Timestamp.from(now), Timestamp.from(now), sessionId);

        int firstIndex = TournamentValidation.firstLevelStageIndex(cfg);
        int initialSeconds = cfg.structure().stages().get(firstIndex).durationMinutes() * 60;

        db.update("""
                INSERT INTO tournament_clock_states(session_id, stage_index, remaining_seconds, elapsed_seconds, running_since, last_synced_at)
                SELECT ?, stage_index, remaining_seconds, elapsed_seconds, NULL, ?
                FROM tournament_clock_states WHERE session_id = ?
                """, historyId, Timestamp.from(now), sessionId);

        db.update("UPDATE tournament_participants SET session_id = ?, seat_assignment_id = NULL WHERE session_id = ?",
                historyId, sessionId);

        db.update("""
                UPDATE tournament_sessions
                SET status = 'CREATED',
                    entries = 0,
                    unique_players = 0,
                    remaining = 0,
                    issued_chips = 0,
                    buy_in_closed_at = NULL,
                    started_at = NULL,
                    paused_at = NULL,
                    version = version + 1
                WHERE id = ?
                """, sessionId);

        db.update("""
                UPDATE tournament_clock_states
                SET stage_index = ?,
                    remaining_seconds = ?,
                    elapsed_seconds = 0,
                    running_since = NULL,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, firstIndex, initialSeconds, Timestamp.from(now), sessionId);

        audit.recordDetails("TOURNAMENT_RESET", actor, sessionId.toString(),
                Map.of("reason", input.reason().strip(),
                        "historySessionId", historyId.toString(),
                        "historyCode", historyCode,
                        "previousEntries", row.entries()));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail cancel(UUID actor, UUID sessionId, CancelSessionInput input) {
        LockedSession row = loadSession(sessionId, true);
        ensureMutableStatus(row.status());
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        clockService.stopClockOnFinishOrCancel(sessionId, cfg);
        releaseActiveParticipantSeats(actor, sessionId);
        Instant now = clock.instant();
        db.update("""
                UPDATE tournament_sessions
                SET status = 'CANCELLED',
                    ended_at = ?,
                    version = version + 1
                WHERE id = ?
                """, Timestamp.from(now), sessionId);
        audit.recordDetails("TOURNAMENT_CANCELLED", actor, sessionId.toString(),
                Map.of("reason", input.reason().strip()));
        return detail(sessionId);
    }

    @Transactional
    public SessionDetail end(UUID actor, UUID sessionId, EndSessionInput input) {
        LockedSession row = loadSession(sessionId, true);
        if ("FINISHED".equals(row.status()) || "COMPLETED".equals(row.status()) || "CANCELLED".equals(row.status())) {
            throw new ConflictException("Tournament session is already " + row.status());
        }
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        clockService.stopClockOnFinishOrCancel(sessionId, cfg);
        releaseActiveParticipantSeats(actor, sessionId);

        Instant now = clock.instant();
        OffsetDateTime nowOffset = now.atOffset(ZoneOffset.UTC);
        List<PrizePayout> payouts = PrizeCalculator.calculatePayouts(cfg.prizeConfiguration(), row.entries());
        BigDecimal totalPrizePoints = payouts.stream().map(PrizePayout::points).reduce(BigDecimal.ZERO, BigDecimal::add);
        long totalStack = totalStack(row.entries(), row.issuedChips(), cfg);
        long averageStack = row.remaining() > 0 ? totalStack / row.remaining() : 0L;

        List<ParticipantView> participants = listParticipants(sessionId);
        List<RankWinnerView> winners = resolveWinners(input == null ? null : input.rankAssignments(), payouts, participants);

        FinalResults finalResults = new FinalResults(
                row.entries(), row.uniquePlayers(), row.remaining(),
                cfg.structure().startingChips(), totalStack, averageStack,
                totalPrizePoints, cfg.prizeConfiguration(), payouts, winners, nowOffset);

        db.update("""
                UPDATE tournament_sessions
                SET status = 'COMPLETED',
                    buy_in_closed_at = COALESCE(buy_in_closed_at, ?),
                    ended_at = ?,
                    finalized_at = ?,
                    finalized_by = ?,
                    final_results = cast(? as jsonb),
                    version = version + 1
                WHERE id = ?
                """, Timestamp.from(now), Timestamp.from(now), Timestamp.from(now), actor, json.write(finalResults), sessionId);

        if (!winners.isEmpty()) {
            String rewardReason = input != null && input.rewardReason() != null && !input.rewardReason().isBlank()
                    ? input.rewardReason().strip()
                    : ("Tournament reward: " + row.name());
            pointService.createSystemTourRewardRequest(actor, sessionId, rewardReason, finalResults, winners);
        }

        audit.recordDetails("TOURNAMENT_COMPLETED", actor, sessionId.toString(),
                Map.of("entries", row.entries(),
                        "totalPrizePoints", totalPrizePoints,
                        "winnerCount", winners.size(),
                        "reason", input != null && input.reason() != null ? input.reason().strip() : "Finalized"));
        return detail(sessionId);
    }

    private List<RankWinnerView> resolveWinners(List<RankAssignmentInput> manualRanks,
            List<PrizePayout> payouts, List<ParticipantView> participants) {
        Map<Integer, PrizePayout> payoutMap = new HashMap<>();
        for (PrizePayout p : payouts) {
            payoutMap.put(p.place(), p);
        }

        Map<UUID, ParticipantView> bestByPlayer = new LinkedHashMap<>();
        List<ParticipantView> orderedCandidates = participants.stream()
                .sorted(Comparator
                        .<ParticipantView, Integer>comparing(p -> p.eliminatedAt() == null ? 0 : 1)
                        .thenComparing(Comparator.comparingLong(ParticipantView::currentChips).reversed())
                        .thenComparing(p -> p.eliminatedRank() == null ? Integer.MAX_VALUE : p.eliminatedRank())
                        .thenComparing(Comparator.comparing(ParticipantView::eliminatedAt,
                                Comparator.nullsLast(Comparator.reverseOrder())))
                        .thenComparing(ParticipantView::createdAt))
                .toList();
        for (ParticipantView p : orderedCandidates) {
            bestByPlayer.putIfAbsent(p.playerId(), p);
        }

        List<RankWinnerView> winners = new ArrayList<>();
        if (manualRanks != null && !manualRanks.isEmpty()) {
            Set<Integer> seenPlaces = new HashSet<>();
            Set<UUID> seenPlayers = new HashSet<>();
            for (RankAssignmentInput r : manualRanks.stream()
                    .sorted(Comparator.comparingInt(RankAssignmentInput::place)).toList()) {
                if (!seenPlaces.add(r.place())) {
                    throw new BusinessException("Duplicate winner rank place: " + r.place());
                }
                if (!seenPlayers.add(r.playerId())) {
                    throw new BusinessException("Duplicate winner playerId: " + r.playerId());
                }
                PrizePayout payout = payoutMap.get(r.place());
                if (payout == null) {
                    throw new BusinessException("Place " + r.place() + " is outside prize configuration");
                }
                ParticipantView participant = bestByPlayer.get(r.playerId());
                if (participant == null) {
                    throw new BusinessException("Player " + r.playerId() + " did not participate in this tournament");
                }
                winners.add(new RankWinnerView(r.place(), participant.id(), participant.playerId(),
                        participant.fullName(), payout.points()));
            }
            return winners;
        }

        List<ParticipantView> uniqueRankedPlayers = new ArrayList<>(bestByPlayer.values());
        int count = Math.min(payouts.size(), uniqueRankedPlayers.size());
        for (int i = 0; i < count; i++) {
            PrizePayout payout = payouts.get(i);
            ParticipantView p = uniqueRankedPlayers.get(i);
            winners.add(new RankWinnerView(payout.place(), p.id(), p.playerId(), p.fullName(), payout.points()));
        }
        return winners;
    }

    private void releaseActiveParticipantSeats(UUID actor, UUID sessionId) {
        List<UUID> seatIds = db.queryForList("""
                SELECT seat_assignment_id
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tournament_participants
                WHERE session_id = ? AND eliminated_at IS NULL AND seat_assignment_id IS NOT NULL
                ORDER BY seat_assignment_id ASC
                """, UUID.class, sessionId);
        for (UUID seatId : seatIds) {
            seatService.releaseIfActive(actor, seatId);
        }
    }

    public List<ParticipantView> listParticipants(UUID sessionId) {
        return db.query("""
                SELECT tp.id, tp.session_id, tp.player_id, tp.player_id::text AS member_code, u.full_name,
                       tp.entry_type, tp.initial_chips, tp.current_chips, tp.checked_in_at,
                       tp.eliminated_at, tp.eliminated_rank, tp.seat_assignment_id,
                       ta.table_id, pt.label AS table_label, ta.seat_number, tp.created_at
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                JOIN users u ON u.id = tp.player_id
                LEFT JOIN table_assignments ta ON ta.id = tp.seat_assignment_id AND ta.released_at IS NULL
                LEFT JOIN poker_tables pt ON pt.id = ta.table_id
                WHERE tp.session_id = ?
                ORDER BY (tp.eliminated_at IS NOT NULL) ASC,
                         tp.eliminated_rank ASC NULLS LAST,
                         tp.current_chips DESC,
                         tp.created_at ASC
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(ParticipantView.class), sessionId);
    }

    private RewardSummary loadRewardSummary(UUID sessionId) {
        return db.query("""
                SELECT r.id AS request_id, r.code, r.status,
                       COALESCE((SELECT SUM(i.amount) FROM point_request_items i WHERE i.request_id = r.id), 0.00) AS total_points,
                       r.created_at, r.reviewed_at
                FROM point_requests r
                WHERE r.session_id = ? AND r.kind = 'TOUR_REWARD'
                ORDER BY r.created_at DESC
                LIMIT 1
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(RewardSummary.class), sessionId)
                .stream().findFirst().orElse(null);
    }

    private LockedSession loadSession(UUID id, boolean forUpdate) {
        String sql = """
                SELECT id, code, template_id, name, notes, status,
                       entries, unique_players, remaining, issued_chips,
                       template_snapshot::text AS template_snapshot, buy_in_closed_at,
                       final_results::text AS final_results, archived_at, version,
                       created_at, started_at, paused_at, ended_at, finalized_at, reset_from_id
                FROM tournament_sessions
                WHERE id = ?
                """ + (forUpdate ? " FOR UPDATE" : "");
        return db.query(sql, (rs, i) -> new LockedSession(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getObject("template_id", UUID.class),
                rs.getString("name"),
                rs.getString("notes"),
                rs.getString("status"),
                rs.getInt("entries"),
                rs.getInt("unique_players"),
                rs.getInt("remaining"),
                rs.getLong("issued_chips"),
                rs.getString("template_snapshot"),
                rs.getObject("buy_in_closed_at", OffsetDateTime.class),
                rs.getString("final_results"),
                rs.getObject("archived_at", OffsetDateTime.class),
                rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("started_at", OffsetDateTime.class),
                rs.getObject("paused_at", OffsetDateTime.class),
                rs.getObject("ended_at", OffsetDateTime.class),
                rs.getObject("finalized_at", OffsetDateTime.class),
                rs.getObject("reset_from_id", UUID.class)), id)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament session not found"));
    }

    private SessionView toSummaryView(SessionListRow row) {
        TemplateConfig cfg = json.read(row.templateSnapshot(), TemplateConfig.class);
        ClockView c = clockService.getClock(row.id());
        FinalResults frozen = row.finalResults() == null ? null : json.read(row.finalResults(), FinalResults.class);
        long totalStack = frozen == null ? totalStack(row.entries(), row.issuedChips(), cfg) : frozen.totalStack();
        long avgStack = frozen == null ? averageStack(totalStack, row.remaining()) : frozen.averageStack();
        BigDecimal totalPrize = PrizeCalculator.totalPrizePoints(cfg.prizeConfiguration(), row.entries());
        return new SessionView(row.id(), row.code(), row.templateId(), row.name(), row.status(),
                row.entries(), row.uniquePlayers(), row.remaining(), row.issuedChips(), totalStack, avgStack,
                totalPrize, c.buyInClosed(), c.buyInClosedAt(), row.startedAt(), row.pausedAt(),
                row.endedAt(), row.finalizedAt(), row.archivedAt(), row.resetFromId(), row.version(), row.createdAt());
    }

    private SessionView toSessionView(LockedSession row, TemplateConfig cfg, boolean buyInClosed, FinalResults frozen) {
        long totalStack = frozen == null ? totalStack(row.entries(), row.issuedChips(), cfg) : frozen.totalStack();
        long avgStack = frozen == null ? averageStack(totalStack, row.remaining()) : frozen.averageStack();
        BigDecimal totalPrize = PrizeCalculator.totalPrizePoints(cfg.prizeConfiguration(), row.entries());
        return new SessionView(row.id(), row.code(), row.templateId(), row.name(), row.status(),
                row.entries(), row.uniquePlayers(), row.remaining(), row.issuedChips(), totalStack, avgStack,
                totalPrize, buyInClosed, row.buyInClosedAt(), row.startedAt(), row.pausedAt(),
                row.endedAt(), row.finalizedAt(), row.archivedAt(), row.resetFromId(), row.version(), row.createdAt());
    }

    private static long totalStack(int entries, long issuedChips, TemplateConfig cfg) {
        // Registering an entry already adds its starting chips to issued_chips.
        // Rows created before V10 may have entries but no recorded issuance.
        return issuedChips > 0 ? issuedChips : entries * cfg.structure().startingChips();
    }

    private static long averageStack(long totalStack, int remaining) {
        return remaining > 0 ? totalStack / remaining : 0L;
    }

    private static void ensureMutableStatus(String status) {
        if (!"CREATED".equals(status) && !"PAUSED".equals(status) && !"RUNNING".equals(status)) {
            throw new ConflictException("Tournament session is already " + status);
        }
    }

    private String nextSessionCode() {
        Long seq = db.queryForObject("SELECT nextval('tournament_session_code_seq')", Long.class);
        String day = ZonedDateTime.ofInstant(clock.instant(), ZoneId.of("Asia/Ho_Chi_Minh")).format(CODE_DATE);
        return String.format("TOUR-%s-%04d", day, seq == null ? 1L : seq);
    }
}
