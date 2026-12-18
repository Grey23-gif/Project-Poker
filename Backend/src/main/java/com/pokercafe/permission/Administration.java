package com.pokercafe.permission;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.auth.SessionService;
import com.pokercafe.common.*;
import com.pokercafe.user.Accounts;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Administration {
    private final JdbcTemplate db;
    private final SecurityAudit audit;
    private final SessionService sessions;
    private final Accounts accounts;
    private final PasswordEncoder encoder;

    public Administration(JdbcTemplate db,SecurityAudit audit,SessionService sessions,Accounts accounts,PasswordEncoder encoder) {
        this.db=db; this.audit=audit; this.sessions=sessions; this.accounts=accounts; this.encoder=encoder;
    }

    public List<String> roles() { return db.queryForList("SELECT code FROM roles ORDER BY code",String.class); }
    public List<String> permissions() { return db.queryForList("SELECT code FROM permissions ORDER BY code",String.class); }
    public List<String> grants(String role) {
        requireRole(role);
        return db.queryForList("SELECT permission_code FROM role_permissions WHERE role_code=? ORDER BY permission_code",String.class,role);
    }

    private void requireRole(String role) {
        if (!roles().contains(role)) throw new ResourceNotFoundException("Unknown role");
    }

    private void lockAdmin(UUID actor) {
        db.queryForList("SELECT code FROM roles WHERE code='ADMIN' FOR UPDATE");
        if (!Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE id=? AND active AND role_code='ADMIN')",Boolean.class,actor)))
            throw new AccessDeniedException("Forbidden");
    }

    @Transactional
    public void replace(UUID actor,String role,Set<String> codes) {
        lockAdmin(actor);
        requireRole(role);
        if (role.equals("ADMIN")) throw new ConflictException("Administrator permissions are fixed");
        if (!permissions().containsAll(codes)) throw new BusinessException("Unknown permission");
        db.update("DELETE FROM role_permissions WHERE role_code=?",role);
        for (String code:codes) db.update("INSERT INTO role_permissions(role_code,permission_code) VALUES (?,?)",role,code);
        audit.record("PERMISSION_CHANGED",actor,role,true);
    }

    private void protectLast(UUID id) {
        if (Boolean.TRUE.equals(db.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM users WHERE id=? AND active AND role_code='ADMIN')
                AND NOT EXISTS(SELECT 1 FROM users WHERE id<>? AND active AND role_code='ADMIN')
                """,Boolean.class,id,id))) throw new ConflictException("At least one active administrator is required");
    }

    @Transactional
    public void role(UUID actor, UUID target,String role) {
        lockAdmin(actor); accounts.lock(target); requireRole(role);
        if (!role.equals("ADMIN")) protectLast(target);
        db.update("UPDATE users SET role_code=?,version=version+1 WHERE id=?",role,target);
        if (role.equals("PLAYER")) db.update("INSERT INTO player_profiles(user_id) VALUES (?) ON CONFLICT DO NOTHING",target);
        sessions.revokeAll(actor,target);
        audit.record("ROLE_CHANGED",actor,target.toString(),true);
    }

    @Transactional
    public void status(UUID actor, UUID target,boolean active) {
        lockAdmin(actor); accounts.lock(target);
        if (!active) protectLast(target);
        db.update("UPDATE users SET active=?,version=version+1 WHERE id=?",active,target);
        sessions.revokeAll(actor,target);
        audit.record(active ? "ACCOUNT_UNLOCKED" : "ACCOUNT_LOCKED",actor,target.toString(),true);
    }

    @Transactional
    public void reset(UUID actor,UUID target,String password) {
        lockAdmin(actor); accounts.lock(target);
        db.update("UPDATE users SET password_hash=?,version=version+1 WHERE id=?",Accounts.hash(password,encoder),target);
        sessions.revokeAll(actor,target);
        audit.record("PASSWORD_RESET",actor,target.toString(),true);
    }
}
