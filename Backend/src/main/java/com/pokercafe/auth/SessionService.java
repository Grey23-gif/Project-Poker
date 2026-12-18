package com.pokercafe.auth;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.security.AccessTokens;
import com.pokercafe.user.Accounts;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SessionService {
    public record Issued(AccessTokens.Access access, String refresh, Instant expires) {
        @Override public String toString() { return "Issued[redacted]"; }
    }
    private record Session(UUID owner, UUID id, boolean live, boolean consumed, Instant expires) {}
    private final JdbcTemplate db;
    private final Accounts accounts;
    private final AuthenticationManager manager;
    private final LoginThrottle throttle;
    private final AccessTokens tokens;
    private final SecurityAudit audit;
    private final PasswordEncoder encoder;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    public SessionService(JdbcTemplate db, Accounts accounts, AuthenticationManager manager, LoginThrottle throttle,
            AccessTokens tokens, SecurityAudit audit, PasswordEncoder encoder, @Value("${REFRESH_TTL:P7D}") Duration ttl) {
        this.db=db; this.accounts=accounts; this.manager=manager; this.throttle=throttle;
        this.tokens=tokens; this.audit=audit; this.encoder=encoder; this.ttl=ttl;
        if (ttl.isNegative() || ttl.isZero()) throw new IllegalArgumentException("Invalid refresh TTL");
    }

    @Transactional(noRollbackFor={AuthFailure.class, AuthFailure.Limited.class})
    public Issued login(String username, String password, String peer) {
        username = username.strip();
        if (!throttle.allow(username,peer)) {
            audit.record("LOGIN_FAILURE",null,"rate-limit",false);
            throw new AuthFailure.Limited();
        }
        var matching=db.queryForList("SELECT id FROM users WHERE lower(username)=lower(?) FOR UPDATE",UUID.class,username);
        UUID user;
        try {
            if (password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
                throw new BadCredentialsException("Invalid credentials");
            var auth = manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(username,password));
            user=UUID.fromString(auth.getName());
        } catch (AuthenticationException ex) {
            audit.record("LOGIN_FAILURE",null,matching.isEmpty() ? "credentials" : matching.get(0).toString(),false);
            throw new AuthFailure();
        }
        Instant expires=Instant.now().plus(ttl);
        UUID session=db.queryForObject("INSERT INTO auth_sessions(user_id,expires_at) VALUES (?,?) RETURNING id",
                UUID.class,user,java.sql.Timestamp.from(expires));
        audit.record("LOGIN_SUCCESS",user,session.toString(),true);
        return issue(user,session,expires);
    }

    private Issued issue(UUID user, UUID session, Instant expires) {
        byte[] bytes=new byte[32];
        random.nextBytes(bytes);
        String raw=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("INSERT INTO refresh_tokens(user_id,session_id,token_digest,expires_at) VALUES (?,?,?,?)",
                user,session,LoginThrottle.digest(raw),java.sql.Timestamp.from(expires));
        return new Issued(tokens.issue(user,session),raw,expires);
    }

    private Session locked(String raw) {
        if (raw == null || !raw.matches("[A-Za-z0-9_-]{43}")) throw new AuthFailure();
        byte[] digest=LoginThrottle.digest(raw);
        UUID owner=db.query("SELECT user_id FROM refresh_tokens WHERE token_digest=? AND session_id IS NOT NULL",
                (r,n)->r.getObject(1,UUID.class),digest).stream().findFirst().orElseThrow(AuthFailure::new);
        accounts.lock(owner);
        return db.query("""
                SELECT s.id, u.active AND s.revoked_at IS NULL AND least(t.expires_at,s.expires_at)>now() AS live,
                       t.revoked_at IS NOT NULL AS consumed, s.expires_at
                FROM refresh_tokens t JOIN auth_sessions s ON s.id=t.session_id JOIN users u ON u.id=s.user_id
                WHERE t.token_digest=?
                """,(r,n)->new Session(owner,r.getObject("id",UUID.class),r.getBoolean("live"),
                        r.getBoolean("consumed"),r.getTimestamp("expires_at").toInstant()),digest)
                .stream().findFirst().orElseThrow(AuthFailure::new);
    }

    @Transactional(noRollbackFor=AuthFailure.class)
    public Issued refresh(String raw) {
        var session=locked(raw);
        if (!session.live) throw new AuthFailure();
        if (session.consumed) {
            revoke(session.owner,session.id);
            audit.record("REFRESH_REUSE",session.owner,session.id.toString(),false);
            throw new AuthFailure();
        }
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE token_digest=?",LoginThrottle.digest(raw));
        audit.record("REFRESH_ROTATED",session.owner,session.id.toString(),true);
        return issue(session.owner,session.id,session.expires);
    }

    @Transactional
    public void logout(String raw) {
        if (raw == null) return;
        var session=locked(raw);
        revoke(session.owner,session.id);
        audit.record("LOGOUT",session.owner,session.id.toString(),true);
    }

    private void revoke(UUID owner, UUID session) {
        db.update("UPDATE auth_sessions SET revoked_at=now() WHERE id=? AND revoked_at IS NULL",session);
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE session_id=? AND revoked_at IS NULL",session);
        audit.record("REFRESH_REVOKED",owner,session.toString(),true);
    }

    @Transactional
    public void revokeAll(UUID actor, UUID user) {
        accounts.lock(user);
        db.update("UPDATE auth_sessions SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL",user);
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL",user);
        audit.record("REFRESH_REVOKED",actor,user.toString(),true);
    }

    @Transactional
    public void logoutAll(UUID user) {
        revokeAll(user,user);
        audit.record("LOGOUT_ALL",user,user.toString(),true);
    }

    @Transactional(noRollbackFor=AuthFailure.class)
    public void changePassword(UUID user, String current, String replacement) {
        accounts.lock(user);
        String hash=db.queryForObject("SELECT password_hash FROM users WHERE id=?",String.class,user);
        if (current.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72 || !encoder.matches(current,hash)) {
            audit.record("PASSWORD_CHANGE",user,user.toString(),false);
            throw new AuthFailure();
        }
        db.update("UPDATE users SET password_hash=?,version=version+1 WHERE id=?",Accounts.hash(replacement,encoder),user);
        revokeAll(user,user);
        audit.record("PASSWORD_CHANGE",user,user.toString(),true);
    }
}
