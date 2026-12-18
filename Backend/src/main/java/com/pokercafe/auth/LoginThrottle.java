package com.pokercafe.auth;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
public class LoginThrottle {
    private final JdbcTemplate db;
    public LoginThrottle(JdbcTemplate db) { this.db = db; }

    static byte[] digest(String value) {
        try { return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    @Transactional
    public boolean allow(String username, String peer) {
        db.update("DELETE FROM login_limits WHERE bucket IN (SELECT bucket FROM login_limits WHERE expires_at <= now() LIMIT 128 FOR UPDATE SKIP LOCKED)");
        // Lock the peer bucket first on every instance. Limit creation of account buckets per peer.
        return increment("peer:" + peer) <= 120 && increment("user:" + username.toLowerCase(Locale.ROOT)) <= 10;
    }

    private int increment(String key) {
        return db.queryForObject("""
                INSERT INTO login_limits AS l(bucket,attempts,expires_at) VALUES (?,1,now()+interval '10 minutes')
                ON CONFLICT(bucket) DO UPDATE SET
                  attempts=CASE WHEN l.expires_at <= now() THEN 1 ELSE least(l.attempts+1,121) END,
                  expires_at=CASE WHEN l.expires_at <= now() THEN excluded.expires_at ELSE l.expires_at END
                RETURNING attempts
                """, Integer.class, HexFormat.of().formatHex(digest(key)));
    }
}
