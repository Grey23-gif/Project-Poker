package com.pokercafe.table;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SeatAssignmentService {
    public record AssignmentView(UUID id, UUID tableId, String tableLabel, int seatNumber, UUID playerId,
            String playerName, UUID assignedBy, UUID releasedBy, OffsetDateTime createdAt, OffsetDateTime releasedAt) {}
    public record AssignInput(@NotNull UUID playerId, @NotNull @Positive Integer seatNumber) {}
    public record TransferInput(@NotNull UUID targetTableId, @NotNull @Positive Integer seatNumber) {}

    private static final String SELECT_VIEW = """
            SELECT a.id, a.table_id, t.label AS table_label, a.seat_number, a.player_id,
                   u.full_name AS player_name, a.assigned_by, a.released_by, a.created_at, a.released_at
            FROM table_assignments a
            JOIN poker_tables t ON t.id = a.table_id
            JOIN users u ON u.id = a.player_id
            """;

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;

    public SeatAssignmentService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
    }

    public List<AssignmentView> listByTable(UUID tableId, boolean activeOnly) {
        if (!queries.exists("SELECT 1 FROM poker_tables WHERE id = ?", tableId)) {
            throw new ResourceNotFoundException("Table not found");
        }
        String extra = activeOnly ? " AND a.released_at IS NULL" : "";
        return db.query(SELECT_VIEW + " WHERE a.table_id = ?" + extra + " ORDER BY a.seat_number, a.created_at DESC",
                (rs, n) -> mapRow(rs), tableId);
    }

    @Transactional
    public AssignmentView assign(UUID actor, UUID tableId, AssignInput input) {
        lockParticipantSessions(input.playerId(), null);
        var table = db.query("SELECT capacity, active FROM poker_tables WHERE id = ? FOR UPDATE",
                (rs, n) -> new Object[]{rs.getInt("capacity"), rs.getBoolean("active")}, tableId);
        if (table.isEmpty()) throw new ResourceNotFoundException("Table not found");
        int capacity = (Integer) table.getFirst()[0];
        boolean active = (Boolean) table.getFirst()[1];
        if (!active) throw new ConflictException("Table is inactive");
        if (input.seatNumber() > capacity) {
            throw new BusinessException("Seat number exceeds table capacity");
        }
        var player = db.query("""
                SELECT (u.active AND p.active) AS active
                FROM player_profiles p JOIN users u ON u.id = p.user_id
                WHERE p.user_id = ? AND u.role_code = 'PLAYER' FOR UPDATE
                """, (rs, n) -> rs.getBoolean("active"), input.playerId());
        if (player.isEmpty()) throw new ResourceNotFoundException("Player profile not found");
        if (!player.getFirst()) throw new BusinessException("Player profile is inactive");

        UUID id = db.queryForObject("""
                INSERT INTO table_assignments(table_id, seat_number, player_id, assigned_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, tableId, input.seatNumber(), input.playerId(), actor);
        audit.record("TABLE_ASSIGNED", actor, id.toString(), true);
        db.update("""
                UPDATE tournament_participants tp SET seat_assignment_id=?
                FROM tournament_sessions s WHERE tp.session_id=s.id AND tp.player_id=?
                AND tp.eliminated_at IS NULL AND tp.cancelled_at IS NULL AND s.status IN ('CREATED','RUNNING','PAUSED')
                """, id, input.playerId());
        return detail(id);
    }

    @Transactional
    public AssignmentView transfer(UUID actor, UUID assignmentId, TransferInput input) {
        lockParticipantSessions(null, assignmentId);
        var current = db.query("""
                SELECT id, table_id, seat_number, player_id, released_at FROM table_assignments WHERE id = ? FOR UPDATE
                """, (rs, n) -> new Object[]{rs.getObject("table_id", UUID.class), rs.getInt("seat_number"),
                rs.getObject("player_id", UUID.class), rs.getObject("released_at", OffsetDateTime.class)}, assignmentId);
        if (current.isEmpty()) throw new ResourceNotFoundException("Seat assignment not found");
        UUID sourceTableId = (UUID) current.getFirst()[0];
        int sourceSeat = (Integer) current.getFirst()[1];
        UUID playerId = (UUID) current.getFirst()[2];
        if (current.getFirst()[3] != null) throw new ConflictException("Seat assignment is already released");
        if (sourceTableId.equals(input.targetTableId()) && sourceSeat == input.seatNumber()) {
            throw new ConflictException("Player is already seated at the target seat");
        }
        // Lock source and target tables in ascending UUID order to avoid deadlocks.
        List<UUID> tableIds = sourceTableId.equals(input.targetTableId())
                ? List.of(sourceTableId)
                : (sourceTableId.compareTo(input.targetTableId()) < 0
                        ? List.of(sourceTableId, input.targetTableId())
                        : List.of(input.targetTableId(), sourceTableId));
        Map<UUID, Object[]> lockedTables = new HashMap<>();
        for (UUID tid : tableIds) {
            var rows = db.query("SELECT capacity, active FROM poker_tables WHERE id = ? FOR UPDATE",
                    (rs, n) -> new Object[]{rs.getInt("capacity"), rs.getBoolean("active")}, tid);
            if (rows.isEmpty()) throw new ResourceNotFoundException("Table not found");
            lockedTables.put(tid, rows.getFirst());
        }
        Object[] target = lockedTables.get(input.targetTableId());
        if (!(Boolean) target[1]) throw new ConflictException("Target table is inactive");
        if (input.seatNumber() > (Integer) target[0]) {
            throw new BusinessException("Seat number exceeds target table capacity");
        }
        db.update("""
                UPDATE table_assignments SET released_at = clock_timestamp(), released_by = ?
                WHERE id = ? AND released_at IS NULL
                """, actor, assignmentId);
        UUID newId = db.queryForObject("""
                INSERT INTO table_assignments(table_id, seat_number, player_id, assigned_by)
                VALUES (?, ?, ?, ?) RETURNING id
                """, UUID.class, input.targetTableId(), input.seatNumber(), playerId, actor);
        audit.record("TABLE_TRANSFERRED", actor, newId.toString(), true);
        db.update("UPDATE tournament_participants SET seat_assignment_id=? WHERE seat_assignment_id=? AND eliminated_at IS NULL AND cancelled_at IS NULL",
                newId, assignmentId);
        return detail(newId);
    }

    @Transactional
    public AssignmentView release(UUID actor, UUID assignmentId) {
        lockParticipantSessions(null, assignmentId);
        var current = db.query("SELECT released_at FROM table_assignments WHERE id = ? FOR UPDATE",
                (rs, n) -> rs.getObject("released_at", OffsetDateTime.class), assignmentId);
        if (current.isEmpty()) throw new ResourceNotFoundException("Seat assignment not found");
        if (current.getFirst() != null) throw new ConflictException("Seat assignment is already released");
        db.update("UPDATE table_assignments SET released_at = clock_timestamp(), released_by = ? WHERE id = ?",
                actor, assignmentId);
        audit.record("TABLE_RELEASED", actor, assignmentId.toString(), true);
        return detail(assignmentId);
    }

    @Transactional
    public void releaseIfActive(UUID actor, UUID assignmentId) {
        if (assignmentId == null) return;
        var current = db.query("SELECT released_at FROM table_assignments WHERE id = ? FOR UPDATE",
                (rs, n) -> rs.getObject("released_at", OffsetDateTime.class), assignmentId);
        if (!current.isEmpty() && current.getFirst() == null) {
            db.update("UPDATE table_assignments SET released_at = clock_timestamp(), released_by = ? WHERE id = ?",
                    actor, assignmentId);
            audit.record("TABLE_RELEASED", actor, assignmentId.toString(), true);
        }
    }

    private AssignmentView detail(UUID id) {
        return db.query(SELECT_VIEW + " WHERE a.id = ?", (rs, n) -> mapRow(rs), id)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Seat assignment not found"));
    }

    private void lockParticipantSessions(UUID playerId, UUID assignmentId) {
        db.queryForList("""
                SELECT s.id FROM tournament_sessions s
                WHERE EXISTS (SELECT 1 FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) p WHERE p.session_id=s.id
                  AND ((?::uuid IS NOT NULL AND p.player_id=?) OR p.seat_assignment_id=?))
                ORDER BY s.id FOR UPDATE
                """, UUID.class, playerId, playerId, assignmentId);
        db.queryForList("""
                SELECT p.id FROM (SELECT * FROM tournament_participants WHERE cancelled_at IS NULL) p
                WHERE ((?::uuid IS NOT NULL AND p.player_id=?) OR p.seat_assignment_id=?)
                ORDER BY p.id FOR UPDATE
                """, UUID.class, playerId, playerId, assignmentId);
    }

    private static AssignmentView mapRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AssignmentView(
                rs.getObject("id", UUID.class),
                rs.getObject("table_id", UUID.class),
                rs.getString("table_label"),
                rs.getInt("seat_number"),
                rs.getObject("player_id", UUID.class),
                rs.getString("player_name"),
                rs.getObject("assigned_by", UUID.class),
                rs.getObject("released_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("released_at", OffsetDateTime.class));
    }
}
