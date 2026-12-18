package com.pokercafe;

import tools.jackson.databind.JsonNode;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Reuse the PostgreSQL container, real bearer login and fixtures of the security suite.
interface CoreApiCases {
    AuthIntegrationTest fixture();
    default JsonNode call(MockHttpServletRequestBuilder req,String token,Object data,int status) throws Exception {
        var f=fixture();
        if(token!=null) f.bearer(req,token);
        if(data!=null) f.body(req,data);
        var response=f.mvc.perform(req).andExpect(status().is(status)).andReturn().getResponse();
        return response.getContentLength()==0 && response.getContentAsByteArray().length==0
                ? f.json.nullNode() : f.json.readTree(response.getContentAsByteArray());
    }
    String ROOT="/api/v1/";
    default String admin() throws Exception {return fixture().login(AuthIntegrationTest.ADMIN).access();}
    default String product(String token) throws Exception {
        return call(post(ROOT+"products"),token,Map.of("code",UUID.randomUUID(),"name","Tea","category","TEA","price",10),201).get("id").asText();
    }
    default int auditCount(String action,String target) {
        return fixture().db.queryForObject("SELECT count(*) FROM audit_logs WHERE action=? AND target=? AND details='{\"result\":\"SUCCESS\"}'::jsonb",
                Integer.class,action,target);
    }

    @Test default void usersAndPlayers() throws Exception {
        var f=fixture(); String token=admin(), name=UUID.randomUUID().toString();
        var data=Map.of("username",name,"password",UUID.randomUUID(),"fullName","Member","email",name+"@example.invalid","phone","0901234567","role","PLAYER");
        String id=call(post(ROOT+"users"),token,data,201).get("id").asText();
        assertEquals(1,auditCount("USER_CREATED",id));
        assertEquals(1,auditCount("PLAYER_CREATED",id));
        // Duplicate username (case-insensitive) and duplicate email (case-insensitive)
        call(post(ROOT+"users"),token,Map.of("username",name.toUpperCase(Locale.ROOT),"password",UUID.randomUUID(),"fullName","Dup","email",name+"-other@example.invalid","phone","0901234568","role","PLAYER"),409);
        call(post(ROOT+"users"),token,Map.of("username",name+"-other","password",UUID.randomUUID(),"fullName","Dup","email",name.toUpperCase(Locale.ROOT)+"@EXAMPLE.INVALID","phone","0901234568","role","PLAYER"),409);
        call(post(ROOT+"users"),token,Map.of("username",""),400);
        call(get(ROOT+"users/"+id),token,null,200);
        call(patch(ROOT+"users/"+id),token,Map.of("fullName","Changed"),200);
        assertEquals(1,auditCount("USER_UPDATED",id));
        var page=call(get(ROOT+"users").param("q","0901234567").param("role","PLAYER").param("size","1"),token,null,200);
        assertEquals(1,page.get("totalElements").asInt());
        assertTrue(page.get("items").get(0).hasNonNull("createdAt"));
        assertFalse(page.toString().contains("password"));
        // Blank search query is ignored rather than matching nothing
        assertTrue(call(get(ROOT+"users").param("q","   "),token,null,200).get("totalElements").asInt()>=1);
        call(get(ROOT+"users").param("sort","bogus"),token,null,422);
        call(post(ROOT+"players"),token,Map.of("userId",id),409);
        call(post(ROOT+"players"),token,Map.of("userId",f.id(f.cashier)),404);
        String legacy=f.id(f.member).toString();
        call(post(ROOT+"players"),token,Map.of("userId",legacy),201);
        assertEquals(1,auditCount("PLAYER_CREATED",legacy));
        String player=f.login(f.member).access();
        call(get(ROOT+"players/me"),player,null,200);
        call(get(ROOT+"players/"+legacy),player,null,200);
        call(get(ROOT+"players/"+id),player,null,403);
        // Resource ownership on users profile
        assertEquals(legacy,call(get(ROOT+"users/me/profile"),player,null,200).get("id").asText());
        assertEquals(legacy,call(get(ROOT+"users/"+legacy),player,null,200).get("id").asText());
        call(get(ROOT+"users/"+id),player,null,403);
        call(patch(ROOT+"users/me/profile"),player,Map.of("fullName","Mine"),200);
        call(patch(ROOT+"users/me/profile"),player,Map.of("role","ADMIN"),400);
        call(patch(ROOT+"players/"+legacy),token,Map.of("balance",90),400);
        var edited=call(patch(ROOT+"players/"+legacy),token,Map.of("active",false),200);
        assertFalse(edited.get("active").asBoolean());
        assertEquals(1,auditCount("PLAYER_UPDATED",legacy));
        call(patch(ROOT+"players/"+UUID.randomUUID()),token,Map.of("active",false),404);
        call(get(ROOT+"players").param("q",legacy).param("active","false"),token,null,200);
    }

    @Test default void catalogLifecycleAndDeletionGuards() throws Exception {
        String token=admin(),code="C"+UUID.randomUUID().toString().replace("-","").toUpperCase(Locale.ROOT);
        var category=Map.of("code",code,"name","Cat "+code);
        call(post(ROOT+"categories"),token,category,201);
        assertEquals(1,auditCount("CATEGORY_CREATED",code));
        call(post(ROOT+"categories"),token,category,409);
        // Case-insensitive duplicate category name
        call(post(ROOT+"categories"),token,Map.of("code",code+"_2","name","  cat "+code.toLowerCase(Locale.ROOT)+" "),409);
        call(post(ROOT+"categories"),token,Map.of("code","bad code","name","Bad"),400);
        call(get(ROOT+"categories/"+code),token,null,200);
        call(get(ROOT+"categories/MISSING_CAT"),token,null,404);
        call(patch(ROOT+"categories/"+code),token,Map.of("sortOrder",17),200);
        assertEquals(1,auditCount("CATEGORY_UPDATED",code));

        var data=Map.of("code",code,"name","Cafe","category",code,"price",9);
        String id=call(post(ROOT+"products"),token,data,201).get("id").asText();
        assertEquals(1,auditCount("PRODUCT_CREATED",id));
        call(post(ROOT+"products"),token,data,409);
        // Case-insensitive SKU uniqueness (V8) & direct stock rejection
        call(post(ROOT+"products"),token,Map.of("code"," "+code.toLowerCase(Locale.ROOT)+" ","name","Cafe 2","category",code,"price",9),409);
        call(post(ROOT+"products"),token,Map.of("code",code+"-S","name","Cafe S","category",code,"price",9,"stock",5),400);
        call(get(ROOT+"products/"+id),token,null,200);
        call(get(ROOT+"products/"+UUID.randomUUID()),token,null,404);
        call(patch(ROOT+"products/"+id),token,Map.of("price",-1),400);
        call(patch(ROOT+"products/"+id),token,Map.of("category","MISSING"),422);
        call(patch(ROOT+"products/"+id),token,Map.of("stock",20),400);
        call(patch(ROOT+"products/"+id),token,Map.of("trackInventory",false),400);
        call(patch(ROOT+"products/"+id),token,Map.of("price",12,"available",false),200);
        assertEquals(0,call(get(ROOT+"products/"+id),token,null,200).get("stock").asInt());
        assertEquals(1,auditCount("PRODUCT_UPDATED",id));
        assertEquals(1,auditCount("PRODUCT_PRICE_CHANGED",id));
        assertEquals(1,call(get(ROOT+"products").param("category",code).param("available","false").param("maxStock","0"),
                token,null,200).get("totalElements").asInt());

        // Multi-page pagination & sorting on products
        String p2=call(post(ROOT+"products"),token,Map.of("code",code+"-B","name","Cafe B","category",code,"price",20),201).get("id").asText();
        String p3=call(post(ROOT+"products"),token,Map.of("code",code+"-C","name","Cafe C","category",code,"price",30,"trackInventory",false),201).get("id").asText();
        assertTrue(call(get(ROOT+"products/"+p3),token,null,200).get("stock").isNull());
        var page0=call(get(ROOT+"products").param("category",code).param("page","0").param("size","2").param("sort","price,desc"),token,null,200);
        var page1=call(get(ROOT+"products").param("category",code).param("page","1").param("size","2").param("sort","price,desc"),token,null,200);
        assertEquals(3,page0.get("totalElements").asInt());
        assertEquals(2,page0.get("items").size());
        assertEquals(1,page1.get("items").size());
        assertEquals(p3,page0.get("items").get(0).get("id").asText());

        // Cannot delete category while referenced by products
        call(delete(ROOT+"categories/"+code),token,null,409);
        // Delete unused products succeeds, then unreferenced category can be deleted
        call(delete(ROOT+"products/"+id),token,null,204);
        assertEquals(1,auditCount("PRODUCT_DELETED",id));
        call(delete(ROOT+"products/"+p2),token,null,204);
        call(delete(ROOT+"products/"+p3),token,null,204);
        call(delete(ROOT+"categories/"+code),token,null,204);
        assertEquals(1,auditCount("CATEGORY_DELETED",code));
        call(get(ROOT+"categories/"+code),token,null,404);
    }

    @Test default void stockTransactionsAreAtomic() throws Exception {
        String token=admin(),id=product(token),key=UUID.randomUUID().toString();
        String receipts=ROOT+"inventory/receipts",adjust=ROOT+"inventory/adjustments";
        var input=Map.of("productId",id,"quantity",5,"reason","delivery");
        var first=call(post(receipts).header("Idempotency-Key",key),token,input,200);
        assertEquals(first,call(post(receipts).header("Idempotency-Key",key),token,input,200));
        // Idempotency key conflict across operation, quantity, and reason
        call(post(adjust).header("Idempotency-Key",key),token,input,409);
        call(post(receipts).header("Idempotency-Key",key),token,Map.of("productId",id,"quantity",6,"reason","delivery"),409);
        call(post(receipts).header("Idempotency-Key",key),token,Map.of("productId",id,"quantity",5,"reason","other"),409);
        // Missing Idempotency-Key and invalid quantities
        call(post(receipts),token,input,400);
        call(post(receipts).header("Idempotency-Key",UUID.randomUUID()),token,Map.of("productId",id,"quantity",-1,"reason","bad"),422);
        call(post(adjust).header("Idempotency-Key",UUID.randomUUID()),token,Map.of("productId",id,"quantity",0,"reason","zero"),422);

        // Transaction rollback verification: failed adjustment leaves stock, inventory_transactions, and audit_logs untouched
        int txBefore=call(get(ROOT+"inventory/transactions").param("productId",id),token,null,200).get("totalElements").asInt();
        int auditBefore=fixture().count("INVENTORY_ADJUSTED");
        call(post(adjust).header("Idempotency-Key",UUID.randomUUID()),token,Map.of("productId",id,"quantity",-99,"reason","too-low"),409);
        assertEquals(5,call(get(ROOT+"products/"+id),token,null,200).get("stock").asInt());
        assertEquals(txBefore,call(get(ROOT+"inventory/transactions").param("productId",id),token,null,200).get("totalElements").asInt());
        assertEquals(auditBefore,fixture().count("INVENTORY_ADJUSTED"));

        // Untracked product (stock == null) cannot be adjusted
        String untracked=call(post(ROOT+"products"),token,Map.of("code",UUID.randomUUID(),"name","Brewed","category","COFFEE","price",25,"trackInventory",false),201).get("id").asText();
        call(post(receipts).header("Idempotency-Key",UUID.randomUUID()),token,Map.of("productId",untracked,"quantity",5,"reason","untracked"),422);

        // Two concurrent threads trying to withdraw 4 from stock=5 -> exactly one 200 and one 409
        var gate=new CyclicBarrier(2);
        Callable<Integer> withdraw=()->{
            gate.await(10,TimeUnit.SECONDS);
            var f=fixture();
            var req=f.bearer(post(adjust).header("Idempotency-Key",UUID.randomUUID()),token);
            f.body(req,Map.of("productId",id,"quantity",-4,"reason","count"));
            return f.mvc.perform(req).andReturn().getResponse().getStatus();
        };
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(withdraw);var b=pool.submit(withdraw);
            assertEquals(Set.of(200,409),Set.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)));
        }
        // Top up stock to 10 so any interleaving of (+3, +5, -2, -1) stays >= 0
        call(post(receipts).header("Idempotency-Key",UUID.randomUUID()),token,Map.of("productId",id,"quantity",9,"reason","topup"),200);
        // Four concurrent mixed receipts/adjustments serialize cleanly with no lost updates
        var mixGate=new CyclicBarrier(4);
        try(var pool=Executors.newFixedThreadPool(4)) {
            List<Future<Integer>> futures=new ArrayList<>();
            for(int delta:List.of(3,5,-2,-1)) {
                futures.add(pool.submit(()->{
                    mixGate.await(10,TimeUnit.SECONDS);
                    var f=fixture();
                    String endpoint=delta>0 ? receipts : adjust;
                    var req=f.bearer(post(endpoint).header("Idempotency-Key",UUID.randomUUID()),token);
                    f.body(req,Map.of("productId",id,"quantity",delta,"reason","concurrent-"+delta));
                    return f.mvc.perform(req).andReturn().getResponse().getStatus();
                }));
            }
            for(var fut:futures) assertEquals(200,fut.get(20,TimeUnit.SECONDS));
        }
        assertEquals(15,call(get(ROOT+"products/"+id),token,null,200).get("stock").asInt());
        assertEquals(7,call(get(ROOT+"inventory/transactions").param("productId",id),token,null,200).get("totalElements").asInt());
        var db=fixture().db;
        assertEquals(7,db.queryForObject("SELECT count(*) FROM audit_logs a JOIN inventory_transactions t ON a.target=t.id::text WHERE t.product_id=? AND a.actor_id=t.actor_id",Integer.class,UUID.fromString(id)));
        var deltas=db.queryForObject("SELECT sum(quantity_delta) FROM inventory_transactions WHERE product_id=?",Integer.class,UUID.fromString(id));
        assertEquals(15,deltas);
        // Referenced product cannot be deleted and inventory history is immutable
        call(delete(ROOT+"products/"+id),token,null,409);
        assertThrows(DataIntegrityViolationException.class,()->db.update("DELETE FROM inventory_transactions WHERE product_id=?",UUID.fromString(id)));
        assertThrows(DataIntegrityViolationException.class,()->db.update("UPDATE inventory_transactions SET reason='tamper' WHERE product_id=?",UUID.fromString(id)));
    }

    @Test default void occupiedTablesAndRoleCoverage() throws Exception {
        var f=fixture();String token=admin(),staff=f.login(f.cashier).access(),player=f.login(f.member).access();
        String label="Table-"+UUID.randomUUID();
        var data=Map.of("label",label,"capacity",4);
        String id=call(post(ROOT+"tables"),token,data,201).get("id").asText();
        assertEquals(1,auditCount("TABLE_CREATED",id));
        call(post(ROOT+"tables"),token,data,409);
        // Case-insensitive table label uniqueness (V8)
        call(post(ROOT+"tables"),token,Map.of("label"," "+label.toLowerCase(Locale.ROOT)+" ","capacity",4),409);
        call(get(ROOT+"tables/"+id),token,null,200);
        call(get(ROOT+"tables/"+UUID.randomUUID()),token,null,404);
        call(patch(ROOT+"tables/"+id),token,Map.of("capacity",0),400);
        call(patch(ROOT+"tables/"+id),token,Map.of("capacity",5),200);
        assertEquals(1,auditCount("TABLE_UPDATED",id));
        UUID uid=f.id(f.member);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES(?)",uid);
        f.db.update("INSERT INTO table_assignments(table_id,seat_number,player_id) VALUES(?,5,?)",UUID.fromString(id),uid);
        call(patch(ROOT+"tables/"+id),token,Map.of("capacity",4),409);
        call(patch(ROOT+"tables/"+id),token,Map.of("active",false),409);
        // Exact boundary capacity=5 succeeds while seat 5 is occupied
        call(patch(ROOT+"tables/"+id),token,Map.of("capacity",5),200);
        // After releasing seat, capacity reduction and deactivation succeed, while delete remains blocked by history
        f.db.update("UPDATE table_assignments SET released_at=now() WHERE table_id=? AND released_at IS NULL",UUID.fromString(id));
        call(patch(ROOT+"tables/"+id),token,Map.of("capacity",3,"active",false),200);
        assertEquals(1,auditCount("TABLE_STATUS_CHANGED",id));
        call(delete(ROOT+"tables/"+id),token,null,409);
        // Unused table can be deleted
        String unusedTable=call(post(ROOT+"tables"),token,Map.of("label","Temp-"+UUID.randomUUID(),"capacity",6),201).get("id").asText();
        call(delete(ROOT+"tables/"+unusedTable),token,null,204);
        assertEquals(1,auditCount("TABLE_DELETED",unusedTable));
        call(get(ROOT+"tables/"+unusedTable),token,null,404);

        for(String group:List.of("users","players","categories","products","inventory","tables")) {
            call(get(ROOT+group),null,null,401);
            call(get(ROOT+group),token,null,200);
            call(get(ROOT+group),player,null,403);
            call(get(ROOT+group),staff,null,group.equals("inventory")?403:200);
        }
        // Cashier cannot mutate accounts, catalog, inventory, or tables
        call(post(ROOT+"users"),staff,Map.of("username","x","password",UUID.randomUUID(),"fullName","X","email","x@e.invalid","phone","0","role","PLAYER"),403);
        call(patch(ROOT+"users/"+uid),staff,Map.of("fullName","X"),403);
        call(post(ROOT+"players"),staff,Map.of("userId",uid),403);
        call(patch(ROOT+"players/"+uid),staff,Map.of("active",false),403);
        call(post(ROOT+"categories"),staff,Map.of("code","STAFF","name","Staff"),403);
        call(delete(ROOT+"categories/TEA"),staff,null,403);
        String prodId=product(token);
        call(post(ROOT+"products"),staff,Map.of("code","STF","name","S","category","TEA","price",10),403);
        call(patch(ROOT+"products/"+prodId),staff,Map.of("price",20),403);
        call(delete(ROOT+"products/"+prodId),staff,null,403);
        call(get(ROOT+"inventory/transactions"),staff,null,403);
        call(post(ROOT+"inventory/receipts").header("Idempotency-Key",UUID.randomUUID()),staff,Map.of("productId",prodId,"quantity",1,"reason","x"),403);
        call(post(ROOT+"inventory/adjustments").header("Idempotency-Key",UUID.randomUUID()),staff,Map.of("productId",prodId,"quantity",1,"reason","x"),403);
        call(post(ROOT+"tables"),staff,data,403);
        call(patch(ROOT+"tables/"+id),staff,Map.of("capacity",6),403);
        call(delete(ROOT+"tables/"+id),staff,null,403);

        // Dynamic permission revocation: removing ACCOUNT_VIEW blocks CASHIER from /users and /players immediately
        var cashierGrants=f.json.readValue(call(get(ROOT+"roles/CASHIER/permissions"),token,null,200).get("codes").toString(),List.class);
        try {
            @SuppressWarnings("unchecked")
            List<String> reduced=((List<String>)cashierGrants).stream().filter(p->!p.equals("ACCOUNT_VIEW")).toList();
            call(put(ROOT+"roles/CASHIER/permissions"),token,Map.of("permissions",reduced),204);
            call(get(ROOT+"users"),staff,null,403);
            call(get(ROOT+"players"),staff,null,403);
            call(get(ROOT+"users/me/profile"),staff,null,200);
        } finally {
            call(put(ROOT+"roles/CASHIER/permissions"),token,Map.of("permissions",cashierGrants),204);
        }
    }
}
