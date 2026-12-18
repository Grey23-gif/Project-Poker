package com.pokercafe.audit;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class SecurityAudit {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;

    public SecurityAudit(JdbcTemplate db, ObjectMapper mapper) {
        this.db = db;
        this.mapper = mapper;
    }

    public void record(String event, UUID actor, String target, boolean success) {
        String requestId = MDC.get("requestId");
        db.update("""
                INSERT INTO audit_logs(action,actor_id,target,request_id,details)
                VALUES (?,?,?,?,jsonb_build_object('result',cast(? as text)))
                """, event, actor, target, requestId == null ? UUID.randomUUID() : UUID.fromString(requestId),
                success ? "SUCCESS" : "DENIED");
    }

    public void recordDetails(String event, UUID actor, String target, Map<String, ?> details) {
        String requestId = MDC.get("requestId");
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("result", "SUCCESS");
        if (details != null) {
            payload.putAll(details);
        }
        String json;
        try {
            json = mapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize audit details", ex);
        }
        db.update("""
                INSERT INTO audit_logs(action,actor_id,target,request_id,details)
                VALUES (?,?,?,?,cast(? as jsonb))
                """, event, actor, target, requestId == null ? UUID.randomUUID() : UUID.fromString(requestId), json);
    }
}
