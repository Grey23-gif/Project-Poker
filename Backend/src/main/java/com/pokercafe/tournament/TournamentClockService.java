package com.pokercafe.tournament;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.tournament.TournamentModels.*;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentClockService {
    public record StoredClock(UUID sessionId, String status, String templateSnapshot, int stageIndex,
            long remainingSeconds, long elapsedSeconds, Instant runningSince,
            Instant buyInClosedAt, long version, Instant lastSyncedAt) {}

    public record ProjectedClock(int stageIndex, long remainingSeconds, long elapsedSeconds,
            Instant runningSince, Instant buyInClosedAt, boolean buyInClosed,
            String clockStatus, StageConfig currentStage, StageConfig nextStage, Long nextBreakSeconds) {}

    private final JdbcTemplate db;
    private final SecurityAudit audit;
    private final TournamentJson json;
    private final Clock clock;

    public TournamentClockService(JdbcTemplate db, SecurityAudit audit, TournamentJson json, Clock clock) {
        this.db = db;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    public ClockView getClock(UUID sessionId) {
        StoredClock stored = loadClock(sessionId, false);
        TemplateConfig cfg = json.read(stored.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        ProjectedClock p = project(stored.status(), cfg, stored.stageIndex(), stored.remainingSeconds(),
                stored.elapsedSeconds(), stored.runningSince(), stored.buyInClosedAt(), now);
        return toView(sessionId, stored.status(), p, now, stored.version());
    }

    @Transactional
    public ClockView start(UUID actor, UUID sessionId, ClockCommandInput input) {
        StoredClock c = lockAndCheckVersion(sessionId, input.version());
        if (!"CREATED".equals(c.status()) && !"PAUSED".equals(c.status())) {
            throw new ConflictException("Tournament clock can only start from CREATED or PAUSED status");
        }
        TemplateConfig cfg = json.read(c.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        Instant buyInClosedAt = c.buyInClosedAt();
        if (buyInClosedAt == null && TournamentValidation.isBuyInThresholdCrossed(cfg, c.stageIndex())) {
            buyInClosedAt = now;
        }
        db.update("""
                UPDATE tournament_sessions
                SET status = 'RUNNING',
                    started_at = COALESCE(started_at, ?),
                    paused_at = NULL,
                    buy_in_closed_at = COALESCE(buy_in_closed_at, ?),
                    version = version + 1
                WHERE id = ?
                """, Timestamp.from(now), buyInClosedAt == null ? null : Timestamp.from(buyInClosedAt), sessionId);
        db.update("""
                UPDATE tournament_clock_states
                SET running_since = ?,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, Timestamp.from(now), Timestamp.from(now), sessionId);
        long newVersion = c.version() + 1;
        audit.recordDetails("TOURNAMENT_STARTED", actor, sessionId.toString(),
                Map.of("stageIndex", c.stageIndex(), "remainingSeconds", c.remainingSeconds(),
                        "version", newVersion, "notes", safeNotes(input.notes())));
        ProjectedClock p = project("RUNNING", cfg, c.stageIndex(), c.remainingSeconds(), c.elapsedSeconds(), now, buyInClosedAt, now);
        return toView(sessionId, "RUNNING", p, now, newVersion);
    }

    @Transactional
    public ClockView pause(UUID actor, UUID sessionId, ClockCommandInput input) {
        StoredClock c = lockAndCheckVersion(sessionId, input.version());
        if (!"RUNNING".equals(c.status())) {
            throw new ConflictException("Tournament clock is not running");
        }
        TemplateConfig cfg = json.read(c.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        ProjectedClock p = project("RUNNING", cfg, c.stageIndex(), c.remainingSeconds(),
                c.elapsedSeconds(), c.runningSince(), c.buyInClosedAt(), now);
        db.update("""
                UPDATE tournament_sessions
                SET status = 'PAUSED',
                    paused_at = ?,
                    buy_in_closed_at = COALESCE(buy_in_closed_at, ?),
                    version = version + 1
                WHERE id = ?
                """, Timestamp.from(now), p.buyInClosedAt() == null ? null : Timestamp.from(p.buyInClosedAt()), sessionId);
        db.update("""
                UPDATE tournament_clock_states
                SET stage_index = ?,
                    remaining_seconds = ?,
                    elapsed_seconds = ?,
                    running_since = NULL,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, p.stageIndex(), (int) p.remainingSeconds(), p.elapsedSeconds(), Timestamp.from(now), sessionId);
        long newVersion = c.version() + 1;
        audit.recordDetails("TOURNAMENT_PAUSED", actor, sessionId.toString(),
                Map.of("stageIndex", p.stageIndex(), "remainingSeconds", p.remainingSeconds(),
                        "version", newVersion, "notes", safeNotes(input.notes())));
        ProjectedClock paused = project("PAUSED", cfg, p.stageIndex(), p.remainingSeconds(), p.elapsedSeconds(),
                null, p.buyInClosedAt(), now);
        return toView(sessionId, "PAUSED", paused, now, newVersion);
    }

    @Transactional
    public ClockView resume(UUID actor, UUID sessionId, ClockCommandInput input) {
        StoredClock c = lockAndCheckVersion(sessionId, input.version());
        if (!"PAUSED".equals(c.status())) {
            throw new ConflictException("Tournament clock can only resume from PAUSED status");
        }
        TemplateConfig cfg = json.read(c.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        db.update("""
                UPDATE tournament_sessions
                SET status = 'RUNNING',
                    paused_at = NULL,
                    version = version + 1
                WHERE id = ?
                """, sessionId);
        db.update("""
                UPDATE tournament_clock_states
                SET running_since = ?,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, Timestamp.from(now), Timestamp.from(now), sessionId);
        long newVersion = c.version() + 1;
        audit.recordDetails("TOURNAMENT_RESUMED", actor, sessionId.toString(),
                Map.of("stageIndex", c.stageIndex(), "remainingSeconds", c.remainingSeconds(),
                        "version", newVersion, "notes", safeNotes(input.notes())));
        ProjectedClock p = project("RUNNING", cfg, c.stageIndex(), c.remainingSeconds(),
                c.elapsedSeconds(), now, c.buyInClosedAt(), now);
        return toView(sessionId, "RUNNING", p, now, newVersion);
    }

    @Transactional
    public ClockView nextLevel(UUID actor, UUID sessionId, ClockCommandInput input) {
        return changeLevel(actor, sessionId, input, 1);
    }

    @Transactional
    public ClockView previousLevel(UUID actor, UUID sessionId, ClockCommandInput input) {
        return changeLevel(actor, sessionId, input, -1);
    }

    @Transactional
    public ClockView resetLevel(UUID actor, UUID sessionId, ClockCommandInput input) {
        StoredClock c = lockAndCheckVersion(sessionId, input.version());
        ensureActiveSession(c.status());
        TemplateConfig cfg = json.read(c.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        ProjectedClock current = materializeAndSync(c, cfg, now);
        StageConfig stage = cfg.structure().stages().get(current.stageIndex());
        long resetSeconds = stage.durationMinutes() * 60L;
        boolean running = "RUNNING".equals(c.status());
        Instant newRunningSince = running ? now : null;
        db.update("""
                UPDATE tournament_clock_states
                SET remaining_seconds = ?,
                    running_since = ?,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, (int) resetSeconds, newRunningSince == null ? null : Timestamp.from(newRunningSince),
                Timestamp.from(now), sessionId);
        long newVersion = c.version() + 1;
        audit.recordDetails("TOURNAMENT_LEVEL_RESET", actor, sessionId.toString(),
                Map.of("stageIndex", current.stageIndex(), "remainingSeconds", resetSeconds,
                        "version", newVersion, "notes", safeNotes(input.notes())));
        ProjectedClock result = project(c.status(), cfg, current.stageIndex(), resetSeconds,
                current.elapsedSeconds(), newRunningSince, current.buyInClosedAt(), now);
        return toView(sessionId, c.status(), result, now, newVersion);
    }

    private ClockView changeLevel(UUID actor, UUID sessionId, ClockCommandInput input, int delta) {
        StoredClock c = lockAndCheckVersion(sessionId, input.version());
        ensureActiveSession(c.status());
        TemplateConfig cfg = json.read(c.templateSnapshot(), TemplateConfig.class);
        Instant now = clock.instant();
        ProjectedClock current = materializeAndSync(c, cfg, now);
        int targetIndex = current.stageIndex() + delta;
        List<StageConfig> stages = cfg.structure().stages();
        if (targetIndex < 0 || targetIndex >= stages.size()) {
            throw new ConflictException(delta > 0 ? "Already at final stage" : "Already at first stage");
        }
        long stageDuration = stages.get(targetIndex).durationMinutes() * 60L;
        Instant buyInClosedAt = current.buyInClosedAt();
        if (buyInClosedAt == null && TournamentValidation.isBuyInThresholdCrossed(cfg, targetIndex)) {
            buyInClosedAt = now;
        }
        boolean running = "RUNNING".equals(c.status());
        Instant newRunningSince = running ? now : null;
        if (buyInClosedAt != null && current.buyInClosedAt() == null) {
            db.update("""
                    UPDATE tournament_sessions
                    SET buy_in_closed_at = COALESCE(buy_in_closed_at, ?),
                        version = version + 1
                    WHERE id = ?
                    """, Timestamp.from(buyInClosedAt), sessionId);
        }
        db.update("""
                UPDATE tournament_clock_states
                SET stage_index = ?,
                    remaining_seconds = ?,
                    running_since = ?,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, targetIndex, (int) stageDuration,
                newRunningSince == null ? null : Timestamp.from(newRunningSince),
                Timestamp.from(now), sessionId);
        long newVersion = c.version() + 1;
        audit.recordDetails("TOURNAMENT_LEVEL_CHANGED", actor, sessionId.toString(),
                Map.of("fromStageIndex", current.stageIndex(), "toStageIndex", targetIndex,
                        "remainingSeconds", stageDuration, "version", newVersion, "notes", safeNotes(input.notes())));
        ProjectedClock result = project(c.status(), cfg, targetIndex, stageDuration,
                current.elapsedSeconds(), newRunningSince, buyInClosedAt, now);
        return toView(sessionId, c.status(), result, now, newVersion);
    }

    /** Synchronizes running clock & buy-in latch cleanly inside an open write transaction that already holds session lock. */
    public ProjectedClock syncLockedClock(UUID sessionId, TemplateConfig cfg) {
        StoredClock c = loadClock(sessionId, true);
        Instant now = clock.instant();
        return materializeAndSync(c, cfg, now);
    }

    public void stopClockOnFinishOrCancel(UUID sessionId, TemplateConfig cfg) {
        StoredClock c = loadClock(sessionId, true);
        Instant now = clock.instant();
        ProjectedClock p = project(c.status(), cfg, c.stageIndex(), c.remainingSeconds(),
                c.elapsedSeconds(), c.runningSince(), c.buyInClosedAt(), now);
        db.update("""
                UPDATE tournament_clock_states
                SET stage_index = ?,
                    remaining_seconds = ?,
                    elapsed_seconds = ?,
                    running_since = NULL,
                    last_synced_at = ?,
                    version = version + 1
                WHERE session_id = ?
                """, p.stageIndex(), (int) p.remainingSeconds(), p.elapsedSeconds(), Timestamp.from(now), sessionId);
    }

    private ProjectedClock materializeAndSync(StoredClock c, TemplateConfig cfg, Instant now) {
        ProjectedClock p = project(c.status(), cfg, c.stageIndex(), c.remainingSeconds(),
                c.elapsedSeconds(), c.runningSince(), c.buyInClosedAt(), now);
        if ("RUNNING".equals(c.status()) && c.runningSince() != null) {
            Instant newRunningSince = (p.remainingSeconds() == 0L && p.stageIndex() >= cfg.structure().stages().size() - 1)
                    ? null : now;
            if (p.buyInClosedAt() != null && c.buyInClosedAt() == null) {
                db.update("""
                        UPDATE tournament_sessions
                        SET buy_in_closed_at = COALESCE(buy_in_closed_at, ?),
                            version = version + 1
                        WHERE id = ?
                        """, Timestamp.from(p.buyInClosedAt()), c.sessionId());
            }
            db.update("""
                    UPDATE tournament_clock_states
                    SET stage_index = ?,
                        remaining_seconds = ?,
                        elapsed_seconds = ?,
                        running_since = ?,
                        last_synced_at = ?
                    WHERE session_id = ?
                    """, p.stageIndex(), (int) p.remainingSeconds(), p.elapsedSeconds(),
                    newRunningSince == null ? null : Timestamp.from(newRunningSince),
                    Timestamp.from(now), c.sessionId());
        }
        return p;
    }

    public static ProjectedClock project(String sessionStatus, TemplateConfig cfg, int initialStageIndex,
            long initialRemainingSeconds, long initialElapsedSeconds, Instant initialRunningSince,
            Instant initialBuyInClosedAt, Instant now) {
        List<StageConfig> stages = cfg.structure().stages();
        int idx = Math.max(0, Math.min(initialStageIndex, stages.size() - 1));
        long rem = Math.max(0L, initialRemainingSeconds);
        long elapsed = Math.max(0L, initialElapsedSeconds);
        Instant buyInClosedAt = initialBuyInClosedAt;
        Instant runningSince = initialRunningSince;

        if ("RUNNING".equals(sessionStatus) && runningSince != null) {
            Instant cursor = runningSince;
            long delta = Math.max(0L, Duration.between(runningSince, now).getSeconds());
            if (delta < rem) {
                rem -= delta;
                elapsed += delta;
                runningSince = now;
            } else {
                long left = delta;
                while (left >= rem) {
                    left -= rem;
                    elapsed += rem;
                    cursor = cursor.plusSeconds(rem);
                    if (idx < stages.size() - 1) {
                        idx++;
                        if (buyInClosedAt == null && TournamentValidation.isBuyInThresholdCrossed(cfg, idx)) {
                            buyInClosedAt = cursor;
                        }
                        rem = stages.get(idx).durationMinutes() * 60L;
                    } else {
                        rem = 0L;
                        left = 0L;
                        runningSince = null;
                        break;
                    }
                }
                if (left > 0L && rem > 0L) {
                    rem -= left;
                    elapsed += left;
                    runningSince = now;
                } else if (rem > 0L && left == 0L) {
                    runningSince = now;
                }
            }
        }

        if (buyInClosedAt == null && TournamentValidation.isBuyInThresholdCrossed(cfg, idx)) {
            buyInClosedAt = now;
        }
        boolean buyInClosed = buyInClosedAt != null;
        StageConfig current = stages.get(idx);
        StageConfig next = idx + 1 < stages.size() ? stages.get(idx + 1) : null;
        Long nextBreakSeconds = computeNextBreakSeconds(stages, idx, rem);

        String clockStatus = switch (sessionStatus) {
            case "FINISHED", "COMPLETED" -> "FINISHED";
            case "CANCELLED" -> "CANCELLED";
            case "RUNNING" -> (rem == 0L && idx >= stages.size() - 1) ? "STAGE_END" : "RUNNING";
            default -> sessionStatus;
        };
        return new ProjectedClock(idx, rem, elapsed, runningSince, buyInClosedAt, buyInClosed,
                clockStatus, current, next, nextBreakSeconds);
    }

    private static Long computeNextBreakSeconds(List<StageConfig> stages, int currentIndex, long currentRemaining) {
        if ("BREAK".equals(stages.get(currentIndex).stageType())) {
            return null;
        }
        long sum = currentRemaining;
        for (int i = currentIndex + 1; i < stages.size(); i++) {
            if ("BREAK".equals(stages.get(i).stageType())) {
                return sum;
            }
            sum += stages.get(i).durationMinutes() * 60L;
        }
        return null;
    }

    public ClockView toView(UUID sessionId, String sessionStatus, ProjectedClock p, Instant now, long version) {
        return new ClockView(sessionId, sessionStatus, p.clockStatus(), p.stageIndex(),
                p.currentStage(), p.nextStage(), p.remainingSeconds(), p.elapsedSeconds(),
                p.nextBreakSeconds(), p.buyInClosed(),
                p.buyInClosedAt() == null ? null : p.buyInClosedAt().atOffset(ZoneOffset.UTC),
                now.atOffset(ZoneOffset.UTC), version);
    }

    private StoredClock lockAndCheckVersion(UUID sessionId, long expectedVersion) {
        db.queryForList("SELECT id FROM tournament_sessions WHERE id = ? FOR UPDATE", UUID.class, sessionId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament session not found"));
        StoredClock clockRow = loadClock(sessionId, true);
        if (clockRow.version() != expectedVersion) {
            throw new ConflictException("Tournament clock state changed concurrently; refresh and retry");
        }
        return clockRow;
    }

    private StoredClock loadClock(UUID sessionId, boolean forUpdate) {
        String sql = """
                SELECT s.id AS session_id, s.status, s.template_snapshot::text AS template_snapshot,
                       c.stage_index, c.remaining_seconds, c.elapsed_seconds, c.running_since,
                       s.buy_in_closed_at, c.version, c.last_synced_at
                FROM tournament_sessions s
                JOIN tournament_clock_states c ON c.session_id = s.id
                WHERE s.id = ?
                """ + (forUpdate ? " FOR UPDATE OF c" : "");
        return db.query(sql, (rs, i) -> new StoredClock(
                rs.getObject("session_id", UUID.class),
                rs.getString("status"),
                rs.getString("template_snapshot"),
                rs.getInt("stage_index"),
                rs.getLong("remaining_seconds"),
                rs.getLong("elapsed_seconds"),
                rs.getTimestamp("running_since") == null ? null : rs.getTimestamp("running_since").toInstant(),
                rs.getTimestamp("buy_in_closed_at") == null ? null : rs.getTimestamp("buy_in_closed_at").toInstant(),
                rs.getLong("version"),
                rs.getTimestamp("last_synced_at").toInstant()), sessionId)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament clock not found"));
    }

    private static void ensureActiveSession(String status) {
        if (!"CREATED".equals(status) && !"PAUSED".equals(status) && !"RUNNING".equals(status)) {
            throw new ConflictException("Tournament session is already " + status);
        }
    }

    private static String safeNotes(String notes) {
        return notes == null ? "" : notes.strip();
    }
}
