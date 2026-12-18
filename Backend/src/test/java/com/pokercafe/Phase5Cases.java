package com.pokercafe;

import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

interface Phase5Cases {
    AuthIntegrationTest fixture();

    @Test default void cancellationPreservesHistoryAndOnlyVoidsUnplayedEntries() throws Exception {
        var f=fixture();
        String admin=p5Admin();
        UUID player=p5Player();
        var template=p5Call(post("/api/v1/tournament-templates"),admin,
                validTemplatePayload("Void test","VOIDTEST",10,100,5,10,2),201);
        var session=p5Call(post("/api/v1/tournaments"),admin,Map.of("templateId",template.get("id").asText()),201);
        String base="/api/v1/tournaments/"+session.get("session").get("id").asText();
        var table=p5Call(post("/api/v1/tables"),admin,Map.of("label","Void table","capacity",4),201);
        var first=p5Call(post(base+"/participants"),admin,Map.of("playerId",player,"entryType","BUY_IN",
                "tableId",table.get("id").asText(),"seatNumber",1,"checkInNow",true),201);
        p5Call(delete(base+"/participants/"+first.get("id").asText()),admin,Map.of("reason","Wrong person"),204);
        assertEquals(1,f.db.queryForObject("SELECT count(*) FROM tournament_participants WHERE id=? AND cancelled_at IS NOT NULL",
                Integer.class,UUID.fromString(first.get("id").asText())));
        assertEquals(0,p5Call(get("/api/v1/tables/"+table.get("id").asText()+"/assignments"),admin,null,200).size());
        var valid=p5Call(post(base+"/participants"),admin,Map.of("playerId",player,"entryType","BUY_IN","checkInNow",true),201);
        var clock=p5Call(get(base+"/clock"),admin,null,200);
        p5Call(post(base+"/clock/start"),admin,Map.of("version",clock.get("version").asLong()),200);
        p5Call(delete(base+"/participants/"+valid.get("id").asText()),admin,Map.of("reason","Already playing"),409);
        p5Call(post(base+"/participants/"+valid.get("id").asText()+"/eliminate"),admin,Map.of(),200);
        var rebuy=p5Call(post(base+"/participants"),admin,Map.of("playerId",player,"entryType","RE_ENTRY","checkInNow",false),201);
        p5Call(delete(base+"/participants/"+rebuy.get("id").asText()),admin,Map.of("reason","Wrong re-entry"),204);
        var result=p5Call(get(base),admin,null,200);
        assertEquals(1,result.get("session").get("entries").asInt());
        assertEquals(1,result.get("session").get("uniquePlayers").asInt());
        assertEquals(0,result.get("session").get("remaining").asInt());
        assertEquals(10000,result.get("session").get("issuedChips").asLong());
        assertEquals(1,result.get("participants").size());
        p5Call(post(base+"/end"),admin,Map.of("rankAssignments",List.of(Map.of("place",1,"playerId",player))),200);
        p5Call(delete(base+"/participants/"+valid.get("id").asText()),admin,Map.of("reason","Finalized history"),409);
        p5Call(post(base+"/end"),admin,Map.of(),409);
        assertEquals(1,f.db.queryForObject("SELECT count(*) FROM point_requests WHERE session_id=?",
                Integer.class,UUID.fromString(session.get("session").get("id").asText())));
    }

    private JsonNode p5Call(MockHttpServletRequestBuilder req, String token, Object data, int status) throws Exception {
        var f = fixture();
        if (token != null) f.bearer(req, token);
        if (data != null) f.body(req, data);
        var res = f.mvc.perform(req).andExpect(status().is(status)).andReturn().getResponse();
        return res.getContentAsByteArray().length == 0 ? f.json.nullNode() : f.json.readTree(res.getContentAsByteArray());
    }

    private String p5Admin() throws Exception { return fixture().login(AuthIntegrationTest.ADMIN).access(); }

    private UUID ensureProfile(String username) {
        var f = fixture();
        UUID id = f.id(username);
        f.db.update("INSERT INTO player_profiles(user_id) VALUES (?) ON CONFLICT (user_id) DO NOTHING", id);
        return id;
    }

    private UUID p5Player() {
        return ensureProfile(fixture().create("PLAYER"));
    }

    private Map<String, Object> validTemplatePayload(String name, String code, int maxPlayers,
            double gtd, int threshold, double additional, int rebuyLimit) {
        return Map.of(
                "code", code,
                "name", name,
                "configuration", Map.of(
                        "buyInPoints", 100.00,
                        "maxPlayers", maxPlayers,
                        "description", "Phase 5 test template",
                        "structure", Map.of(
                                "startingChips", 10000,
                                "rebuyLimit", rebuyLimit,
                                "lateRegistrationLevel", 2,
                                "buyInCloseBreakId", "brk-1",
                                "stages", List.of(
                                        Map.of("id", "lvl-1", "stageType", "LEVEL", "level", 1, "durationMinutes", 1,
                                                "smallBlind", 50, "bigBlind", 100, "ante", 0),
                                        Map.of("id", "brk-1", "stageType", "BREAK", "durationMinutes", 1,
                                                "smallBlind", 0, "bigBlind", 0, "ante", 0, "label", "Break 1"),
                                        Map.of("id", "lvl-2", "stageType", "LEVEL", "level", 2, "durationMinutes", 2,
                                                "smallBlind", 100, "bigBlind", 200, "ante", 25),
                                        Map.of("id", "lvl-3", "stageType", "LEVEL", "level", 3, "durationMinutes", 2,
                                                "smallBlind", 200, "bigBlind", 400, "ante", 50))),
                        "prizeConfiguration", Map.of(
                                "guaranteedPoints", gtd,
                                "entriesThreshold", threshold,
                                "additionalPointsPerEntry", additional,
                                "positions", List.of(
                                        Map.of("place", 1, "percentage", 60.00),
                                        Map.of("place", 2, "percentage", 30.00),
                                        Map.of("place", 3, "percentage", 10.00)))));
    }

    @Test default void tournamentTemplatesAndSnapshotIsolation() throws Exception {
        var f = fixture();
        String admin = p5Admin(), cashier = f.login(f.cashier).access(), player = f.login(f.member).access();

        String code = "TPL-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        Map<String, Object> badPercentages = Map.of(
                "name", "Bad Pct",
                "configuration", Map.of(
                        "maxPlayers", 9,
                        "structure", Map.of("startingChips", 5000, "stages", List.of(
                                Map.of("id", "lvl-1", "stageType", "LEVEL", "level", 1, "durationMinutes", 10,
                                        "smallBlind", 25, "bigBlind", 50))),
                        "prizeConfiguration", Map.of("guaranteedPoints", 10, "entriesThreshold", 0,
                                "additionalPointsPerEntry", 0,
                                "positions", List.of(Map.of("place", 1, "percentage", 50.00)))));
        p5Call(post("/api/v1/tournament-templates"), admin, badPercentages, 422);

        Map<String, Object> extraField = new LinkedHashMap<>(validTemplatePayload("Extra", code + "X", 9, 10, 0, 0, 1));
        extraField.put("unexpectedField", true);
        p5Call(post("/api/v1/tournament-templates"), admin, extraField, 400);

        p5Call(post("/api/v1/tournament-templates"), cashier, validTemplatePayload("Cashier Try", code + "C", 9, 10, 0, 0, 1), 403);
        p5Call(post("/api/v1/tournament-templates"), player, validTemplatePayload("Player Try", code + "P", 9, 10, 0, 0, 1), 403);

        JsonNode created = p5Call(post("/api/v1/tournament-templates"), admin,
                validTemplatePayload("Evening Turbo " + code, code, 18, 20.00, 2, 5.00, 1), 201);
        String tplId = created.get("id").asText();

        JsonNode copied = p5Call(post("/api/v1/tournament-templates/" + tplId + "/copy"), admin,
                Map.of("name", "Copy " + code), 201);
        String copyId = copied.get("id").asText();
        p5Call(delete("/api/v1/tournament-templates/" + copyId), admin, null, 204);

        JsonNode session = p5Call(post("/api/v1/tournaments"), cashier,
                Map.of("templateId", tplId, "name", "Night Session " + code), 201);
        String sessionId = session.get("session").get("id").asText();
        assertEquals(20.00, session.get("templateSnapshot").get("prizeConfiguration").get("guaranteedPoints").asDouble(), 0.001);

        // Edit and retire template -> existing session snapshot MUST remain isolated!
        p5Call(patch("/api/v1/tournament-templates/" + tplId), admin,
                Map.of("name", "Updated " + code, "retired", true,
                        "configuration", validTemplatePayload("Updated " + code, code, 27, 999.00, 1, 10.00, 2).get("configuration")),
                200);
        p5Call(delete("/api/v1/tournament-templates/" + tplId), admin, null, 409);

        JsonNode fetchedSession = p5Call(get("/api/v1/tournaments/" + sessionId), player, null, 200);
        assertEquals(20.00, fetchedSession.get("templateSnapshot").get("prizeConfiguration").get("guaranteedPoints").asDouble(), 0.001);
        assertEquals(18, fetchedSession.get("templateSnapshot").get("maxPlayers").asInt());

        // Retired template cannot create new sessions
        p5Call(post("/api/v1/tournaments"), admin, Map.of("templateId", tplId), 409);
    }

    @Test default void tournamentSessionLifecycleParticipantsAndSeatIntegration() throws Exception {
        var f = fixture();
        String admin = p5Admin(), cashier = f.login(f.cashier).access();
        UUID p1Id = p5Player(), p2Id = p5Player();

        String tblId = p5Call(post("/api/v1/tables"), admin,
                Map.of("label", "T-TOUR-" + UUID.randomUUID().toString().substring(0, 5), "capacity", 9), 201)
                .get("id").asText();
        String tplId = p5Call(post("/api/v1/tournament-templates"), admin,
                validTemplatePayload("Life " + UUID.randomUUID(), "LIFE-" + UUID.randomUUID().toString().substring(0, 6), 9, 30, 0, 0, 1), 201)
                .get("id").asText();

        String sessionId = p5Call(post("/api/v1/tournaments"), admin, Map.of("templateId", tplId), 201)
                .get("session").get("id").asText();

        // Register Player 1 & Player 2 with table seats
        JsonNode reg1 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p1Id, "entryType", "BUY_IN", "tableId", tblId, "seatNumber", 1, "checkInNow", true), 201);
        String part1Id = reg1.get("id").asText();
        String seat1Id = reg1.get("seatAssignmentId").asText();
        assertEquals(1, reg1.get("seatNumber").asInt());

        JsonNode reg2 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p2Id, "entryType", "BUY_IN", "tableId", tblId, "seatNumber", 2), 201);
        String part2Id = reg2.get("id").asText();
        String seat2Id = reg2.get("seatAssignmentId").asText();

        // Duplicate BUY_IN and premature RE_ENTRY rejected
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p1Id, "entryType", "BUY_IN"), 409);
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p1Id, "entryType", "RE_ENTRY"), 409);

        // Manual seat release for p2 BEFORE elimination -> elimination must STILL succeed cleanly!
        p5Call(post("/api/v1/assignments/" + seat2Id + "/release"), cashier, null, 200);
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants/" + part2Id + "/eliminate"), cashier,
                Map.of("reason", "busted"), 200);

        // Eliminating p1 automatically releases p1's linked active seat
        JsonNode moved = p5Call(post("/api/v1/assignments/" + seat1Id + "/transfer"), cashier,
                Map.of("targetTableId", tblId, "seatNumber", 3), 200);
        JsonNode movedParticipants = p5Call(get("/api/v1/tournaments/" + sessionId + "/participants"),
                cashier, null, 200);
        assertTrue(java.util.stream.StreamSupport.stream(movedParticipants.spliterator(), false)
                .anyMatch(p -> p.get("id").asText().equals(part1Id)
                        && p.get("seatAssignmentId").asText().equals(moved.get("id").asText())));
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants/" + part1Id + "/eliminate"), cashier,
                Map.of("reason", "busted out"), 200);
        JsonNode activeSeats = p5Call(get("/api/v1/tables/" + tblId + "/assignments").param("activeOnly", "true"), cashier, null, 200);
        assertEquals(0, activeSeats.size());
        JsonNode allSeats = p5Call(get("/api/v1/tables/" + tblId + "/assignments").param("activeOnly", "false"), cashier, null, 200);
        assertEquals(3, allSeats.size());
        for (JsonNode s : allSeats) {
            assertFalse(s.get("releasedAt").isNull());
        }

        // p2 re-enters once (rebuyLimit=1), second re-entry rejected (409)
        JsonNode re2 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p2Id, "entryType", "RE_ENTRY"), 201);
        String re2Id = re2.get("id").asText();
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants/" + re2Id + "/eliminate"), cashier,
                Map.of("reason", "busted again"), 200);
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", p2Id, "entryType", "RE_ENTRY"), 409);

        // Invalid stats invariant rejected (remaining > uniquePlayers)
        p5Call(post("/api/v1/tournaments/" + sessionId + "/statistics-adjustments"), admin,
                Map.of("entries", 3, "uniquePlayers", 2, "remaining", 3, "reason", "invalid"), 422);
        p5Call(post("/api/v1/tournaments/" + sessionId + "/statistics-adjustments"), admin,
                Map.of("entries", 3, "uniquePlayers", 2, "remaining", 1, "issuedChips", 30000, "reason", "manual chip correction"), 200);

        JsonNode hist = p5Call(get("/api/v1/tournaments/" + sessionId + "/history"), cashier, null, 200);
        assertTrue(hist.size() >= 5);

        // Reset preserves cancelled historical record and clears active counters
        JsonNode resetDetail = p5Call(post("/api/v1/tournaments/" + sessionId + "/reset"), admin,
                Map.of("reason", "restarting event"), 200);
        assertEquals("CREATED", resetDetail.get("session").get("status").asText());
        assertEquals(0, resetDetail.get("session").get("entries").asInt());
        assertEquals(0, resetDetail.get("participants").size());

        JsonNode archivedHistory = p5Call(get("/api/v1/tournaments")
                .param("archived", "true").param("status", "CANCELLED").param("size", "50"), admin, null, 200);
        boolean foundResetHistory = false;
        for (JsonNode s : archivedHistory.get("items")) {
            if (sessionId.equals(s.path("resetFromId").asText())) {
                foundResetHistory = true;
                assertEquals(3, s.get("entries").asInt());
            }
        }
        assertTrue(foundResetHistory);
    }

    @Test default void tournamentClockTimeProjectionAndConcurrency() throws Exception {
        var f = fixture();
        String admin = p5Admin(), cashier = f.login(f.cashier).access();
        UUID playerId = p5Player();

        String tplId = p5Call(post("/api/v1/tournament-templates"), admin,
                validTemplatePayload("Clock " + UUID.randomUUID(), "CLK-" + UUID.randomUUID().toString().substring(0, 6), 10, 20, 0, 0, 1), 201)
                .get("id").asText();
        String sessionId = p5Call(post("/api/v1/tournaments"), admin, Map.of("templateId", tplId), 201)
                .get("session").get("id").asText();

        try {
            long v0 = p5Call(get("/api/v1/tournaments/" + sessionId + "/clock"), cashier, null, 200).get("version").asLong();
            JsonNode started = p5Call(post("/api/v1/tournaments/" + sessionId + "/clock/start"), cashier,
                    Map.of("version", v0, "notes", "shuffle up"), 200);
            assertEquals("RUNNING", started.get("clockStatus").asText());
            assertFalse(started.get("buyInClosed").asBoolean());

            // Advance 130s -> crosses Level 1 (60s) + Break 1 (60s) -> 10s into Level 2 -> auto buy-in closed!
            f.testClock.advance(Duration.ofSeconds(130));
            JsonNode projected = p5Call(get("/api/v1/tournaments/" + sessionId + "/clock"), cashier, null, 200);
            assertEquals(2, projected.get("stageIndex").asInt());
            assertTrue(projected.get("remainingSeconds").asLong() <= 110);
            assertTrue(projected.get("buyInClosed").asBoolean());

            // Registration blocked automatically because break passed
            p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                    Map.of("playerId", playerId, "entryType", "BUY_IN"), 409);

            // Pause freezes elapsed calculation across further time advances
            long vRun = projected.get("version").asLong();
            JsonNode paused = p5Call(post("/api/v1/tournaments/" + sessionId + "/clock/pause"), cashier,
                    Map.of("version", vRun), 200);
            long remPaused = paused.get("remainingSeconds").asLong();
            f.testClock.advance(Duration.ofMinutes(3));
            JsonNode stillPaused = p5Call(get("/api/v1/tournaments/" + sessionId + "/clock"), cashier, null, 200);
            assertEquals(remPaused, stillPaused.get("remainingSeconds").asLong());

            // Stale version rejected (409)
            p5Call(post("/api/v1/tournaments/" + sessionId + "/clock/resume"), cashier,
                    Map.of("version", v0), 409);

            long vPaused = stillPaused.get("version").asLong();
            JsonNode resumed = p5Call(post("/api/v1/tournaments/" + sessionId + "/clock/resume"), cashier,
                    Map.of("version", vPaused), 200);
            long vCur = resumed.get("version").asLong();

            // Concurrency: two simultaneous next-level calls with same version -> exactly 1 wins (200), 1 gets 409!
            ExecutorService pool = Executors.newFixedThreadPool(2);
            CyclicBarrier gate = new CyclicBarrier(2);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                results.add(pool.submit(() -> {
                    gate.await();
                    return f.mvc.perform(f.body(f.bearer(
                                    post("/api/v1/tournaments/" + sessionId + "/clock/next-level"), cashier),
                            Map.of("version", vCur))).andReturn().getResponse().getStatus();
                }));
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> fut : results) statuses.add(fut.get());
            pool.shutdown();
            assertEquals(1, statuses.stream().filter(s -> s == 200).count());
            assertEquals(1, statuses.stream().filter(s -> s == 409).count());
        } finally {
            f.testClock.reset();
        }
    }

    @Test default void tournamentFinalizePrizesRewardsAndImmutability() throws Exception {
        var f = fixture();
        String admin = p5Admin(), cashier = f.login(f.cashier).access();
        UUID u1 = p5Player(), u2 = p5Player(), u3 = p5Player();

        String tplId = p5Call(post("/api/v1/tournament-templates"), admin,
                validTemplatePayload("Prize " + UUID.randomUUID(), "PRZ-" + UUID.randomUUID().toString().substring(0, 6), 12, 20.00, 2, 10.00, 2), 201)
                .get("id").asText();
        String sessionId = p5Call(post("/api/v1/tournaments"), admin, Map.of("templateId", tplId), 201)
                .get("session").get("id").asText();

        String p1 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", u1, "entryType", "BUY_IN"), 201).get("id").asText();
        String p2 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", u2, "entryType", "BUY_IN"), 201).get("id").asText();
        String p3 = p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", u3, "entryType", "BUY_IN"), 201).get("id").asText();
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants/" + p3 + "/eliminate"), cashier, Map.of("rank", 3), 200);
        // u3 re-enters and gets eliminated at rank 2? Wait u3 re-enters -> 4 entries (u1 active, u2 rank 2, u3 rank 3)
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants"), cashier,
                Map.of("playerId", u3, "entryType", "RE_ENTRY"), 201);
        p5Call(post("/api/v1/tournaments/" + sessionId + "/participants/" + p2 + "/eliminate"), cashier, Map.of("rank", 2), 200);
        p5Call(patch("/api/v1/tournaments/" + sessionId + "/participants/" + p1), cashier,
                Map.of("issueChips", 2500, "reason", "Additional stack"), 200);
        JsonNode runningStats = p5Call(get("/api/v1/tournaments/" + sessionId), cashier, null, 200).get("session");
        assertEquals(42500L, runningStats.get("issuedChips").asLong());
        assertEquals(42500L, runningStats.get("totalStack").asLong());

        // 4 entries -> pool = 20 + (4-2)*10 = 40.00 -> [24.00, 12.00, 4.00]
        JsonNode ended = p5Call(post("/api/v1/tournaments/" + sessionId + "/end"), admin,
                Map.of("reason", "Final table completed",
                        "rankAssignments", List.of(
                                Map.of("place", 1, "playerId", u1),
                                Map.of("place", 2, "playerId", u2),
                                Map.of("place", 3, "playerId", u3))),
                200);
        assertEquals("COMPLETED", ended.get("session").get("status").asText());
        assertEquals(42500L, ended.get("finalResults").get("totalStack").asLong());
        assertEquals(40.00, ended.get("finalResults").get("totalPrizePoints").asDouble(), 0.001);
        assertEquals(3, ended.get("finalResults").get("winners").size());
        assertEquals(24.00, ended.get("finalResults").get("winners").get(0).get("points").asDouble(), 0.001);
        String autoRewardId = ended.get("rewardRequest").get("requestId").asText();

        // Second end attempt rejected (409)
        p5Call(post("/api/v1/tournaments/" + sessionId + "/end"), admin, null, 409);
        // Modifying finalized session stats rejected (409)
        p5Call(post("/api/v1/tournaments/" + sessionId + "/statistics-adjustments"), admin,
                Map.of("entries", 10, "reason", "tamper"), 409);

        // Duplicate TOUR_REWARD blocked while auto request PENDING
        p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                "kind", "TOUR_REWARD", "sessionId", sessionId, "reason", "dup",
                "tourRewards", List.of(Map.of("topRank", 1, "playerId", u1))), 409);

        // Reject auto-generated request -> replacement manual request by cashier -> Admin approves -> archives session
        p5Call(post("/api/v1/point-requests/" + autoRewardId + "/reject"), admin,
                Map.of("reviewNotes", "fix order"), 200);
        String manualRewardId = p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                "kind", "TOUR_REWARD", "sessionId", sessionId, "reason", "Corrected TOP payouts",
                "tourRewards", List.of(
                        Map.of("topRank", 1, "playerId", u1),
                        Map.of("topRank", 2, "playerId", u2),
                        Map.of("topRank", 3, "playerId", u3))),
                201).get("request").get("id").asText();

        p5Call(post("/api/v1/point-requests/" + manualRewardId + "/approve"), admin,
                Map.of("reviewNotes", "verified winners"), 200);

        JsonNode afterArchive = p5Call(get("/api/v1/tournaments/" + sessionId), admin, null, 200);
        assertFalse(afterArchive.get("session").get("archivedAt").isNull());
        assertEquals(24.00, p5Call(get("/api/v1/players/" + u1 + "/points"), admin, null, 200).get("balance").asDouble(), 0.001);
        assertEquals(12.00, p5Call(get("/api/v1/players/" + u2 + "/points"), admin, null, 200).get("balance").asDouble(), 0.001);
        assertEquals(4.00, p5Call(get("/api/v1/players/" + u3 + "/points"), admin, null, 200).get("balance").asDouble(), 0.001);
    }

    @Test default void pointRequestsSelfApprovalNegativeBalanceRollbackAndConcurrency() throws Exception {
        var f = fixture();
        String admin1 = p5Admin(), cashier = f.login(f.cashier).access();
        String admin2Name = f.create("ADMIN");
        try {
            String admin2 = f.login(admin2Name).access();
            UUID playerId = p5Player();

            // Invalid sign checks (422)
            p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                    "kind", "MANUAL_BONUS", "playerId", playerId, "amount", -10, "reason", "bad"), 422);
            p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                    "kind", "PENALTY", "playerId", playerId, "amount", 10, "reason", "bad"), 422);

            // Admin1 creates manual bonus -> Admin1 CANNOT self-approve (409), Admin2 CAN approve (200)
            String selfReqId = p5Call(post("/api/v1/point-requests"), admin1, Map.of(
                    "kind", "MANUAL_BONUS", "playerId", playerId, "amount", 500.00, "reason", "Welcome bonus"), 201)
                    .get("request").get("id").asText();
            p5Call(post("/api/v1/point-requests/" + selfReqId + "/approve"), admin1, null, 409);
            p5Call(post("/api/v1/point-requests/" + selfReqId + "/approve"), cashier, null, 403);
            p5Call(post("/api/v1/point-requests/" + selfReqId + "/approve"), admin2, Map.of("reviewNotes", "ok"), 200);
            p5Call(post("/api/v1/point-requests/" + selfReqId + "/approve"), admin2, null, 409);

            // Penalty exceeding current balance (500 - 600 < 0) -> 409 rollback cleanly
            String penReqId = p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                    "kind", "PENALTY", "playerId", playerId, "amount", -600.00, "reason", "rule breach"), 201)
                    .get("request").get("id").asText();
            p5Call(post("/api/v1/point-requests/" + penReqId + "/approve"), admin1, null, 409);
            assertEquals(500.00, p5Call(get("/api/v1/players/" + playerId + "/points"), admin1, null, 200).get("balance").asDouble(), 0.001);
            assertEquals("PENDING", p5Call(get("/api/v1/point-requests/" + penReqId), admin1, null, 200).get("request").get("status").asText());

            // Concurrency: 4 simultaneous approvals of same +250 request -> 1 succeeds (200), 3 fail (409), final balance = 750.00
            String raceReqId = p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                    "kind", "EVENT", "playerId", playerId, "amount", 250.00, "reason", "Lucky draw"), 201)
                    .get("request").get("id").asText();
            ExecutorService pool = Executors.newFixedThreadPool(4);
            CyclicBarrier gate = new CyclicBarrier(4);
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    return f.mvc.perform(f.bearer(
                                    post("/api/v1/point-requests/" + raceReqId + "/approve"), admin1))
                            .andReturn().getResponse().getStatus();
                }));
            }
            List<Integer> codes = new ArrayList<>();
            for (Future<Integer> fut : futures) codes.add(fut.get());
            pool.shutdown();
            assertEquals(1, codes.stream().filter(c -> c == 200).count());
            assertEquals(3, codes.stream().filter(c -> c == 409).count());
            assertEquals(750.00, p5Call(get("/api/v1/players/" + playerId + "/points"), admin1, null, 200).get("balance").asDouble(), 0.001);
            assertEquals(2L, f.db.queryForObject("""
                    SELECT count(*) FROM point_transactions pt
                    JOIN point_request_items pri ON pri.id = pt.request_item_id
                    WHERE pri.player_id = ?
                    """, Long.class, playerId));
        } finally {
            f.db.update("UPDATE users SET active = false WHERE username = ?", admin2Name);
        }
    }

    @Test default void leaderboardPrivacyTieHandlingAndOwnership() throws Exception {
        var f = fixture();
        String admin = p5Admin(), cashier = f.login(f.cashier).access();
        String pAUser = f.create("PLAYER"), pBUser = f.create("PLAYER"), pCUser = f.create("PLAYER");
        String pAToken = f.login(pAUser).access();
        UUID pA = ensureProfile(pAUser), pB = ensureProfile(pBUser), pC = ensureProfile(pCUser);

        for (Object[] grant : List.of(
                new Object[]{pA, new BigDecimal("10000.00")},
                new Object[]{pB, new BigDecimal("10000.00")},
                new Object[]{pC, new BigDecimal("3500.00")})) {
            String rid = p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                    "kind", "EVENT", "playerId", grant[0], "amount", grant[1], "reason", "Seed tier"), 201)
                    .get("request").get("id").asText();
            p5Call(post("/api/v1/point-requests/" + rid + "/approve"), admin, null, 200);
        }

        // Unapproved large PENDING request must NOT move Player C on leaderboard
        p5Call(post("/api/v1/point-requests"), cashier, Map.of(
                "kind", "MANUAL_BONUS", "playerId", pC, "amount", 50000.00, "reason", "Pending only"), 201);

        var lbRes = f.mvc.perform(f.bearer(get("/api/v1/leaderboard").param("size", "50"), pAToken))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertFalse(lbRes.contains("\"phone\""));
        assertFalse(lbRes.contains("\"email\""));
        assertFalse(lbRes.contains("\"username\""));

        JsonNode lb = f.json.readTree(lbRes);
        long rankA = -1, rankB = -1, rankC = -1;
        for (JsonNode row : lb.get("items")) {
            UUID id = UUID.fromString(row.get("playerId").asText());
            if (id.equals(pA)) {
                rankA = row.get("rank").asLong();
                assertEquals("PLATINUM", row.get("tier").asText());
            } else if (id.equals(pB)) {
                rankB = row.get("rank").asLong();
                assertEquals("PLATINUM", row.get("tier").asText());
            } else if (id.equals(pC)) {
                rankC = row.get("rank").asLong();
                assertEquals("SILVER", row.get("tier").asText());
                assertEquals(3500.00, row.get("balance").asDouble(), 0.001);
            }
        }
        assertTrue(rankA > 0 && rankA == rankB);
        assertTrue(rankC > rankA);

        // PLAYER ownership checks
        p5Call(get("/api/v1/players/" + pA + "/points"), pAToken, null, 200);
        p5Call(get("/api/v1/me/point-transactions"), pAToken, null, 200);
        p5Call(get("/api/v1/leaderboard/me"), pAToken, null, 200);
        p5Call(get("/api/v1/players/" + pA + "/tournaments"), pAToken, null, 200);
        p5Call(get("/api/v1/players/" + pB + "/points"), pAToken, null, 403);
        p5Call(get("/api/v1/players/" + pB + "/tournaments"), pAToken, null, 403);
        p5Call(get("/api/v1/point-requests"), pAToken, null, 403);
        p5Call(get("/api/v1/point-transactions"), pAToken, null, 403);
    }
}
