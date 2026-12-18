package com.pokercafe.user;

import com.pokercafe.common.ResourceNotFoundException;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Repository;
import com.pokercafe.common.BusinessException;
import java.nio.charset.StandardCharsets;

@Repository
public class Accounts implements UserDetailsService {
    public record Profile(UUID id, String username, String fullName, String role, List<String> permissions) {}
    private final JdbcTemplate db;
    public Accounts(JdbcTemplate db) { this.db = db; }

    @Override
    public UserDetails loadUserByUsername(String username) {
        return db.query("SELECT id,password_hash,active FROM users WHERE lower(username)=lower(?)",
                (rs,n) -> User.withUsername(rs.getString("id")).password(rs.getString("password_hash"))
                        .disabled(!rs.getBoolean("active")).authorities("LOGIN").build(), username)
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    }

    public Profile profile(UUID id) {
        return db.query("""
                SELECT u.id,u.username,u.full_name,u.role_code,ARRAY(
                  SELECT permission_code FROM role_permissions WHERE role_code=u.role_code ORDER BY permission_code
                ) AS grants FROM users u WHERE u.id=?
                """, (r,n) -> new Profile(id,r.getString("username"),r.getString("full_name"),r.getString("role_code"),
                        List.of((String[])r.getArray("grants").getArray())), id)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Account not found"));
    }

    public void lock(UUID id) {
        if (db.queryForList("SELECT id FROM users WHERE id=? FOR UPDATE",UUID.class,id).isEmpty())
            throw new ResourceNotFoundException("Account not found");
    }

    public static String hash(String password, PasswordEncoder encoder) {
        if (password == null || password.codePointCount(0,password.length()) < 12
                || password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new BusinessException("Use a passphrase of at least 12 characters and at most 72 UTF-8 bytes");
        return encoder.encode(password);
    }
}
