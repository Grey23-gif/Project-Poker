package com.pokercafe.product;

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

@io.swagger.v3.oas.annotations.tags.Tag(name="Product management")
@RestController
@RequestMapping("/api/v1/products")
@SecurityRequirement(name="bearer")
public class ProductController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public ProductController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
    }

    public record Product(UUID id,String code,String name,String category,long price,Long costPrice,String description,String imageUrl,boolean available,Integer stock) {}
    private static final String FIELDS="id,code,name,category,price,cost_price,description,image_url,available,stock";
    public record Create(@NotBlank @Size(max=80) String code,@NotBlank @Size(max=150) String name,@NotBlank String category,
            @NotNull @PositiveOrZero Long price,@PositiveOrZero Long costPrice,@Size(max=2000) String description,@Size(max=2048) String imageUrl,Boolean available,Boolean trackInventory) {}
    public record Edit(@Pattern(regexp="(?s).*\\S.*") @Size(max=150) String name,String category,@PositiveOrZero Long price,
            @PositiveOrZero Long costPrice,@Size(max=2000) String description,@Size(max=2048) String imageUrl,Boolean available) {}

    @GetMapping @PreAuthorize("hasAnyAuthority('POS_ORDER','POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Product - List with pagination and allowlisted sorting")
    public Page<Product> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="name") String sort,@RequestParam(required=false) String q,
            @RequestParam(required=false) String category,@RequestParam(required=false) Boolean available,
            @RequestParam(required=false) Integer maxStock) {
        var args=new ArrayList<Object>();
        String from="FROM products WHERE true"+filter(args,"strpos(lower(code||' '||name),lower(?))>0",q)
                +filter(args,"category=?",category)+filter(args,"available=?",available)+filter(args,"stock<=?",maxStock);
        return queries.page(Product.class,FIELDS,from,args,page,size,sort,Map.of("name","name","price","price","code","code","stock","stock"),"id");
    }
    @GetMapping("/{id}") @PreAuthorize("hasAnyAuthority('POS_ORDER','POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Product - Read by identifier")
    public Product detail(@PathVariable UUID id) { return queries.one(Product.class,"SELECT "+FIELDS+" FROM products WHERE id=?",id); }
    private void requireCategory(String code) {
        if (db.queryForList("SELECT code FROM categories WHERE code=? AND active FOR SHARE",String.class,code).isEmpty())
            throw new BusinessException("An active category is required");
    }
    @PostMapping @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.Operation(summary="Product - Create a record")
    public Product create(@Valid @RequestBody Create input) {
        requireCategory(input.category);
        Integer initialStock = Boolean.FALSE.equals(input.trackInventory) ? null : 0;
        UUID id=db.queryForObject("""
                INSERT INTO products(code,name,category,price,cost_price,description,image_url,available,stock)
                VALUES(trim(?),trim(?),?,?,?,?,?,coalesce(?,true),?) RETURNING id
                """,UUID.class,input.code,input.name,input.category,input.price,input.costPrice,input.description,input.imageUrl,input.available,initialStock);
        audit.record("PRODUCT_CREATED",actor(),id.toString(),true);
        return detail(id);
    }
    @PatchMapping("/{id}") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Product - Update supplied fields")
    public Product edit(@PathVariable UUID id,@Valid @RequestBody Edit input) {
        Product old=queries.one(Product.class,"SELECT "+FIELDS+" FROM products WHERE id=? FOR UPDATE",id);
        if(input.category!=null) requireCategory(input.category);
        db.update("""
                UPDATE products SET name=coalesce(trim(?),name),category=coalesce(?,category),price=coalesce(?,price),
                cost_price=coalesce(?,cost_price),description=coalesce(?,description),image_url=coalesce(?,image_url),
                available=coalesce(?,available),version=version+1 WHERE id=?
                """,input.name,input.category,input.price,input.costPrice,input.description,input.imageUrl,input.available,id);
        audit.record("PRODUCT_UPDATED",actor(),id.toString(),true);
        if(input.price!=null && input.price!=old.price) audit.record("PRODUCT_PRICE_CHANGED",actor(),id.toString(),true);
        return detail(id);
    }
    @DeleteMapping("/{id}") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')") @ResponseStatus(HttpStatus.NO_CONTENT)
    @io.swagger.v3.oas.annotations.Operation(summary="Product - Delete an unreferenced product")
    public void delete(@PathVariable UUID id) {
        queries.one(Product.class,"SELECT "+FIELDS+" FROM products WHERE id=? FOR UPDATE",id);
        if(queries.exists("SELECT 1 FROM order_items WHERE product_id=?",id)
                || queries.exists("SELECT 1 FROM inventory_transactions WHERE product_id=?",id))
            throw new ConflictException("Product is referenced by order or inventory history");
        db.update("DELETE FROM products WHERE id=?",id);
        audit.record("PRODUCT_DELETED",actor(),id.toString(),true);
    }
}
