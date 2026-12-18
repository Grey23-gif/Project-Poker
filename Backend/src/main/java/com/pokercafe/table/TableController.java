package com.pokercafe.table;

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

@io.swagger.v3.oas.annotations.tags.Tag(name="Table management")
@RestController
@RequestMapping("/api/v1/tables")
@SecurityRequirement(name="bearer")
public class TableController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public TableController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
    }

    public record TableView(UUID id,String label,int capacity,boolean active,int occupied) {}
    public record Create(@NotBlank @Size(max=100) String label,@NotNull @Positive Integer capacity) {}
    public record Edit(@Pattern(regexp="(?s).*\\S.*") @Size(max=100) String label,@Positive Integer capacity,Boolean active) {}
    private static final String FIELDS="t.id,t.label,t.capacity,t.active,(SELECT count(*) FROM table_assignments a WHERE a.table_id=t.id AND released_at IS NULL) AS occupied";
    @GetMapping @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_VIEW'))")
    @io.swagger.v3.oas.annotations.Operation(summary="Table - List with pagination and allowlisted sorting")
    public Page<TableView> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="label") String sort,
            @RequestParam(required=false) String q,@RequestParam(required=false) Boolean active) {
        var args=new ArrayList<Object>();
        return queries.page(TableView.class,FIELDS,"FROM poker_tables t WHERE true"+filter(args,"strpos(lower(t.label),lower(?))>0",q)+filter(args,"t.active=?",active),
                args,page,size,sort,Map.of("label","t.label","capacity","t.capacity"),"t.id");
    }
    @GetMapping("/{id}") @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_VIEW'))")
    @io.swagger.v3.oas.annotations.Operation(summary="Table - Read by identifier")
    public TableView detail(@PathVariable UUID id) { return queries.one(TableView.class,"SELECT "+FIELDS+" FROM poker_tables t WHERE t.id=?",id); }
    @PostMapping @Transactional @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.Operation(summary="Table - Create a record")
    public TableView create(@Valid @RequestBody Create input) {
        UUID id=db.queryForObject("INSERT INTO poker_tables(label,capacity) VALUES(trim(?),?) RETURNING id",UUID.class,input.label,input.capacity);
        audit.record("TABLE_CREATED",actor(),id.toString(),true);
        return detail(id);
    }
    @PatchMapping("/{id}") @Transactional @PreAuthorize("hasRole('ADMIN')")
    @io.swagger.v3.oas.annotations.Operation(summary="Table - Update supplied fields")
    public TableView edit(@PathVariable UUID id,@Valid @RequestBody Edit input) {
        TableView old=queries.one(TableView.class,"SELECT "+FIELDS+" FROM poker_tables t WHERE t.id=? FOR UPDATE",id);
        int highest=db.queryForObject("SELECT coalesce(max(seat_number),0) FROM table_assignments WHERE table_id=? AND released_at IS NULL",Integer.class,id);
        if(highest>0 && (Boolean.FALSE.equals(input.active) || (input.capacity!=null && input.capacity<highest)))
            throw new ConflictException("An occupied seat would become unavailable");
        db.update("UPDATE poker_tables SET label=coalesce(trim(?),label),capacity=coalesce(?,capacity),active=coalesce(?,active) WHERE id=?",
                input.label,input.capacity,input.active,id);
        audit.record("TABLE_UPDATED",actor(),id.toString(),true);
        if(input.active!=null && input.active!=old.active) audit.record("TABLE_STATUS_CHANGED",actor(),id.toString(),true);
        return detail(id);
    }
    @DeleteMapping("/{id}") @Transactional @PreAuthorize("hasRole('ADMIN')") @ResponseStatus(HttpStatus.NO_CONTENT)
    @io.swagger.v3.oas.annotations.Operation(summary="Table - Delete an unused table")
    public void delete(@PathVariable UUID id) {
        queries.one(TableView.class,"SELECT "+FIELDS+" FROM poker_tables t WHERE t.id=? FOR UPDATE",id);
        if(queries.exists("SELECT 1 FROM table_assignments WHERE table_id=?",id))
            throw new ConflictException("Table has assignment history");
        db.update("DELETE FROM poker_tables WHERE id=?",id);
        audit.record("TABLE_DELETED",actor(),id.toString(),true);
    }
}
