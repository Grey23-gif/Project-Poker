package com.pokercafe.auth;

import com.pokercafe.user.Accounts;
import com.pokercafe.audit.SecurityAudit;
import java.util.UUID;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@ConditionalOnProperty(name="bootstrap.enabled",havingValue="true")
public class AdminBootstrap implements ApplicationRunner {
    private final JdbcTemplate db;
    private final Environment env;
    private final PasswordEncoder encoder;
    private final SecurityAudit audit;
    public AdminBootstrap(JdbcTemplate db,Environment env,PasswordEncoder encoder,SecurityAudit audit) {
        this.db=db; this.env=env; this.encoder=encoder; this.audit=audit;
    }
    @Override @Transactional
    public void run(ApplicationArguments args) {
        db.queryForList("SELECT code FROM roles WHERE code='ADMIN' FOR UPDATE");
        if (Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE role_code='ADMIN')",Boolean.class))) return;
        String username=env.getRequiredProperty("BOOTSTRAP_USERNAME").strip();
        String email=env.getRequiredProperty("BOOTSTRAP_EMAIL").strip();
        if (username.isBlank() || username.length()>80 || email.isBlank() || email.length()>254)
            throw new IllegalArgumentException("Invalid bootstrap account configuration");
        String hash=Accounts.hash(env.getRequiredProperty("BOOTSTRAP_PASSWORD"),encoder);
        UUID id=db.queryForObject("""
                INSERT INTO users(username,password_hash,full_name,email,phone,role_code)
                VALUES (?,?,?,?,'','ADMIN') RETURNING id
                """,UUID.class,username,hash,username,email);
        audit.record("ADMIN_BOOTSTRAPPED",null,id.toString(),true);
    }
}
