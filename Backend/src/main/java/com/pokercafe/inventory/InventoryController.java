package com.pokercafe.inventory;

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

@io.swagger.v3.oas.annotations.tags.Tag(name="Inventory management")
@RestController
@RequestMapping("/api/v1/inventory")
@SecurityRequirement(name="bearer")
public class InventoryController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public InventoryController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
    }

    public record Stock(UUID id,String code,String name,Integer stock) {}
    public record Movement(UUID id,UUID productId,Integer quantityDelta,Integer beforeStock,Integer afterStock,
            String reason,String operation,UUID actorId,java.time.OffsetDateTime createdAt) {}
    public record Input(@NotNull UUID productId,@NotNull Integer quantity,@NotBlank @Size(max=500) String reason) {}
    private static final String FIELDS="id,product_id,quantity_delta,before_stock,after_stock,reason,operation,actor_id,created_at";
    @GetMapping @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Inventory - List with pagination and allowlisted sorting")
    public Page<Stock> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="name") String sort,
            @RequestParam(required=false) String q,@RequestParam(required=false) Integer maxStock) {
        var args=new ArrayList<Object>();
        return queries.page(Stock.class,"id,code,name,stock","FROM products WHERE true"+filter(args,"strpos(lower(code||' '||name),lower(?))>0",q)+filter(args,"stock<=?",maxStock),
                args,page,size,sort,Map.of("name","name","stock","stock","code","code"),"id");
    }
    @GetMapping("/transactions") @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Inventory - Read paginated stock movements")
    public Page<Movement> history(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="createdAt,desc") String sort,
            @RequestParam(required=false) UUID productId,@RequestParam(required=false) String operation,@RequestParam(required=false) String q) {
        var args=new ArrayList<Object>();
        String from="FROM inventory_transactions WHERE true"+filter(args,"product_id=?",productId)+filter(args,"operation=?",operation)
                +filter(args,"strpos(lower(reason),lower(?))>0",q);
        return queries.page(Movement.class,FIELDS,from,args,page,size,sort,Map.of("createdAt","created_at","quantity","quantity_delta"),"id");
    }
    @PostMapping("/receipts") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Inventory - Receive stock with an idempotency key")
    public Movement receive(@RequestHeader("Idempotency-Key") UUID key,@Valid @RequestBody Input input) {
        return move(key,input,"RECEIPT");
    }
    @PostMapping("/adjustments") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Inventory - Apply a signed quantity with an idempotency key")
    public Movement adjust(@RequestHeader("Idempotency-Key") UUID key,@Valid @RequestBody Input input) {
        return move(key,input,"ADJUSTMENT");
    }
    private Movement move(UUID key,Input input,String operation) {
        if(input.quantity==0 || (operation.equals("RECEIPT") && input.quantity<0)) throw new BusinessException("Invalid quantity");
        UUID actor=actor();
        db.queryForList("SELECT pg_advisory_xact_lock(hashtextextended(?,0))",actor.toString()+key);
        var existing=db.queryForList("SELECT id FROM inventory_transactions WHERE actor_id=? AND request_key=?",UUID.class,actor,key);
        if(!existing.isEmpty()) {
            var prior=find(existing.getFirst());
            if(prior.productId.equals(input.productId) && prior.quantityDelta.equals(input.quantity)
                    && prior.operation.equals(operation) && prior.reason.equals(input.reason.strip())) return prior;
            throw new ConflictException("Key already used for another operation");
        }
        var stock=queries.one(Stock.class,"SELECT id,code,name,stock FROM products WHERE id=? FOR UPDATE",input.productId);
        if(stock.stock==null) throw new BusinessException("Inventory is not tracked for this product");
        long after=(long)stock.stock+input.quantity;
        if(after<0 || after>Integer.MAX_VALUE) throw new ConflictException("Stock out of range");
        db.update("UPDATE products SET stock=?,version=version+1 WHERE id=?",after,input.productId);
        UUID id=db.queryForObject("""
                INSERT INTO inventory_transactions(product_id,quantity_delta,before_stock,after_stock,reason,operation,actor_id,request_key)
                VALUES(?,?,?,?,?,?,?,?) RETURNING id
                """,UUID.class,input.productId,input.quantity,stock.stock,after,input.reason.strip(),operation,actor,key);
        audit.record(operation.equals("RECEIPT")?"INVENTORY_RECEIVED":"INVENTORY_ADJUSTED",actor,id.toString(),true);
        return find(id);
    }
    private Movement find(UUID id) { return queries.one(Movement.class,"SELECT "+FIELDS+" FROM inventory_transactions WHERE id=?",id); }
}
