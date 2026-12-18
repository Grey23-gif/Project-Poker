package com.pokercafe.tournament;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.table.SeatAssignmentService;
import com.pokercafe.table.SeatAssignmentService.AssignInput;
import com.pokercafe.table.SeatAssignmentService.AssignmentView;
import com.pokercafe.tournament.TournamentClockService.ProjectedClock;
import com.pokercafe.tournament.TournamentModels.*;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentParticipantService {
    private record LockedSessionMeta(UUID id, String status, int entries, int uniquePlayers, int remaining,
            long issuedChips, String templateSnapshot, OffsetDateTime buyInClosedAt) {}

    private record LockedParticipant(UUID id, UUID sessionId, UUID playerId, String entryType,
            long initialChips, long currentChips, OffsetDateTime checkedInAt,
            OffsetDateTime eliminatedAt, Integer eliminatedRank, UUID seatAssignmentId) {}

    private final JdbcTemplate db;
    private final SecurityAudit audit;
    private final TournamentJson json;
    private final TournamentClockService clockService;
    private final TournamentSessionService sessionService;
    private final SeatAssignmentService seatService;
    private final Clock clock;

    public TournamentParticipantService(JdbcTemplate db, SecurityAudit audit, TournamentJson json,
            TournamentClockService clockService, TournamentSessionService sessionService,
            SeatAssignmentService seatService, Clock clock) {
        this.db = db;
        this.audit = audit;
        this.json = json;
        this.clockService = clockService;
        this.sessionService = sessionService;
        this.seatService = seatService;
        this.clock = clock;
    }

    public List<ParticipantView> listBySession(UUID sessionId) {
        sessionService.detail(sessionId);
        return sessionService.listParticipants(sessionId);
    }

    public List<ParticipantView> listByPlayer(UUID playerId) {
        return db.query("""
                SELECT tp.id, tp.session_id, tp.player_id, tp.player_id::text AS member_code, u.full_name,
                       tp.entry_type, tp.initial_chips, tp.current_chips, tp.checked_in_at,
                       tp.eliminated_at, tp.eliminated_rank, tp.seat_assignment_id,
                       ta.table_id, pt.label AS table_label, ta.seat_number, tp.created_at
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                JOIN users u ON u.id = tp.player_id
                LEFT JOIN table_assignments ta ON ta.id = tp.seat_assignment_id AND ta.released_at IS NULL
                LEFT JOIN poker_tables pt ON pt.id = ta.table_id
                WHERE tp.player_id = ?
                ORDER BY tp.created_at DESC, tp.id DESC
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(ParticipantView.class), playerId);
    }

    @Transactional
    public ParticipantView register(UUID actor, UUID sessionId, RegisterParticipantInput input) {
        LockedSessionMeta session = lockSession(sessionId);
        ensureSessionActive(session.status());
        TemplateConfig cfg = json.read(session.templateSnapshot(), TemplateConfig.class);

        ProjectedClock syncedClock = clockService.syncLockedClock(sessionId, cfg);
        session = lockSession(sessionId);
        if (session.buyInClosedAt() != null || syncedClock.buyInClosed()) {
            throw new ConflictException("Buy-in is closed for this tournament session");
        }
        if ((input.tableId() == null) != (input.seatNumber() == null)) {
            throw new BusinessException("Both tableId and seatNumber must be provided together");
        }

        boolean priorExists = false;
        boolean activeExists = false;
        long totalReEntries = 0;
        var priorRows = db.query("""
                SELECT id, entry_type, eliminated_at
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tournament_participants
                WHERE session_id = ? AND player_id = ?
                FOR UPDATE
                """, (rs, n) -> new Object[]{
                rs.getObject("id", UUID.class),
                rs.getString("entry_type"),
                rs.getObject("eliminated_at", OffsetDateTime.class)}, sessionId, input.playerId());
        for (Object[] r : priorRows) {
            priorExists = true;
            if (r[2] == null) {
                activeExists = true;
            }
            if ("RE_ENTRY".equals(r[1])) {
                totalReEntries++;
            }
        }

        if ("BUY_IN".equals(input.entryType()) && priorExists) {
            throw new ConflictException("Player has already bought into this tournament; use RE_ENTRY after elimination");
        }
        if ("RE_ENTRY".equals(input.entryType())) {
            if (!priorExists) {
                throw new BusinessException("Player must complete initial BUY_IN before RE_ENTRY");
            }
            if (activeExists) {
                throw new ConflictException("Active participant cannot RE_ENTRY before elimination");
            }
            Integer rebuyLimit = cfg.structure().rebuyLimit();
            if (rebuyLimit != null && totalReEntries >= rebuyLimit) {
                throw new ConflictException("Player has reached tournament re-entry limit");
            }
        }

        if (session.remaining() >= cfg.maxPlayers()) {
            throw new ConflictException("Tournament has reached max players capacity");
        }

        ensureActivePlayer(input.playerId());
        UUID seatAssignmentId = null;
        if (input.tableId() != null) {
            AssignmentView seat = seatService.assign(actor, input.tableId(),
                    new AssignInput(input.playerId(), input.seatNumber()));
            seatAssignmentId = seat.id();
        }

        Instant now = clock.instant();
        long initialChips = cfg.structure().startingChips();
        Timestamp checkedInAt = Boolean.TRUE.equals(input.checkInNow()) ? Timestamp.from(now) : null;

        UUID participantId;
        try {
            participantId = db.queryForObject("""
                    INSERT INTO tournament_participants(
                        session_id, player_id, entry_type, initial_chips, current_chips,
                        checked_in_at, seat_assignment_id, registered_by)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, sessionId, input.playerId(), input.entryType(),
                    initialChips, initialChips, checkedInAt, seatAssignmentId, actor);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Player already has an active entry in this tournament");
        }

        int newUnique = priorExists ? session.uniquePlayers() : session.uniquePlayers() + 1;
        db.update("""
                UPDATE tournament_sessions
                SET entries = entries + 1,
                    unique_players = ?,
                    remaining = remaining + 1,
                    issued_chips = issued_chips + ?,
                    version = version + 1
                WHERE id = ?
                """, newUnique, initialChips, sessionId);

        audit.recordDetails("TOURNAMENT_PARTICIPANT_REGISTERED", actor, participantId.toString(),
                Map.of("sessionId", sessionId.toString(),
                        "playerId", input.playerId().toString(),
                        "entryType", input.entryType(),
                        "initialChips", initialChips));
        return findParticipant(sessionId, participantId);
    }

    @Transactional
    public ParticipantView update(UUID actor, UUID sessionId, UUID participantId, UpdateParticipantInput input) {
        LockedSessionMeta session = lockSession(sessionId);
        ensureSessionActive(session.status());
        LockedParticipant p = lockParticipant(sessionId, participantId);
        if (p.eliminatedAt() != null) {
            throw new ConflictException("Cannot update an eliminated participant");
        }
        long newChips = p.currentChips();
        long issuedDelta = 0L;
        if (input.currentChips() != null) {
            newChips = input.currentChips();
        }
        if (input.issueChips() != null) {
            newChips += input.issueChips();
            issuedDelta = input.issueChips();
        }
        Timestamp checkedInAt = p.checkedInAt() != null ? Timestamp.from(p.checkedInAt().toInstant())
                : (Boolean.TRUE.equals(input.checkedIn()) ? Timestamp.from(clock.instant()) : null);
        if (Boolean.FALSE.equals(input.checkedIn())) {
            checkedInAt = null;
        }

        db.update("""
                UPDATE tournament_participants
                SET current_chips = ?, checked_in_at = ?
                WHERE id = ?
                """, newChips, checkedInAt, participantId);

        if (issuedDelta > 0) {
            db.update("""
                    UPDATE tournament_sessions
                    SET issued_chips = issued_chips + ?, version = version + 1
                    WHERE id = ?
                    """, issuedDelta, sessionId);
        }

        audit.recordDetails("TOURNAMENT_PARTICIPANT_UPDATED", actor, participantId.toString(),
                Map.of("sessionId", sessionId.toString(),
                        "currentChips", newChips,
                        "issuedDelta", issuedDelta,
                        "reason", input.reason() == null ? "" : input.reason().strip()));
        return findParticipant(sessionId, participantId);
    }

    @Transactional
    public ParticipantView eliminate(UUID actor, UUID sessionId, UUID participantId, EliminateParticipantInput input) {
        LockedSessionMeta session = lockSession(sessionId);
        ensureSessionActive(session.status());
        LockedParticipant p = lockParticipant(sessionId, participantId);
        if (p.eliminatedAt() != null) {
            throw new ConflictException("Participant is already eliminated");
        }
        if (session.remaining() <= 0) {
            throw new ConflictException("No remaining players to eliminate");
        }

        Integer rank = (input != null) ? input.rank() : null;
        Instant now = clock.instant();

        // Release only the seat assignment linked to this active participant if it is still open.
        seatService.releaseIfActive(actor, p.seatAssignmentId());

        try {
            db.update("""
                    UPDATE tournament_participants
                    SET eliminated_at = ?,
                        eliminated_rank = ?,
                        eliminated_by = ?,
                        current_chips = 0,
                        seat_assignment_id = NULL
                    WHERE id = ?
                    """, Timestamp.from(now), rank, actor, participantId);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Duplicate elimination rank in tournament session");
        }

        db.update("""
                UPDATE tournament_sessions
                SET remaining = remaining - 1,
                    version = version + 1
                WHERE id = ?
                """, sessionId);

        Map<String, Object> auditDetails = new LinkedHashMap<>();
        auditDetails.put("sessionId", sessionId.toString());
        auditDetails.put("playerId", p.playerId().toString());
        if (rank != null) auditDetails.put("rank", rank);
        auditDetails.put("reason", input != null && input.reason() != null ? input.reason().strip() : "");
        audit.recordDetails("TOURNAMENT_PARTICIPANT_ELIMINATED", actor, participantId.toString(), auditDetails);
        return findParticipant(sessionId, participantId);
    }

    @Transactional
    public void cancelRegistration(UUID actor, UUID sessionId, UUID participantId, String reason) {
        LockedSessionMeta session = lockSession(sessionId);
        ensureSessionActive(session.status());
        LockedParticipant p = lockParticipant(sessionId, participantId);
        if (reason == null && "CREATED".equals(session.status())) reason = "Pre-start registration correction";
        if (reason == null || reason.isBlank()) throw new BusinessException("Cancellation reason is required");
        if (!"CREATED".equals(session.status()) && (p.checkedInAt() != null
                || p.currentChips() != p.initialChips()
                || Boolean.TRUE.equals(db.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM audit_logs WHERE target=? AND action IN
                    ('TOURNAMENT_PARTICIPANT_UPDATED','TOURNAMENT_PARTICIPANT_ELIMINATED'))
                    """, Boolean.class, participantId.toString())))) {
            throw new ConflictException("Cannot verify that this entry has never played");
        }
        if (Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM point_requests WHERE session_id=?)
                """, Boolean.class, sessionId))) throw new ConflictException("Tournament already has reward requests");
        if (p.eliminatedAt() != null) {
            throw new ConflictException("Cannot remove eliminated participant");
        }
        seatService.releaseIfActive(actor, p.seatAssignmentId());
        db.update("""
                UPDATE tournament_participants SET cancelled_at=clock_timestamp(),cancelled_by=?,cancellation_reason=?
                WHERE id=?
                """, actor, reason.strip(), participantId);

        boolean stillHasEntryForPlayer = Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tournament_participants WHERE session_id = ? AND player_id = ?)
                """, Boolean.class, sessionId, p.playerId()));
        int newUnique = stillHasEntryForPlayer ? session.uniquePlayers() : Math.max(0, session.uniquePlayers() - 1);
        long extraIssued = db.queryForObject("""
                SELECT coalesce(sum((details->>'issuedDelta')::bigint),0) FROM audit_logs
                WHERE target=? AND action='TOURNAMENT_PARTICIPANT_UPDATED'
                """, Long.class, participantId.toString());
        long newIssued = Math.max(0L, session.issuedChips() - p.initialChips() - extraIssued);

        db.update("""
                UPDATE tournament_sessions
                SET entries = GREATEST(0, entries - 1),
                    unique_players = ?,
                    remaining = GREATEST(0, remaining - 1),
                    issued_chips = ?,
                    version = version + 1
                WHERE id = ?
                """, newUnique, newIssued, sessionId);

        audit.recordDetails("TOURNAMENT_PARTICIPANT_REMOVED", actor, participantId.toString(),
                Map.of("sessionId", sessionId.toString(), "playerId", p.playerId().toString(),
                        "reason", reason.strip(), "entryType", p.entryType()));
    }

    private ParticipantView findParticipant(UUID sessionId, UUID participantId) {
        return db.query("""
                SELECT tp.id, tp.session_id, tp.player_id, tp.player_id::text AS member_code, u.full_name,
                       tp.entry_type, tp.initial_chips, tp.current_chips, tp.checked_in_at,
                       tp.eliminated_at, tp.eliminated_rank, tp.seat_assignment_id,
                       ta.table_id, pt.label AS table_label, ta.seat_number, tp.created_at
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tp
                JOIN users u ON u.id = tp.player_id
                LEFT JOIN table_assignments ta ON ta.id = tp.seat_assignment_id AND ta.released_at IS NULL
                LEFT JOIN poker_tables pt ON pt.id = ta.table_id
                WHERE tp.session_id = ? AND tp.id = ?
                """, new org.springframework.jdbc.core.DataClassRowMapper<>(ParticipantView.class), sessionId, participantId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament participant not found"));
    }

    private LockedSessionMeta lockSession(UUID sessionId) {
        return db.query("""
                SELECT id, status, entries, unique_players, remaining, issued_chips,
                       template_snapshot::text AS template_snapshot, buy_in_closed_at
                FROM tournament_sessions
                WHERE id = ?
                FOR UPDATE
                """, (rs, n) -> new LockedSessionMeta(
                rs.getObject("id", UUID.class),
                rs.getString("status"),
                rs.getInt("entries"),
                rs.getInt("unique_players"),
                rs.getInt("remaining"),
                rs.getLong("issued_chips"),
                rs.getString("template_snapshot"),
                rs.getObject("buy_in_closed_at", OffsetDateTime.class)), sessionId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament session not found"));
    }

    private LockedParticipant lockParticipant(UUID sessionId, UUID participantId) {
        return db.query("""
                SELECT id, session_id, player_id, entry_type, initial_chips, current_chips,
                       checked_in_at, eliminated_at, eliminated_rank, seat_assignment_id
                FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) tournament_participants
                WHERE session_id = ? AND id = ?
                FOR UPDATE
                """, (rs, n) -> new LockedParticipant(
                rs.getObject("id", UUID.class),
                rs.getObject("session_id", UUID.class),
                rs.getObject("player_id", UUID.class),
                rs.getString("entry_type"),
                rs.getLong("initial_chips"),
                rs.getLong("current_chips"),
                rs.getObject("checked_in_at", OffsetDateTime.class),
                rs.getObject("eliminated_at", OffsetDateTime.class),
                rs.getObject("eliminated_rank", Integer.class),
                rs.getObject("seat_assignment_id", UUID.class)), sessionId, participantId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament participant not found"));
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

    private static void ensureSessionActive(String status) {
        if (!"CREATED".equals(status) && !"PAUSED".equals(status) && !"RUNNING".equals(status)) {
            throw new ConflictException("Tournament session is already " + status);
        }
    }
}
