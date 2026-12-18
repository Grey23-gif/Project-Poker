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

@io.swagger.v3.oas.annotations.tags.Tag(name="Category management")
@RestController
@RequestMapping("/api/v1/categories")
@SecurityRequirement(name="bearer")
public class CategoryController {
    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;
    public CategoryController(JdbcTemplate db,CoreQueries queries,SecurityAudit audit) {
        this.db=db;
        this.queries=queries;
        this.audit=audit;
    }

    public record Category(String code,String name,int sortOrder,boolean active) {}
    public record Create(@NotBlank @Pattern(regexp="[A-Z0-9_-]{1,40}") String code,@NotBlank @Size(max=150) String name,@PositiveOrZero Integer sortOrder) {}
    public record Edit(@Pattern(regexp="(?s).*\\S.*") @Size(max=150) String name,@PositiveOrZero Integer sortOrder,Boolean active) {}
    private static final String FIELDS="code,name,sort_order,active";
    @GetMapping @PreAuthorize("hasAnyAuthority('POS_ORDER','POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Category - List with pagination and allowlisted sorting")
    public Page<Category> list(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="sortOrder") String sort,
            @RequestParam(required=false) String q,@RequestParam(required=false) Boolean active) {
        var args=new ArrayList<Object>();
        return queries.page(Category.class,FIELDS,"FROM categories WHERE true"+filter(args,"strpos(lower(code||' '||name),lower(?))>0",q)+filter(args,"active=?",active),
                args,page,size,sort,Map.of("sortOrder","sort_order","name","name","code","code"),"code");
    }
    @GetMapping("/{code}") @PreAuthorize("hasAnyAuthority('POS_ORDER','POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Category - Read by identifier")
    public Category detail(@PathVariable String code) { return queries.one(Category.class,"SELECT "+FIELDS+" FROM categories WHERE code=?",code); }
    @PostMapping @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')") @ResponseStatus(HttpStatus.CREATED)
    @io.swagger.v3.oas.annotations.Operation(summary="Category - Create a record")
    public Category create(@Valid @RequestBody Create input) {
        db.update("INSERT INTO categories(code,name,sort_order) VALUES(?,trim(?),coalesce(?,0))",input.code,input.name,input.sortOrder);
        audit.record("CATEGORY_CREATED",actor(),input.code,true);
        return detail(input.code);
    }
    @PatchMapping("/{code}") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')")
    @io.swagger.v3.oas.annotations.Operation(summary="Category - Update supplied fields")
    public Category edit(@PathVariable String code,@Valid @RequestBody Edit input) {
        db.update("UPDATE categories SET name=coalesce(trim(?),name),sort_order=coalesce(?,sort_order),active=coalesce(?,active) WHERE code=?",
                input.name,input.sortOrder,input.active,code);
        var category=detail(code);
        audit.record("CATEGORY_UPDATED",actor(),code,true);
        return category;
    }
    @DeleteMapping("/{code}") @Transactional @PreAuthorize("hasAuthority('POS_PRODUCT_MANAGE')") @ResponseStatus(HttpStatus.NO_CONTENT)
    @io.swagger.v3.oas.annotations.Operation(summary="Category - Delete an unreferenced category")
    public void delete(@PathVariable String code) {
        queries.one(Category.class,"SELECT "+FIELDS+" FROM categories WHERE code=? FOR UPDATE",code);
        if(queries.exists("SELECT 1 FROM products WHERE category=?",code))
            throw new ConflictException("Category is referenced by products");
        db.update("DELETE FROM categories WHERE code=?",code);
        audit.record("CATEGORY_DELETED",actor(),code,true);
    }
}
