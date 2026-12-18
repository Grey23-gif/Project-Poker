package com.pokercafe.player;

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

@io.swagger.v3.oas.annotations.tags.Tag(name="Player management")
@RestController
@RequestMapping("/api/v1/players")
@SecurityRequirement(name="bearer")
public class PlayerController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public PlayerController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
    }

    public record Player(UUID id,String memberCode,String fullName,String phone,boolean active,java.math.BigDecimal balance) {}
    public record Create(@NotNull UUID userId) {}
    public record Edit(@Pattern(regexp="(?s).*\\S.*") @Size(max=150) String fullName,@Pattern(regexp="[+0-9 ()-]{0,32}") String phone,Boolean active) {}
    private static final String FIELDS="u.id,u.id::text AS member_code,u.full_name,u.phone,(u.active AND p.active) AS active,p.balance";
    private static final String FROM=" FROM player_profiles p JOIN users u ON p.user_id=u.id WHERE u.role_code='PLAYER'";

    @GetMapping @PreAuthorize("!hasRole('PLAYER') and hasAuthority('ACCOUNT_VIEW')")
    @io.swagger.v3.oas.annotations.Operation(summary="Player - List with pagination and allowlisted sorting")
    public Page<Player> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="fullName") String sort,
            @RequestParam(required=false) String q,@RequestParam(required=false) Boolean active) {
        var args=new ArrayList<Object>();
        String from=FROM+filter(args,"strpos(lower(u.full_name||' '||u.username||' '||u.email||' '||u.id::text||' '||u.phone),lower(?))>0",q)
                +filter(args,"(u.active AND p.active)=?",active);
        return queries.page(Player.class,FIELDS,from,args,page,size,sort,Map.of("fullName","u.full_name","memberCode","u.id"),"u.id");
    }
    private Player find(UUID id) { return queries.one(Player.class,"SELECT "+FIELDS+FROM+" AND u.id=?",id); }
    @GetMapping("/me") @PreAuthorize("hasRole('PLAYER')")
    @io.swagger.v3.oas.annotations.Operation(summary="Player - Read own membership")
    public Player me() { return find(actor()); }
    @GetMapping("/{id}") @PreAuthorize("(hasRole('PLAYER') and #id.toString()==authentication.name) or (!hasRole('PLAYER') and hasAuthority('ACCOUNT_VIEW'))")
    @io.swagger.v3.oas.annotations.Operation(summary="Player - Read by identifier")
    public Player detail(@PathVariable UUID id) { return find(id); }
    @PostMapping @Transactional @PreAuthorize("hasRole('ADMIN') and hasAuthority('ACCOUNT_MANAGE')") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.Operation(summary="Player - Create a record")
    public Player create(@Valid @RequestBody Create input) {
        if(db.queryForList("SELECT id FROM users WHERE id=? AND role_code='PLAYER' FOR UPDATE",UUID.class,input.userId).isEmpty())
            throw new ResourceNotFoundException("Player account not found");
        db.update("INSERT INTO player_profiles(user_id) VALUES(?)",input.userId);
        audit.record("PLAYER_CREATED",actor(),input.userId.toString(),true);
        return find(input.userId);
    }
    @PatchMapping("/{id}") @Transactional @PreAuthorize("hasRole('ADMIN') and hasAuthority('ACCOUNT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Player - Update supplied fields")
    public Player edit(@PathVariable UUID id,@Valid @RequestBody Edit input) {
        db.update("UPDATE users SET full_name=coalesce(trim(?),full_name),phone=coalesce(?,phone),version=version+1 WHERE id=? AND role_code='PLAYER'",
                input.fullName,input.phone,id);
        db.update("UPDATE player_profiles SET active=coalesce(?,active),version=version+1 WHERE user_id=?",input.active,id);
        var result=find(id);
        audit.record("PLAYER_UPDATED",actor(),id.toString(),true);
        return result;
    }
}
