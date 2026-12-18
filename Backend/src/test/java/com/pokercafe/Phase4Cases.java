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

interface Phase4Cases {
    AuthIntegrationTest fixture();

    private JsonNode p4Call(MockHttpServletRequestBuilder req, String token, Object data, int status) throws Exception {
        var f = fixture();
        if (token != null) f.bearer(req, token);
        if (data != null) f.body(req, data);
        var res = f.mvc.perform(req).andExpect(status().is(status)).andReturn().getResponse();
        return res.getContentAsByteArray().length == 0 ? f.json.nullNode() : f.json.readTree(res.getContentAsByteArray());
    }

    private String p4Admin() throws Exception { return fixture().login(AuthIntegrationTest.ADMIN).access(); }
    private String p4Root() { return "/api/v1/"; }

    private void closeAnyOpenShift(String token) throws Exception {
        var f = fixture();
        var res = f.mvc.perform(f.bearer(get(p4Root() + "shifts/current"), token)).andReturn().getResponse();
        if (res.getStatus() == 200) {
            String shiftId = f.json.readTree(res.getContentAsByteArray()).get("id").asText();
            // Cancel any pending payment orders in that shift so tests remain isolated.
            var pending = p4Call(get(p4Root() + "orders").param("shiftId", shiftId).param("status", "PENDING_PAYMENT").param("size", "100"), token, null, 200);
            for (JsonNode ord : pending.get("items")) {
                p4Call(post(p4Root() + "orders/" + ord.get("id").asText() + "/cancel"), token, Map.of("reason", "cleanup"), 200);
            }
            p4Call(post(p4Root() + "shifts/" + shiftId + "/close"), token, Map.of("countedCash", 0), 200);
        }
    }

    private String firstShiftTemplate(String token) throws Exception {
        return p4Call(get(p4Root() + "shift-templates"), token, null, 200).get(0).get("id").asText();
    }

    private String createStockedProduct(String token, String codePrefix, long price, int stock) throws Exception {
        String id = p4Call(post(p4Root() + "products"), token,
                Map.of("code", codePrefix + "-" + UUID.randomUUID().toString().substring(0, 8),
                        "name", "Item " + codePrefix, "category", "COFFEE", "price", price), 201).get("id").asText();
        if (stock > 0) {
            p4Call(post(p4Root() + "inventory/receipts").header("Idempotency-Key", UUID.randomUUID()), token,
                    Map.of("productId", id, "quantity", stock, "reason", "seed"), 200);
        }
        return id;
    }

    private String createUntrackedProduct(String token, long price) throws Exception {
        return p4Call(post(p4Root() + "products"), token,
                Map.of("code", "UN-" + UUID.randomUUID().toString().substring(0, 8),
                        "name", "Brewed Special", "category", "COFFEE", "price", price, "trackInventory", false), 201).get("id").asText();
    }

    @Test default void shiftLifecycleReconciliationAndConcurrency() throws Exception {
        var f = fixture();
        String admin = p4Admin(), staff = f.login(f.cashier).access(), player = f.login(f.member).access();
        closeAnyOpenShift(admin);
        String tpl = firstShiftTemplate(admin);

        // Unauthorized / forbidden / validation checks
        p4Call(get(p4Root() + "shifts/current"), null, null, 401);
        p4Call(get(p4Root() + "shifts"), player, null, 403);
        p4Call(post(p4Root() + "shifts/open"), player, Map.of("templateId", tpl, "openingCash", 100000), 403);
        p4Call(post(p4Root() + "shifts/open"), staff, Map.of("templateId", tpl, "openingCash", -1), 400);
        // Reject mass-assigned cashierId
        p4Call(post(p4Root() + "shifts/open"), staff, Map.of("templateId", tpl, "openingCash", 100000, "cashierId", f.id(AuthIntegrationTest.ADMIN)), 400);

        // Concurrent open shift -> exactly one 201 and one 409
        var gate = new CyclicBarrier(2);
        Callable<Integer> openTask = () -> {
            gate.await(10, TimeUnit.SECONDS);
            var req = f.bearer(post(p4Root() + "shifts/open"), staff);
            f.body(req, Map.of("templateId", tpl, "openingCash", 1500000, "notes", "Morning"));
            return f.mvc.perform(req).andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(openTask);
            var b = pool.submit(openTask);
            assertEquals(Set.of(201, 409), Set.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)));
        }

        // Duplicate open shift fails; actor is taken from Security Context
        var current = p4Call(get(p4Root() + "shifts/current"), staff, null, 200);
        String shiftId = current.get("id").asText();
        assertEquals(f.id(f.cashier).toString(), current.get("cashierId").asText());
        p4Call(post(p4Root() + "shifts/open"), admin, Map.of("templateId", tpl, "openingCash", 100000), 409);

        // Create two products, checkout one CASH (with change) and one BANK_TRANSFER (pending blocks close until confirmed)
        String pCash = createStockedProduct(admin, "CF", 35000, 10);
        String pBank = createStockedProduct(admin, "TEA", 50000, 10);

        // Close current shift temporarily? No: test checkout BEFORE shift opens later; first test CASHIER without SHIFT_OPERATE cannot close
        var cashierGrants = f.json.readValue(p4Call(get(p4Root() + "roles/CASHIER/permissions"), admin, null, 200).get("codes").toString(), List.class);
        try {
            @SuppressWarnings("unchecked")
            List<String> noShiftOp = ((List<String>) cashierGrants).stream().filter(p -> !p.equals("SHIFT_OPERATE")).toList();
            p4Call(put(p4Root() + "roles/CASHIER/permissions"), admin, Map.of("permissions", noShiftOp), 204);
            p4Call(post(p4Root() + "shifts/" + shiftId + "/close"), staff, Map.of("countedCash", 1500000), 403);
        } finally {
            p4Call(put(p4Root() + "roles/CASHIER/permissions"), admin, Map.of("permissions", cashierGrants), 204);
        }

        String o1 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pCash, "quantity", 2))), 201)
                .get("order").get("id").asText();
        p4Call(post(p4Root() + "orders/" + o1 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 200); // total 70,000; change 30,000

        String o2 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pBank, "quantity", 1))), 201)
                .get("order").get("id").asText();
        p4Call(post(p4Root() + "orders/" + o2 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "BANK_TRANSFER"), 200);

        // Cannot close shift while an order is PENDING_PAYMENT (never auto-cancelled)
        p4Call(post(p4Root() + "shifts/" + shiftId + "/close"), staff, Map.of("countedCash", 1570000), 409);
        assertEquals("PENDING_PAYMENT", p4Call(get(p4Root() + "orders/" + o2), staff, null, 200).get("order").get("status").asText());

        // Confirm BANK_TRANSFER as Admin
        p4Call(post(p4Root() + "orders/" + o2 + "/payment/confirm").header("Idempotency-Key", UUID.randomUUID()), admin, Map.of(), 200);

        // Live summary checks: cash = 70000, bank = 50000, total = 120000, expectedDrawer = 1570000
        var sum = p4Call(get(p4Root() + "shifts/" + shiftId + "/summary"), staff, null, 200);
        assertEquals(70000L, sum.get("expectedCashSales").asLong());
        assertEquals(50000L, sum.get("expectedBankSales").asLong());
        assertEquals(1570000L, sum.get("expectedCashInDrawer").asLong());
        assertEquals(2L, p4Call(get(p4Root() + "shifts/" + shiftId + "/orders"), staff, null, 200).get("totalElements").asLong());

        // Concurrent close shift -> exactly one 200 and one 409; difference = 1565000 - 1570000 = -5000
        var closeGate = new CyclicBarrier(2);
        Callable<Integer> closeTask = () -> {
            closeGate.await(10, TimeUnit.SECONDS);
            var req = f.bearer(post(p4Root() + "shifts/" + shiftId + "/close"), staff);
            f.body(req, Map.of("countedCash", 1565000, "handoverNotes", "Short 5k"));
            return f.mvc.perform(req).andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(closeTask);
            var b = pool.submit(closeTask);
            assertEquals(Set.of(200, 409), Set.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)));
        }
        var closed = p4Call(get(p4Root() + "shifts/" + shiftId), staff, null, 200);
        assertEquals("CLOSED", closed.get("status").asText());
        assertEquals(-5000L, closed.get("reconciliation").get("difference").asLong());
        assertEquals(70000L, closed.get("reconciliation").get("expectedCashSales").asLong());
        assertEquals(50000L, closed.get("reconciliation").get("expectedBankSales").asLong());

        // Cannot close twice or checkout after shift closed
        p4Call(post(p4Root() + "shifts/" + shiftId + "/close"), admin, Map.of("countedCash", 1565000), 409);
        String draft = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pCash, "quantity", 1))), 201)
                .get("order").get("id").asText();
        p4Call(post(p4Root() + "orders/" + draft + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 35000), 409);

        // Verify audit logs for shift open, close and reconciliation
        assertEquals(3, f.db.queryForObject("SELECT count(*) FROM audit_logs WHERE target=? AND action IN ('SHIFT_OPENED','SHIFT_CLOSED','CASH_RECONCILED')",
                Integer.class, shiftId));
    }

    @Test default void orderLifecyclePricingPermissionsAndPayments() throws Exception {
        var f = fixture();
        String admin = p4Admin(), staff = f.login(f.cashier).access(), player = f.login(f.member).access();
        closeAnyOpenShift(admin);
        String tpl = firstShiftTemplate(admin);
        String shiftId = p4Call(post(p4Root() + "shifts/open"), staff, Map.of("templateId", tpl, "openingCash", 500000), 201).get("id").asText();

        String pTracked = createStockedProduct(admin, "DR", 40000, 5);
        String pUntracked = createUntrackedProduct(admin, 30000);

        // Reject client-supplied pricing/status/cashierId (Mass Assignment prevention)
        p4Call(post(p4Root() + "orders"), staff, Map.of("subtotal", 1), 400);
        p4Call(post(p4Root() + "orders"), staff, Map.of("status", "PAID"), 400);
        p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pTracked, "quantity", 1, "unitPrice", 1))), 400);
        // PLAYER cannot access POS
        p4Call(get(p4Root() + "orders"), player, null, 403);
        p4Call(post(p4Root() + "orders"), player, Map.of(), 403);

        // Discount permission: Cashier <= 15% allowed, > 15% forbidden without POS_DISCOUNT
        p4Call(post(p4Root() + "orders"), staff, Map.of("discountPercent", 20), 403);
        var created = p4Call(post(p4Root() + "orders"), staff, Map.of("discountPercent", 10, "tableLabel", "Bàn 1"), 201);
        String orderId = created.get("order").get("id").asText();

        // Add, update, delete items; server computes subtotal & total
        var added1 = p4Call(post(p4Root() + "orders/" + orderId + "/items"), staff, Map.of("productId", pTracked, "quantity", 2, "notes", "ít đá"), 200);
        String item1 = added1.get("items").get(0).get("id").asText();
        var added2 = p4Call(post(p4Root() + "orders/" + orderId + "/items"), staff, Map.of("productId", pUntracked, "quantity", 1), 200);
        String item2 = added2.get("items").get(1).get("id").asText();
        // Subtotal = 2*40000 + 1*30000 = 110000; 10% discount = 11000 -> total = 99000
        assertEquals(110000L, added2.get("order").get("subtotal").asLong());
        assertEquals(99000L, added2.get("order").get("total").asLong());

        // Update item quantity to 1 -> subtotal 70000, total 63000; then delete & re-add
        var updItem = p4Call(patch(p4Root() + "orders/" + orderId + "/items/" + item1), staff, Map.of("quantity", 1), 200);
        assertEquals(70000L, updItem.get("order").get("subtotal").asLong());
        var delItem = p4Call(delete(p4Root() + "orders/" + orderId + "/items/" + item2), staff, null, 200);
        assertEquals(40000L, delItem.get("order").get("subtotal").asLong());
        p4Call(post(p4Root() + "orders/" + orderId + "/items"), staff, Map.of("productId", pUntracked, "quantity", 1), 200);
        // Total now: (40000 + 30000) * 0.9 = 63000
        p4Call(patch(p4Root() + "orders/" + orderId), staff, Map.of("discountPercent", 25), 403);
        p4Call(patch(p4Root() + "orders/" + orderId), admin, Map.of("discountPercent", 20), 200);
        // 70000 * 0.8 = 56000
        assertEquals(56000L, p4Call(get(p4Root() + "orders/" + orderId), staff, null, 200).get("order").get("total").asLong());

        // Price change policy: changing catalog price blocks stale DRAFT checkout (409), refresh-prices updates draft
        p4Call(patch(p4Root() + "products/" + pTracked), admin, Map.of("price", 45000), 200);
        p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 409);
        var refreshed = p4Call(post(p4Root() + "orders/" + orderId + "/refresh-prices"), staff, null, 200);
        // New subtotal: 45000 + 30000 = 75000; 20% discount -> 60000
        assertEquals(60000L, refreshed.get("order").get("total").asLong());

        // Insufficient cash rejected (422)
        p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 59999), 422);

        // CASH checkout succeeds + Idempotency-Key replay + payload conflict
        String ck = UUID.randomUUID().toString();
        var paid = p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", ck), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 200);
        assertEquals("PAID", paid.get("order").get("status").asText());
        assertEquals(40000L, paid.get("payment").get("changeAmount").asLong());
        assertEquals(paid, p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", ck), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 200));
        // Payload mismatch or different key on paid order -> 409
        p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", ck), staff,
                Map.of("method", "CASH", "amountReceived", 60000), 409);
        p4Call(post(p4Root() + "orders/" + orderId + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 409);

        // Tracked product deducted once (5 -> 4), untracked remains null with zero inventory_transactions
        assertEquals(4, p4Call(get(p4Root() + "products/" + pTracked), admin, null, 200).get("stock").asInt());
        assertTrue(p4Call(get(p4Root() + "products/" + pUntracked), admin, null, 200).get("stock").isNull());
        assertEquals(0, f.db.queryForObject("SELECT count(*) FROM inventory_transactions WHERE product_id=?",
                Integer.class, UUID.fromString(pUntracked)));

        // Paid order is immutable (cannot edit, add item, cancel, or change if catalog price later changes)
        p4Call(patch(p4Root() + "orders/" + orderId), admin, Map.of("notes", "tamper"), 409);
        p4Call(post(p4Root() + "orders/" + orderId + "/items"), admin, Map.of("productId", pTracked, "quantity", 1), 409);
        p4Call(post(p4Root() + "orders/" + orderId + "/cancel"), admin, Map.of(), 409);
        p4Call(patch(p4Root() + "products/" + pTracked), admin, Map.of("price", 99000), 200);
        assertEquals(60000L, p4Call(get(p4Root() + "orders/" + orderId), staff, null, 200).get("order").get("total").asLong());

        // BANK_TRANSFER: QR creation does NOT deduct stock or confirm payment; CASHIER cannot self-confirm (403)
        String bankOrder = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pTracked, "quantity", 2))), 201)
                .get("order").get("id").asText();
        var pending = p4Call(post(p4Root() + "orders/" + bankOrder + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "BANK_TRANSFER"), 200);
        assertEquals("PENDING_PAYMENT", pending.get("order").get("status").asText());
        assertEquals("PENDING", pending.get("payment").get("status").asText());
        assertEquals(4, p4Call(get(p4Root() + "products/" + pTracked), admin, null, 200).get("stock").asInt());
        p4Call(post(p4Root() + "orders/" + bankOrder + "/payment/confirm").header("Idempotency-Key", UUID.randomUUID()), staff, Map.of(), 403);

        // ADMIN confirms bank transfer + idempotent replay
        String confirmKey = UUID.randomUUID().toString();
        var confirmed = p4Call(post(p4Root() + "orders/" + bankOrder + "/payment/confirm").header("Idempotency-Key", confirmKey), admin,
                Map.of("providerReference", "MB-TX-999"), 200);
        assertEquals("PAID", confirmed.get("order").get("status").asText());
        assertEquals("CONFIRMED", confirmed.get("payment").get("status").asText());
        assertEquals(2, p4Call(get(p4Root() + "products/" + pTracked), admin, null, 200).get("stock").asInt());
        assertEquals(confirmed, p4Call(post(p4Root() + "orders/" + bankOrder + "/payment/confirm").header("Idempotency-Key", confirmKey), admin,
                Map.of("providerReference", "MB-TX-999"), 200));
        p4Call(post(p4Root() + "orders/" + bankOrder + "/payment/confirm").header("Idempotency-Key", confirmKey), admin,
                Map.of("providerReference", "OTHER-REF"), 409);

        // Payment history endpoint requires PAYMENT_VIEW (CASHIER 403, ADMIN 200)
        p4Call(get(p4Root() + "payments"), staff, null, 403);
        assertTrue(p4Call(get(p4Root() + "payments").param("shiftId", shiftId), admin, null, 200).get("totalElements").asInt() >= 2);

        // Cancel DRAFT and PENDING_PAYMENT orders; cannot delete payments or finalized orders
        String draftCancel = p4Call(post(p4Root() + "orders"), staff, Map.of(), 201).get("order").get("id").asText();
        assertEquals("CANCELLED", p4Call(post(p4Root() + "orders/" + draftCancel + "/cancel"), staff, Map.of("reason", "changed mind"), 200)
                .get("order").get("status").asText());
        p4Call(post(p4Root() + "orders/" + draftCancel + "/cancel"), staff, Map.of(), 409);

        String pendingCancel = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pTracked, "quantity", 1))), 201)
                .get("order").get("id").asText();
        p4Call(post(p4Root() + "orders/" + pendingCancel + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "BANK_TRANSFER"), 200);
        var cancelledPending = p4Call(post(p4Root() + "orders/" + pendingCancel + "/cancel"), staff, Map.of("reason", "abandoned"), 200);
        assertEquals("CANCELLED", cancelledPending.get("order").get("status").asText());
        assertEquals("CANCELLED", cancelledPending.get("payment").get("status").asText());
        p4Call(post(p4Root() + "orders/" + pendingCancel + "/payment/confirm").header("Idempotency-Key", UUID.randomUUID()), admin, Map.of(), 409);
        assertThrows(DataIntegrityViolationException.class, () -> f.db.update("DELETE FROM payments WHERE order_id=?", UUID.fromString(orderId)));

        // Pagination, filtering & sort allowlist
        p4Call(get(p4Root() + "orders").param("sort", "bogus"), staff, null, 422);
        var page0 = p4Call(get(p4Root() + "orders").param("shiftId", shiftId).param("page", "0").param("size", "2"), staff, null, 200);
        assertEquals(2, page0.get("items").size());
        assertTrue(p4Call(get(p4Root() + "orders").param("shiftId", shiftId).param("paymentMethod", "BANK_TRANSFER").param("status", "PAID"), staff, null, 200)
                .get("totalElements").asInt() >= 1);

        closeAnyOpenShift(admin);
        // Checkout when no shift is open returns 409
        String noShiftDraft = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", pTracked, "quantity", 1))), 201)
                .get("order").get("id").asText();
        p4Call(post(p4Root() + "orders/" + noShiftDraft + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 409);
    }

    @Test default void multiItemRollbackAndConcurrentCheckoutInventoryRaces() throws Exception {
        var f = fixture();
        String admin = p4Admin(), staff = f.login(f.cashier).access();
        closeAnyOpenShift(admin);
        String tpl = firstShiftTemplate(admin);
        p4Call(post(p4Root() + "shifts/open"), staff, Map.of("templateId", tpl, "openingCash", 500000), 201);

        // Multi-item rollback: p1 has stock=5, p2 has stock=1 -> ordering p1(2) + p2(2) fails 409 and leaves p1 untouched at 5
        String p1 = createStockedProduct(admin, "M1", 20000, 5);
        String p2 = createStockedProduct(admin, "M2", 30000, 1);
        String rbOrder = p4Call(post(p4Root() + "orders"), staff,
                Map.of("items", List.of(Map.of("productId", p1, "quantity", 2), Map.of("productId", p2, "quantity", 2))), 201)
                .get("order").get("id").asText();
        int ledgerBefore = f.db.queryForObject("SELECT count(*) FROM inventory_transactions WHERE product_id IN (?,?)",
                Integer.class, UUID.fromString(p1), UUID.fromString(p2));
        int auditBefore = f.count("CHECKOUT_COMPLETED");
        p4Call(post(p4Root() + "orders/" + rbOrder + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff,
                Map.of("method", "CASH", "amountReceived", 100000), 409);
        assertEquals(5, p4Call(get(p4Root() + "products/" + p1), admin, null, 200).get("stock").asInt());
        assertEquals(1, p4Call(get(p4Root() + "products/" + p2), admin, null, 200).get("stock").asInt());
        assertEquals(ledgerBefore, f.db.queryForObject("SELECT count(*) FROM inventory_transactions WHERE product_id IN (?,?)",
                Integer.class, UUID.fromString(p1), UUID.fromString(p2)));
        assertEquals("DRAFT", p4Call(get(p4Root() + "orders/" + rbOrder), staff, null, 200).get("order").get("status").asText());
        assertEquals(auditBefore, f.count("CHECKOUT_COMPLETED"));

        // Race 1: Two concurrent checkouts on the SAME DRAFT order with different keys -> one 200, one 409
        String sameOrder = p4Call(post(p4Root() + "orders"), staff,
                Map.of("items", List.of(Map.of("productId", p1, "quantity", 1))), 201).get("order").get("id").asText();
        var g1 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> t = () -> {
                g1.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + sameOrder + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 20000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var a = pool.submit(t); var b = pool.submit(t);
            assertEquals(Set.of(200, 409), Set.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)));
        }
        assertEquals(4, p4Call(get(p4Root() + "products/" + p1), admin, null, 200).get("stock").asInt());
        assertEquals(1, f.db.queryForObject("SELECT count(*) FROM payments WHERE order_id=?", Integer.class, UUID.fromString(sameOrder)));

        // Race 2: Two DIFFERENT orders concurrently buying the LAST 1 unit of p2 -> one 200, one 409, stock=0
        String d1 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p2, "quantity", 1))), 201).get("order").get("id").asText();
        String d2 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p2, "quantity", 1))), 201).get("order").get("id").asText();
        var g2 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> t1 = () -> {
                g2.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d1 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 30000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> t2 = () -> {
                g2.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d2 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 30000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(t1); var r2 = pool.submit(t2);
            assertEquals(Set.of(200, 409), Set.of(r1.get(20, TimeUnit.SECONDS), r2.get(20, TimeUnit.SECONDS)));
        }
        assertEquals(0, p4Call(get(p4Root() + "products/" + p2), admin, null, 200).get("stock").asInt());

        // Race 3: Concurrent inventory adjustment (-1) vs checkout (qty 1) on stock=1
        String p3 = createStockedProduct(admin, "M3", 15000, 1);
        String d3 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p3, "quantity", 1))), 201).get("order").get("id").asText();
        var g3 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> adj = () -> {
                g3.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "inventory/adjustments").header("Idempotency-Key", UUID.randomUUID()), admin);
                f.body(req, Map.of("productId", p3, "quantity", -1, "reason", "race"));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> chk = () -> {
                g3.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d3 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 15000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(adj); var r2 = pool.submit(chk);
            assertEquals(Set.of(200, 409), Set.of(r1.get(20, TimeUnit.SECONDS), r2.get(20, TimeUnit.SECONDS)));
        }
        assertEquals(0, p4Call(get(p4Root() + "products/" + p3), admin, null, 200).get("stock").asInt());

        // Race 4: Concurrent cancel vs checkout on the same order -> one 200, one 409
        String d4 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p1, "quantity", 1))), 201).get("order").get("id").asText();
        var g4 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> cancel = () -> {
                g4.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d4 + "/cancel"), staff);
                f.body(req, Map.of("reason", "race"));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> chk = () -> {
                g4.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d4 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 20000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(cancel); var r2 = pool.submit(chk);
            assertEquals(Set.of(200, 409), Set.of(r1.get(20, TimeUnit.SECONDS), r2.get(20, TimeUnit.SECONDS)));
        }

        // Race 5: Concurrent addItem vs checkout on the same order -> serialized cleanly (200+200 or 200+409)
        String d5 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p1, "quantity", 1))), 201).get("order").get("id").asText();
        var g5 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> add = () -> {
                g5.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d5 + "/items"), staff);
                f.body(req, Map.of("productId", p1, "quantity", 1));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> chk = () -> {
                g5.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d5 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 40000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(add); var r2 = pool.submit(chk);
            int s1 = r1.get(20, TimeUnit.SECONDS), s2 = r2.get(20, TimeUnit.SECONDS);
            assertTrue((s1 == 200 && s2 == 200) || Set.of(200, 409).equals(Set.of(s1, s2)));
            var d5After = p4Call(get(p4Root() + "orders/" + d5), staff, null, 200);
            assertEquals(d5After.get("order").get("total").asLong(), d5After.get("payment").get("orderTotal").asLong());
        }
        // Checkout vs Close Shift race
        String shiftId = p4Call(get(p4Root() + "shifts/current"), staff, null, 200).get("id").asText();
        String d6 = p4Call(post(p4Root() + "orders"), staff, Map.of("items", List.of(Map.of("productId", p1, "quantity", 1))), 201).get("order").get("id").asText();
        var g6 = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> close = () -> {
                g6.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "shifts/" + shiftId + "/close"), staff);
                f.body(req, Map.of("countedCash", 500000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> chk = () -> {
                g6.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "orders/" + d6 + "/checkout").header("Idempotency-Key", UUID.randomUUID()), staff);
                f.body(req, Map.of("method", "CASH", "amountReceived", 20000));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(close); var r2 = pool.submit(chk);
            int sc = r1.get(20, TimeUnit.SECONDS), sk = r2.get(20, TimeUnit.SECONDS);
            assertEquals(200, sc);
            assertTrue(sk == 200 || sk == 409);
            // If checkout succeeded before close, reconciliation MUST include that order's total!
            var shiftAfter = p4Call(get(p4Root() + "shifts/" + shiftId), staff, null, 200);
            long expectedSum = p4Call(get(p4Root() + "shifts/" + shiftId + "/summary"), staff, null, 200).get("expectedCashSales").asLong();
            assertEquals(expectedSum, shiftAfter.get("reconciliation").get("expectedCashSales").asLong());
        }
    }

    @Test default void tableSeatAssignmentsAndConcurrency() throws Exception {
        var f = fixture();
        String admin = p4Admin(), staff = f.login(f.cashier).access(), player = f.login(f.member).access();
        String p2Name = f.create("PLAYER");
        UUID player1 = f.id(f.member), player2 = f.id(p2Name);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES(?) ON CONFLICT DO NOTHING", player1);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES(?) ON CONFLICT DO NOTHING", player2);

        String t1 = p4Call(post(p4Root() + "tables"), admin, Map.of("label", "S1-" + UUID.randomUUID(), "capacity", 4), 201).get("id").asText();
        String t2 = p4Call(post(p4Root() + "tables"), admin, Map.of("label", "S2-" + UUID.randomUUID(), "capacity", 4), 201).get("id").asText();

        // Authorization & validation
        p4Call(post(p4Root() + "tables/" + t1 + "/assignments"), player, Map.of("playerId", player1, "seatNumber", 1), 403);
        p4Call(post(p4Root() + "tables/" + t1 + "/assignments"), staff, Map.of("playerId", player1, "seatNumber", 5), 422);

        // Assign player1 to seat 1
        var a1 = p4Call(post(p4Root() + "tables/" + t1 + "/assignments"), staff, Map.of("playerId", player1, "seatNumber", 1), 201);
        String a1Id = a1.get("id").asText();
        assertEquals(1, f.db.queryForObject("SELECT count(*) FROM audit_logs WHERE action='TABLE_ASSIGNED' AND target=?", Integer.class, a1Id));

        // Duplicate seat (409) and duplicate seated player (409)
        p4Call(post(p4Root() + "tables/" + t1 + "/assignments"), staff, Map.of("playerId", player2, "seatNumber", 1), 409);
        p4Call(post(p4Root() + "tables/" + t2 + "/assignments"), staff, Map.of("playerId", player1, "seatNumber", 2), 409);

        // Concurrent assignment of two players to the same seat -> one 201, one 409
        String p3Name = f.create("PLAYER");
        UUID player3 = f.id(p3Name);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES(?) ON CONFLICT DO NOTHING", player3);
        var seatGate = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> s2 = () -> {
                seatGate.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "tables/" + t1 + "/assignments"), staff);
                f.body(req, Map.of("playerId", player2, "seatNumber", 2));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            Callable<Integer> s3 = () -> {
                seatGate.await(10, TimeUnit.SECONDS);
                var req = f.bearer(post(p4Root() + "tables/" + t1 + "/assignments"), staff);
                f.body(req, Map.of("playerId", player3, "seatNumber", 2));
                return f.mvc.perform(req).andReturn().getResponse().getStatus();
            };
            var r1 = pool.submit(s2); var r2 = pool.submit(s3);
            assertEquals(Set.of(201, 409), Set.of(r1.get(20, TimeUnit.SECONDS), r2.get(20, TimeUnit.SECONDS)));
        }

        // Transfer player1 from t1:1 to t2:3, then release
        var transferred = p4Call(post(p4Root() + "assignments/" + a1Id + "/transfer"), staff,
                Map.of("targetTableId", t2, "seatNumber", 3), 200);
        String transferredId = transferred.get("id").asText();
        assertEquals(t2, transferred.get("tableId").asText());
        assertEquals(3, transferred.get("seatNumber").asInt());
        assertEquals(1, f.db.queryForObject("SELECT count(*) FROM audit_logs WHERE action='TABLE_TRANSFERRED' AND target=?", Integer.class, transferredId));
        // Old seat 1 on t1 is now free; only seat 2 remains active on t1
        var t1Seats = p4Call(get(p4Root() + "tables/" + t1 + "/assignments"), staff, null, 200);
        assertEquals(1, t1Seats.size());
        assertEquals(2, t1Seats.get(0).get("seatNumber").asInt());

        var released = p4Call(post(p4Root() + "assignments/" + transferredId + "/release"), staff, null, 200);
        assertFalse(released.get("releasedAt").isNull());
        assertEquals(1, f.db.queryForObject("SELECT count(*) FROM audit_logs WHERE action='TABLE_RELEASED' AND target=?", Integer.class, transferredId));
        p4Call(post(p4Root() + "assignments/" + transferredId + "/release"), staff, null, 409);
    }
}
