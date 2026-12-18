package com.pokercafe.user;

import com.pokercafe.common.*;
import com.pokercafe.audit.SecurityAudit;
import static com.pokercafe.common.CoreQueries.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;

@io.swagger.v3.oas.annotations.tags.Tag(name="User management")
@RestController
@RequestMapping("/api/v1/users")
@SecurityRequirement(name="bearer")
public class UserController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public UserController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit,org.springframework.security.crypto.password.PasswordEncoder encoder) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
        this.encoder=encoder;
    }

    private final org.springframework.security.crypto.password.PasswordEncoder encoder;
    public record UserView(UUID id,String username,String fullName,String email,String phone,String avatarUrl,String role,boolean active,java.time.OffsetDateTime createdAt) {}
    private static final String FIELDS="id,username,full_name,email,phone,avatar_url,role_code AS role,active,created_at";
    public record Create(@NotBlank @Size(max=80) String username,@NotBlank @Size(max=150) String fullName,
            @NotBlank @Email @Size(max=254) String email,@NotNull @Pattern(regexp="[+0-9 ()-]{0,32}") String phone,
            @NotBlank @Size(max=72) String password,@NotBlank @Pattern(regexp="ADMIN|CASHIER|PLAYER") String role) {
        @Override public String toString() { return "Create[redacted]"; }
    }
    public record Edit(@Pattern(regexp="(?s).*\\S.*") @Size(max=150) String fullName,@Email @Size(min=1,max=254) String email,
            @Pattern(regexp="[+0-9 ()-]{0,32}") String phone,@Size(max=2048) String avatarUrl) {}

    @GetMapping @PreAuthorize("!hasRole('PLAYER') and hasAuthority('ACCOUNT_VIEW')")
    @io.swagger.v3.oas.annotations.Operation(summary="User - List with pagination and allowlisted sorting")
    public Page<UserView> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="username") String sort,
            @RequestParam(required=false) String q,@RequestParam(required=false) String role,@RequestParam(required=false) Boolean active) {
        var args=new ArrayList<Object>();
        String from="FROM users WHERE true"+filter(args,"strpos(lower(username||' '||full_name||' '||email||' '||phone),lower(?))>0",q)
                +filter(args,"role_code=?",role)+filter(args,"active=?",active);
        return queries.page(UserView.class,FIELDS,from,args,page,size,sort,Map.of("username","username","fullName","full_name","createdAt","created_at"),"id");
    }
    private UserView find(UUID id) { return queries.one(UserView.class,"SELECT "+FIELDS+" FROM users WHERE id=?",id); }

    @GetMapping("/me/profile") @PreAuthorize("isAuthenticated()")
    @io.swagger.v3.oas.annotations.Operation(summary="User - Read own profile")
    public UserView ownProfile() { return find(actor()); }

    @GetMapping("/{id}") @PreAuthorize("#id.toString()==authentication.name or (!hasRole('PLAYER') and hasAuthority('ACCOUNT_VIEW'))")
    @io.swagger.v3.oas.annotations.Operation(summary="User - Read by identifier")
    public UserView detail(@PathVariable UUID id) { return find(id); }

    @PostMapping @Transactional @PreAuthorize("hasRole('ADMIN') and hasAuthority('ACCOUNT_MANAGE')") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.Operation(summary="User - Create a record")
    public UserView create(@Valid @RequestBody Create input) {
        UUID id=db.queryForObject("""
                INSERT INTO users(username,full_name,email,phone,password_hash,role_code)
                VALUES(lower(trim(?)),trim(?),trim(?),?,?,?) RETURNING id
                """,UUID.class,input.username,input.fullName,input.email,input.phone,Accounts.hash(input.password,encoder),input.role);
        if ("PLAYER".equals(input.role)) {
            db.update("INSERT INTO player_profiles(user_id) VALUES(?)",id);
            audit.record("PLAYER_CREATED",actor(),id.toString(),true);
        }
        audit.record("USER_CREATED",actor(),id.toString(),true);
        return find(id);
    }
    @PatchMapping("/{id}") @Transactional @PreAuthorize("hasRole('ADMIN') and hasAuthority('ACCOUNT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="User - Update account contact fields")
    public UserView update(@PathVariable UUID id,@Valid @RequestBody Edit data) { return edit(id,data); }
    @PatchMapping("/me/profile") @Transactional @PreAuthorize("isAuthenticated()")
    @io.swagger.v3.oas.annotations.Operation(summary="User - Update own profile")
    public UserView self(@Valid @RequestBody Edit data) { return edit(actor(),data); }

    private UserView edit(UUID id,Edit data) {
        db.update("""
                UPDATE users SET full_name=coalesce(trim(?),full_name),email=coalesce(trim(?),email),phone=coalesce(?,phone),
                avatar_url=coalesce(?,avatar_url),version=version+1 WHERE id=?
                """,data.fullName,data.email,data.phone,data.avatarUrl,id);
        var result=find(id);
        audit.record("USER_UPDATED",actor(),id.toString(),true);
        return result;
    }
}
