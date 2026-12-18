package com.pokercafe;

import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

interface Phase6Cases {
    AuthIntegrationTest fixture();

    private JsonNode p6Call(MockHttpServletRequestBuilder req, String token, Object data, int status) throws Exception {
        var f = fixture();
        if (token != null) f.bearer(req, token);
        if (data != null) f.body(req, data);
        var res = f.mvc.perform(req).andExpect(status().is(status)).andReturn().getResponse();
        return res.getContentAsByteArray().length == 0 ? f.json.nullNode() : f.json.readTree(res.getContentAsByteArray());
    }

    private void p6Status(MockHttpServletRequestBuilder req, String token, int status) throws Exception {
        var f = fixture();
        if (token != null) f.bearer(req, token);
        f.mvc.perform(req).andExpect(status().is(status));
    }

    private String p6Admin() throws Exception { return fixture().login(AuthIntegrationTest.ADMIN).access(); }

    private void closeShiftIfOpen(String token) throws Exception {
        var f = fixture();
        var res = f.mvc.perform(f.bearer(get("/api/v1/shifts/current"), token)).andReturn().getResponse();
        if (res.getStatus() == 200) {
            String shiftId = f.json.readTree(res.getContentAsByteArray()).get("id").asText();
            var pending = p6Call(get("/api/v1/orders").param("shiftId", shiftId).param("status", "PENDING_PAYMENT").param("size", "100"),
                    token, null, 200);
            for (JsonNode ord : pending.get("items")) {
                p6Call(post("/api/v1/orders/" + ord.get("id").asText() + "/cancel"), token, Map.of("reason", "p6 cleanup"), 200);
            }
            p6Call(post("/api/v1/shifts/" + shiftId + "/close"), token, Map.of("countedCash", 0), 200);
        }
    }

    @Test default void emptyWindowValidationGuardsAndExplainPlans() throws Exception {
        String admin = p6Admin();

        // Empty historical window must return real 0 / empty arrays and never throw or return mock values
        JsonNode revEmpty = p6Call(get("/api/v1/reports/revenue")
                .param("fromDate", "1999-01-01").param("toDate", "1999-01-07"), admin, null, 200);
        assertEquals(0L, revEmpty.get("netRevenue").asLong());
        assertEquals(0L, revEmpty.get("paidOrderCount").asLong());
        assertEquals("NO_CHANGE", revEmpty.get("comparison").get("comparisonStatus").asText());

        JsonNode trendEmpty = p6Call(get("/api/v1/reports/revenue/trend")
                .param("fromDate", "1999-01-01").param("toDate", "1999-01-03").param("groupBy", "DAY"), admin, null, 200);
        assertEquals(3, trendEmpty.get("series").size());
        assertEquals(0L, trendEmpty.get("totalNetRevenue").asLong());

        JsonNode catEmpty = p6Call(get("/api/v1/reports/revenue/by-category")
                .param("fromDate", "1999-01-01").param("toDate", "1999-01-07"), admin, null, 200);
        assertEquals(0, catEmpty.get("categories").size());

        // Validation guards against bad dates, excessive range, invalid groupBy/sort/paymentMethod
        p6Call(get("/api/v1/reports/revenue").param("fromDate", "2026-11-20").param("toDate", "2026-11-10"), admin, null, 422);
        p6Call(get("/api/v1/reports/revenue").param("fromDate", "2025-01-01").param("toDate", "2026-06-01"), admin, null, 422);
        p6Call(get("/api/v1/reports/revenue/trend").param("groupBy", "YEAR"), admin, null, 422);
        p6Call(get("/api/v1/reports/revenue").param("paymentMethod", "CRYPTO"), admin, null, 422);
        p6Call(get("/api/v1/reports/products").param("sort", "DROP TABLE orders;"), admin, null, 422);
        p6Call(get("/api/v1/reports/inventory").param("lowStockThreshold", "0"), admin, null, 422);

        // Verify EXPLAIN ANALYZE executes cleanly for core reporting aggregation queries
        var plan = fixture().db.queryForList("""
                EXPLAIN (ANALYZE, FORMAT TEXT)
                SELECT p.method, COUNT(o.id), COALESCE(SUM(o.total), 0)
                FROM orders o
                JOIN payments p ON p.order_id = o.id
                WHERE o.status IN ('PAID', 'COMPLETED') AND p.status = 'CONFIRMED'
                GROUP BY p.method
                """, String.class);
        assertFalse(plan.isEmpty());
        assertTrue(String.join("\n", plan).contains("Execution Time"));
    }

    @Test default void revenueReconciliationTimezoneBoundaryDiscountAndHistoricalPricing() throws Exception {
        var f = fixture();
        String admin = p6Admin(), cashier = f.login(f.cashier).access();
        closeShiftIfOpen(admin);
        try {
            String tplId = p6Call(get("/api/v1/shift-templates"), admin, null, 200).get(0).get("id").asText();
            String shiftId = p6Call(post("/api/v1/shifts/open"), cashier,
                    Map.of("templateId", tplId, "openingCash", 500_000L, "notes", "Phase 6 shift"), 201).get("id").asText();

            // Create two products in distinct categories (COFFEE vs SNACK) & stock
            String coffeeId = p6Call(post("/api/v1/products"), admin,
                    Map.of("code", "P6-COF-" + UUID.randomUUID().toString().substring(0, 6),
                            "name", "P6 Coffee", "category", "COFFEE", "price", 100_000L), 201).get("id").asText();
            String snackId = p6Call(post("/api/v1/products"), admin,
                    Map.of("code", "P6-SNK-" + UUID.randomUUID().toString().substring(0, 6),
                            "name", "P6 Snack", "category", "SNACK", "price", 50_000L), 201).get("id").asText();
            p6Call(post("/api/v1/inventory/receipts").header("Idempotency-Key", UUID.randomUUID()), admin,
                    Map.of("productId", coffeeId, "quantity", 20, "reason", "p6 stock"), 200);
            p6Call(post("/api/v1/inventory/receipts").header("Idempotency-Key", UUID.randomUUID()), admin,
                    Map.of("productId", snackId, "quantity", 20, "reason", "p6 stock"), 200);

            // Order 1: subtotal 150,000, discount 10% -> total 135,000 CASH (amountReceived 200,000 -> change 65,000)
            String ord1 = p6Call(post("/api/v1/orders"), cashier, Map.of(
                    "tableLabel", "T-P6-1", "customerName", "=CMD|'/C calc'!A0", "discountPercent", 10,
                    "items", List.of(
                            Map.of("productId", coffeeId, "quantity", 1),
                            Map.of("productId", snackId, "quantity", 1))), 201).get("order").get("id").asText();
            p6Call(post("/api/v1/orders/" + ord1 + "/checkout").header("Idempotency-Key", UUID.randomUUID()),
                    cashier, Map.of("method", "CASH", "amountReceived", 200_000L), 200);

            // Change coffee catalog price AFTER order 1 paid -> historical sales report MUST keep 100,000 unit price
            p6Call(patch("/api/v1/products/" + coffeeId), admin, Map.of("price", 999_000L), 200);

            // Order 2: BANK_TRANSFER confirmed -> 50,000
            String ord2 = p6Call(post("/api/v1/orders"), cashier, Map.of(
                    "tableLabel", "T-P6-2", "customerName", "Bank Customer",
                    "items", List.of(Map.of("productId", snackId, "quantity", 1))), 201).get("order").get("id").asText();
            p6Call(post("/api/v1/orders/" + ord2 + "/checkout").header("Idempotency-Key", UUID.randomUUID()),
                    cashier, Map.of("method", "BANK_TRANSFER"), 200);
            p6Call(post("/api/v1/orders/" + ord2 + "/payment/confirm").header("Idempotency-Key", UUID.randomUUID()),
                    admin, Map.of(), 200);

            // Order 3: PENDING_PAYMENT (must NOT count toward revenue!)
            String ord3 = p6Call(post("/api/v1/orders"), cashier, Map.of(
                    "items", List.of(Map.of("productId", snackId, "quantity", 1))), 201).get("order").get("id").asText();
            p6Call(post("/api/v1/orders/" + ord3 + "/checkout").header("Idempotency-Key", UUID.randomUUID()),
                    cashier, Map.of("method", "BANK_TRANSFER"), 200);

            // Order 4: PENDING_PAYMENT -> CANCELLED (linked to shiftId) & Order 5: DRAFT (neither counts!)
            String ord4 = p6Call(post("/api/v1/orders"), cashier, Map.of(
                    "items", List.of(Map.of("productId", snackId, "quantity", 2))), 201).get("order").get("id").asText();
            p6Call(post("/api/v1/orders/" + ord4 + "/checkout").header("Idempotency-Key", UUID.randomUUID()),
                    cashier, Map.of("method", "BANK_TRANSFER"), 200);
            p6Call(post("/api/v1/orders/" + ord4 + "/cancel"), cashier, Map.of("reason", "changed mind"), 200);
            p6Call(post("/api/v1/orders"), cashier, Map.of(
                    "items", List.of(Map.of("productId", snackId, "quantity", 3))), 201);

            // Authoritative shift revenue check: 135,000 CASH + 50,000 BANK = 185,000 total (NOT 200,000 tendered, NOT openingCash 500,000, NOT ord3/ord4/ord5!)
            JsonNode shiftRev = p6Call(get("/api/v1/reports/revenue").param("shiftId", shiftId), admin, null, 200);
            assertEquals(185_000L, shiftRev.get("netRevenue").asLong());
            assertEquals(200_000L, shiftRev.get("grossSales").asLong());
            assertEquals(15_000L, shiftRev.get("discountAmount").asLong());
            assertEquals(135_000L, shiftRev.get("cashRevenue").asLong());
            assertEquals(50_000L, shiftRev.get("bankRevenue").asLong());
            assertEquals(2L, shiftRev.get("paidOrderCount").asLong());
            assertEquals(1L, shiftRev.get("pendingOrderCount").asLong());
            assertEquals(1L, shiftRev.get("cancelledOrderCount").asLong());

            // Cross-API reconciliation on shiftId: category sum == revenue == payments == trend
            JsonNode shiftCat = p6Call(get("/api/v1/reports/revenue/by-category").param("shiftId", shiftId), admin, null, 200);
            long catSum = 0;
            for (JsonNode c : shiftCat.get("categories")) catSum += c.get("netRevenue").asLong();
            assertEquals(185_000L, catSum);
            assertEquals(185_000L, shiftCat.get("totalNetRevenue").asLong());

            JsonNode shiftPay = p6Call(get("/api/v1/reports/payments").param("shiftId", shiftId), admin, null, 200);
            assertEquals(185_000L, shiftPay.get("confirmedTotalAmount").asLong());
            assertEquals(50_000L, shiftPay.get("pendingPayments").get("totalAmount").asLong());

            // CSV Export + CSV Formula Injection Prevention check on shiftId
            var csvRes = f.mvc.perform(f.bearer(get("/api/v1/reports/revenue/export").param("shiftId", shiftId), admin))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "text/csv;charset=UTF-8"))
                    .andReturn().getResponse().getContentAsByteArray();
            String csvText = new String(csvRes, 3, csvRes.length - 3, StandardCharsets.UTF_8);
            assertTrue(csvText.contains("'=CMD|'/C calc'!A0"));
            assertTrue(csvText.contains("135000"));
            assertTrue(csvText.contains("50000"));

            // Historical timezone boundary check: 2025-05-10 23:59:59 VN (16:59:59Z) vs 2025-05-11 00:00:00 VN (17:00:00Z)
            UUID cashierId = f.id(f.cashier);
            insertHistoricalPaidOrder(UUID.fromString(coffeeId), cashierId, "P6-TZ-A", 101L,
                    Timestamp.from(Instant.parse("2025-05-10T16:59:59Z")));
            insertHistoricalPaidOrder(UUID.fromString(snackId), cashierId, "P6-TZ-B", 202L,
                    Timestamp.from(Instant.parse("2025-05-10T17:00:00Z")));

            JsonNode day10 = p6Call(get("/api/v1/reports/revenue")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-10"), admin, null, 200);
            assertEquals(101L, day10.get("netRevenue").asLong());
            JsonNode day11 = p6Call(get("/api/v1/reports/revenue")
                    .param("fromDate", "2025-05-11").param("toDate", "2025-05-11"), admin, null, 200);
            assertEquals(202L, day11.get("netRevenue").asLong());

            // Cross-API reconciliation across full 2025-05-10..2025-05-11 (WEEK & MONTH grouping too)
            JsonNode spanSummary = p6Call(get("/api/v1/reports/revenue")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-11"), admin, null, 200);
            assertEquals(303L, spanSummary.get("netRevenue").asLong());
            JsonNode weekTrend = p6Call(get("/api/v1/reports/revenue/trend")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-11").param("groupBy", "WEEK"), admin, null, 200);
            assertEquals(303L, weekTrend.get("totalNetRevenue").asLong());
            JsonNode monthTrend = p6Call(get("/api/v1/reports/revenue/trend")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-11").param("groupBy", "MONTH"), admin, null, 200);
            assertEquals(303L, monthTrend.get("totalNetRevenue").asLong());
            JsonNode spanProducts = p6Call(get("/api/v1/reports/products")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-11"), admin, null, 200);
            assertEquals(303L, spanProducts.get("totalNetRevenue").asLong());
            JsonNode spanCategories = p6Call(get("/api/v1/reports/revenue/by-category")
                    .param("fromDate", "2025-05-10").param("toDate", "2025-05-11"), admin, null, 200);
            assertEquals(303L, spanCategories.get("totalNetRevenue").asLong());
        } finally {
            closeShiftIfOpen(admin);
        }
    }

    private void insertHistoricalPaidOrder(UUID productId, UUID cashierId, String number, long unitPrice, Timestamp paidAt) {
        var f = fixture();
        UUID orderId = f.db.queryForObject("""
                INSERT INTO orders(number, cashier_id, subtotal, discount_percent, status)
                VALUES (?, ?, ?, 0, 'DRAFT') RETURNING id
                """, UUID.class, number, cashierId, unitPrice);
        f.db.update("""
                INSERT INTO order_items(order_id, product_id, product_name, unit_price, quantity)
                VALUES (?, ?, ?, ?, 1)
                """, orderId, productId, "Item-" + number, unitPrice);
        f.db.update("UPDATE orders SET status = 'PAID', paid_at = ? WHERE id = ?", paidAt, orderId);
        f.db.update("""
                INSERT INTO payments(order_id, method, status, amount_received, change_amount, confirmed_at, created_by, confirmed_by)
                VALUES (?, 'CASH', 'CONFIRMED', ?, 0, ?, ?, ?)
                """, orderId, unitPrice, paidAt, cashierId, cashierId);
    }

    @Test default void shiftProductInventoryTournamentPlayerAndPointReports() throws Exception {
        var f = fixture();
        String admin = p6Admin(), cashier = f.login(f.cashier).access();
        closeShiftIfOpen(admin);

        // Untracked product (stock=NULL) vs Zero stock vs Low stock
        String untrackedCode = "UN-" + UUID.randomUUID().toString().substring(0, 6);
        String zeroCode = "ZR-" + UUID.randomUUID().toString().substring(0, 6);
        String lowCode = "LW-" + UUID.randomUUID().toString().substring(0, 6);
        p6Call(post("/api/v1/products"), admin, Map.of(
                "code", untrackedCode, "name", "Untracked Drink", "category", "COFFEE", "price", 30000L, "trackInventory", false), 201);
        p6Call(post("/api/v1/products"), admin, Map.of(
                "code", zeroCode, "name", "Out Stock Snack", "category", "SNACK", "price", 20000L, "trackInventory", true), 201);
        String lowId = p6Call(post("/api/v1/products"), admin, Map.of(
                "code", lowCode, "name", "Low Stock Tea", "category", "TEA", "price", 25000L, "trackInventory", true), 201)
                .get("id").asText();
        p6Call(post("/api/v1/inventory/receipts").header("Idempotency-Key", UUID.randomUUID()), admin,
                Map.of("productId", lowId, "quantity", 4, "reason", "low batch"), 200);

        JsonNode invUntracked = p6Call(get("/api/v1/reports/inventory").param("q", untrackedCode), admin, null, 200);
        assertEquals("UNTRACKED", invUntracked.get("items").get("items").get(0).get("stockStatus").asText());
        assertFalse(invUntracked.get("items").get("items").get(0).get("trackInventory").asBoolean());

        JsonNode invLow = p6Call(get("/api/v1/reports/inventory")
                .param("q", lowCode).param("lowStockThreshold", "5"), admin, null, 200);
        assertEquals("LOW_STOCK", invLow.get("items").get("items").get(0).get("stockStatus").asText());

        JsonNode invMovements = p6Call(get("/api/v1/reports/inventory/movements")
                .param("productId", lowId).param("operation", "RECEIPT"), admin, null, 200);
        assertEquals(1L, invMovements.get("totalElements").asLong());

        // Shift report (open provisional -> closed reconciled)
        String tplId = p6Call(get("/api/v1/shift-templates"), admin, null, 200).get(0).get("id").asText();
        String shiftId = p6Call(post("/api/v1/shifts/open"), cashier,
                Map.of("templateId", tplId, "openingCash", 300_000L), 201).get("id").asText();
        try {
            JsonNode openShifts = p6Call(get("/api/v1/reports/shifts").param("status", "OPEN"), admin, null, 200);
            assertEquals(1, openShifts.get("shifts").get("items").size());
            assertFalse(openShifts.get("shifts").get("items").get(0).get("reconciled").asBoolean());
            assertTrue(openShifts.get("shifts").get("items").get(0).get("countedCash").isNull());
        } finally {
            p6Call(post("/api/v1/shifts/" + shiftId + "/close"), cashier, Map.of("countedCash", 300_000L), 200);
        }
        JsonNode closedShifts = p6Call(get("/api/v1/reports/shifts").param("status", "CLOSED").param("size", "50"), admin, null, 200);
        assertTrue(closedShifts.get("shifts").get("totalElements").asLong() >= 1);

        // Tournament report, participant privacy & point ledger reconciliation
        JsonNode tourReport = p6Call(get("/api/v1/reports/tournaments"), admin, null, 200);
        assertTrue(tourReport.get("summary").has("resetHistorySessions"));
        assertTrue(tourReport.get("summary").has("totalApprovedPoints"));

        String pPartRaw = f.mvc.perform(f.bearer(get("/api/v1/reports/tournaments/participants"), admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(pPartRaw.contains("\"phone\""));
        assertFalse(pPartRaw.contains("\"email\""));

        String playerRepRaw = f.mvc.perform(f.bearer(get("/api/v1/reports/players"), admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(playerRepRaw.contains("\"phone\""));
        assertFalse(playerRepRaw.contains("\"email\""));
        assertFalse(playerRepRaw.contains("\"username\""));

        JsonNode pointReport = p6Call(get("/api/v1/reports/points"), admin, null, 200);
        assertEquals(0, new BigDecimal("0.00").compareTo(
                new BigDecimal(pointReport.get("summary").get("ledgerReconciliationDiff").asText())));

        // CSV exports for products, shifts, inventory
        p6Status(get("/api/v1/reports/products/export"), admin, 200);
        p6Status(get("/api/v1/reports/shifts/export"), admin, 200);
        p6Status(get("/api/v1/reports/inventory/export"), admin, 200);
    }

    @Test default void dashboardAndCsvExportSecurityAndRoleSeparation() throws Exception {
        var f = fixture();
        String admin = p6Admin(), cashier = f.login(f.cashier).access();
        String pUser = f.create("PLAYER");
        UUID pId = f.id(pUser);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING", pId);
        String playerToken = f.login(pUser).access();

        // Admin gets full dashboard, Admin cannot call player portal dashboard (403)
        JsonNode adminDash = p6Call(get("/api/v1/dashboard"), admin, null, 200);
        assertTrue(adminDash.has("todayRevenue"));
        assertTrue(adminDash.has("tableUtilizationPercent"));
        assertTrue(adminDash.has("revenueTrend"));
        assertTrue(adminDash.has("tournamentStatistics"));
        p6Call(get("/api/v1/dashboard/player"), admin, null, 403);

        // Player gets personal dashboard (200), NEVER financial dashboard or any /reports/** (403)
        JsonNode playerDash = p6Call(get("/api/v1/dashboard/player"), playerToken, null, 200);
        assertEquals(pId.toString(), playerDash.get("playerId").asText());
        assertFalse(playerDash.has("todayRevenue"));

        for (String path : List.of("/api/v1/dashboard", "/api/v1/reports/revenue",
                "/api/v1/reports/revenue/trend", "/api/v1/reports/revenue/by-payment-method",
                "/api/v1/reports/revenue/by-category", "/api/v1/reports/revenue/export",
                "/api/v1/reports/payments", "/api/v1/reports/shifts", "/api/v1/reports/shifts/export",
                "/api/v1/reports/products", "/api/v1/reports/products/top-selling", "/api/v1/reports/products/export",
                "/api/v1/reports/inventory", "/api/v1/reports/inventory/movements", "/api/v1/reports/inventory/export",
                "/api/v1/reports/tournaments", "/api/v1/reports/tournaments/participants",
                "/api/v1/reports/players", "/api/v1/reports/points")) {
            p6Call(get(path), playerToken, null, 403);
            p6Call(get(path), null, null, 401);
        }

        // Default CASHIER has no REPORT_VIEW or REPORT_EXPORT -> 403 everywhere
        p6Call(get("/api/v1/dashboard"), cashier, null, 403);
        p6Call(get("/api/v1/reports/revenue"), cashier, null, 403);
        p6Call(get("/api/v1/reports/revenue/export"), cashier, null, 403);

        // Grant only REPORT_VIEW to CASHIER -> view succeeds (200), export MUST STILL fail (403)!
        List<String> origCashierPerms = f.json.convertValue(
                p6Call(get("/api/v1/roles/CASHIER/permissions"), admin, null, 200).get("codes"),
                f.json.getTypeFactory().constructCollectionType(List.class, String.class));
        try {
            List<String> withView = new ArrayList<>(origCashierPerms);
            withView.add("REPORT_VIEW");
            p6Call(put("/api/v1/roles/CASHIER/permissions"), admin, Map.of("permissions", withView), 204);
            p6Call(get("/api/v1/reports/revenue"), cashier, null, 200);
            p6Call(get("/api/v1/reports/revenue/export"), cashier, null, 403);
            p6Call(get("/api/v1/reports/products/export"), cashier, null, 403);

            List<String> withExport = new ArrayList<>(withView);
            withExport.add("REPORT_EXPORT");
            p6Call(put("/api/v1/roles/CASHIER/permissions"), admin, Map.of("permissions", withExport), 204);
            p6Status(get("/api/v1/reports/revenue/export"), cashier, 200);
        } finally {
            p6Call(put("/api/v1/roles/CASHIER/permissions"), admin, Map.of("permissions", origCashierPerms), 204);
        }
    }
}
