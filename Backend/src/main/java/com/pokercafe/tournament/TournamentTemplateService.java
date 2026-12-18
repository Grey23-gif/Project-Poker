package com.pokercafe.tournament;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.tournament.TournamentModels.*;
import static com.pokercafe.common.CoreQueries.*;
import java.sql.Timestamp;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TournamentTemplateService {
    private static final String SUMMARY_FIELDS = """
            t.id, t.code, t.name, (t.retired_at IS NOT NULL) AS retired,
            t.retired_at, t.version, t.created_at, t.updated_at
            """;
    private static final String SUMMARY_FROM = "FROM tournament_templates t WHERE true";

    private record TemplateRow(UUID id, String code, String name, String configuration,
            OffsetDateTime retiredAt, long version, OffsetDateTime createdAt, OffsetDateTime updatedAt) {}

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    private final TournamentJson json;

    public TournamentTemplateService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit, TournamentJson json) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
        this.json = json;
    }

    public Page<TemplateSummary> list(int page, int size, String sort, String q, Boolean retired) {
        var args = new ArrayList<Object>();
        String from = SUMMARY_FROM
                + filter(args, "strpos(lower(t.code || ' ' || t.name), lower(?)) > 0", q);
        if (retired != null) {
            from += retired ? " AND t.retired_at IS NOT NULL" : " AND t.retired_at IS NULL";
        }
        return queries.page(TemplateSummary.class, SUMMARY_FIELDS, from, args, page, size, sort,
                Map.of("name", "t.name", "code", "t.code", "createdAt", "t.created_at", "updatedAt", "t.updated_at"),
                "t.id");
    }

    public TemplateDetail detail(UUID id) {
        TemplateRow row = loadRow(id, false);
        return toDetail(row);
    }

    TemplateDetail lockActiveForSession(UUID id) {
        String sql = """
                SELECT id, code, name, configuration::text AS configuration, retired_at, version, created_at, updated_at
                FROM tournament_templates
                WHERE id = ?
                FOR SHARE
                """;
        TemplateRow row = db.query(sql, (rs, i) -> new TemplateRow(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("configuration"),
                rs.getObject("retired_at", OffsetDateTime.class),
                rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class)), id)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament template not found"));
        if (row.retiredAt() != null) {
            throw new ConflictException("Retired tournament template cannot be used to create a session");
        }
        return toDetail(row);
    }

    @Transactional
    public TemplateDetail create(UUID actor, CreateTemplateInput input) {
        String name = input.name().strip();
        String code = input.code() == null || input.code().isBlank()
                ? nextTemplateCode()
                : input.code().strip().toUpperCase(Locale.ROOT);
        TemplateConfig normalized = TournamentValidation.validateAndNormalize(name, input.configuration());
        checkUniqueness(null, code, name);

        UUID id;
        try {
            id = db.queryForObject("""
                    INSERT INTO tournament_templates(code, name, configuration)
                    VALUES (?, ?, cast(? as jsonb))
                    RETURNING id
                    """, UUID.class, code, name, json.write(normalized));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Duplicate tournament template code or active name");
        }
        audit.recordDetails("TOURNAMENT_TEMPLATE_CREATED", actor, id.toString(),
                Map.of("code", code, "name", name));
        return detail(id);
    }

    @Transactional
    public TemplateDetail update(UUID actor, UUID id, UpdateTemplateInput input) {
        TemplateRow current = loadRow(id, true);
        String newName = input.name() != null ? input.name().strip() : current.name();
        TemplateConfig existingCfg = json.read(current.configuration(), TemplateConfig.class);
        TemplateConfig newCfg = input.configuration() != null
                ? TournamentValidation.validateAndNormalize(newName, input.configuration())
                : TournamentValidation.validateAndNormalize(newName, existingCfg);

        boolean currentlyRetired = current.retiredAt() != null;
        boolean targetRetired = input.retired() != null ? input.retired() : currentlyRetired;
        if (!targetRetired) {
            checkUniqueness(id, current.code(), newName);
        }

        OffsetDateTime retiredAt = input.retired() == null
                ? current.retiredAt()
                : (input.retired() ? (current.retiredAt() != null ? current.retiredAt() : OffsetDateTime.now(ZoneOffset.UTC)) : null);

        try {
            db.update("""
                    UPDATE tournament_templates
                    SET name = ?,
                        configuration = cast(? as jsonb),
                        retired_at = ?,
                        version = version + 1
                    WHERE id = ?
                    """, newName, json.write(newCfg), retiredAt == null ? null : Timestamp.from(retiredAt.toInstant()), id);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Duplicate tournament template name");
        }
        audit.recordDetails("TOURNAMENT_TEMPLATE_UPDATED", actor, id.toString(),
                Map.of("name", newName, "retired", targetRetired));
        return detail(id);
    }

    @Transactional
    public TemplateDetail copy(UUID actor, UUID sourceId, CopyTemplateInput input) {
        TemplateRow source = loadRow(sourceId, true);
        String targetName = (input != null && input.name() != null && !input.name().isBlank())
                ? input.name().strip()
                : uniqueCopyName(source.name());
        String targetCode = (input != null && input.code() != null && !input.code().isBlank())
                ? input.code().strip().toUpperCase(Locale.ROOT)
                : nextTemplateCode();

        TemplateConfig cfg = TournamentValidation.validateAndNormalize(targetName,
                json.read(source.configuration(), TemplateConfig.class));
        checkUniqueness(null, targetCode, targetName);

        UUID id;
        try {
            id = db.queryForObject("""
                    INSERT INTO tournament_templates(code, name, configuration)
                    VALUES (?, ?, cast(? as jsonb))
                    RETURNING id
                    """, UUID.class, targetCode, targetName, json.write(cfg));
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("Duplicate tournament template code or active name");
        }
        audit.recordDetails("TOURNAMENT_TEMPLATE_COPIED", actor, id.toString(),
                Map.of("sourceId", sourceId.toString(), "code", targetCode, "name", targetName));
        return detail(id);
    }

    @Transactional
    public void delete(UUID actor, UUID id) {
        loadRow(id, true);
        if (queries.exists("SELECT 1 FROM tournament_sessions WHERE template_id = ?", id)) {
            throw new ConflictException("Tournament template is referenced by sessions; retire it instead");
        }
        db.update("DELETE FROM tournament_templates WHERE id = ?", id);
        audit.record("TOURNAMENT_TEMPLATE_DELETED", actor, id.toString(), true);
    }

    TemplateRow loadRow(UUID id, boolean forUpdate) {
        String sql = """
                SELECT id, code, name, configuration::text AS configuration, retired_at, version, created_at, updated_at
                FROM tournament_templates
                WHERE id = ?
                """ + (forUpdate ? " FOR UPDATE" : "");
        return db.query(sql, (rs, i) -> new TemplateRow(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                rs.getString("name"),
                rs.getString("configuration"),
                rs.getObject("retired_at", OffsetDateTime.class),
                rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class)), id)
                .stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Tournament template not found"));
    }

    private TemplateDetail toDetail(TemplateRow row) {
        TemplateConfig cfg = json.read(row.configuration(), TemplateConfig.class);
        return new TemplateDetail(row.id(), row.code(), row.name(), cfg, row.retiredAt() != null,
                row.retiredAt(), row.version(), row.createdAt(), row.updatedAt());
    }

    private void checkUniqueness(UUID excludeId, String code, String name) {
        if (excludeId == null && queries.exists(
                "SELECT 1 FROM tournament_templates WHERE lower(btrim(code)) = lower(btrim(?))", code)) {
            throw new ConflictException("Tournament template code already exists");
        }
        if (queries.exists("""
                SELECT 1 FROM tournament_templates
                WHERE retired_at IS NULL
                  AND lower(btrim(name)) = lower(btrim(?))
                  AND (?::uuid IS NULL OR id <> ?)
                """, name, excludeId, excludeId)) {
            throw new ConflictException("Active tournament template name already exists");
        }
    }

    private String uniqueCopyName(String baseName) {
        String candidate = baseName + " (Copy)";
        int suffix = 2;
        while (queries.exists(
                "SELECT 1 FROM tournament_templates WHERE retired_at IS NULL AND lower(btrim(name)) = lower(btrim(?))",
                candidate)) {
            candidate = baseName + " (Copy " + suffix++ + ")";
        }
        return candidate;
    }

    private String nextTemplateCode() {
        Long seq = db.queryForObject("SELECT nextval('tournament_template_code_seq')", Long.class);
        return String.format("TPL-%04d", seq == null ? 1L : seq);
    }
}
