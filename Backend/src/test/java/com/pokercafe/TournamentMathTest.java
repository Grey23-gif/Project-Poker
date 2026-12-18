package com.pokercafe;

import com.pokercafe.common.BusinessException;
import com.pokercafe.tournament.*;
import com.pokercafe.tournament.TournamentModels.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TournamentMathTest {
    private static TemplateConfig sampleTemplate() {
        return TournamentValidation.validateAndNormalize("Daily Deepstack", new TemplateConfig(
                null,
                new BigDecimal("100.00"),
                18,
                "Test deepstack",
                new StructureConfig(10_000L, 1, 2, "brk-1", null, List.of(
                        new StageConfig("lvl-1", "LEVEL", 1, 2, 50L, 100L, 0L, null),
                        new StageConfig("brk-1", "BREAK", null, 1, 0L, 0L, 0L, "Break 1"),
                        new StageConfig("lvl-2", "LEVEL", 2, 2, 100L, 200L, 25L, null),
                        new StageConfig("lvl-3", "LEVEL", 3, 2, 200L, 400L, 50L, null))),
                new PrizeConfiguration(
                        new BigDecimal("10.00"),
                        5,
                        new BigDecimal("2.50"),
                        List.of(
                                new PrizePositionConfig(1, new BigDecimal("50.00")),
                                new PrizePositionConfig(2, new BigDecimal("30.00")),
                                new PrizePositionConfig(3, new BigDecimal("20.00")))),
                null));
    }

    @Test
    void calculatesPrizePoolAndLargestRemainderWithExactCentsSum() {
        PrizeConfiguration threeWay = new PrizeConfiguration(
                new BigDecimal("100.00"),
                10,
                new BigDecimal("12.50"),
                List.of(
                        new PrizePositionConfig(1, new BigDecimal("50.00")),
                        new PrizePositionConfig(2, new BigDecimal("30.00")),
                        new PrizePositionConfig(3, new BigDecimal("20.00"))));
        // entries <= threshold uses guaranteed GTD
        assertEquals(new BigDecimal("100.00"), PrizeCalculator.totalPrizePoints(threeWay, 8));
        // entries = 14 -> 100 + 4 * 12.50 = 150.00
        assertEquals(new BigDecimal("150.00"), PrizeCalculator.totalPrizePoints(threeWay, 14));

        // 10.01 split 50/50 -> tie on 0.005 goes to place 1 (5.01, 5.00)
        PrizeConfiguration tieSplit = new PrizeConfiguration(
                new BigDecimal("10.01"),
                0,
                BigDecimal.ZERO,
                List.of(
                        new PrizePositionConfig(1, new BigDecimal("50.00")),
                        new PrizePositionConfig(2, new BigDecimal("50.00"))));
        List<PrizePayout> payouts = PrizeCalculator.calculatePayouts(tieSplit, 5);
        assertEquals(new BigDecimal("5.01"), payouts.get(0).points());
        assertEquals(new BigDecimal("5.00"), payouts.get(1).points());
        BigDecimal sum = payouts.stream().map(PrizePayout::points).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(new BigDecimal("10.01"), sum);
    }

    @Test
    void rejectsInvalidPrizePercentagesAndBrokenBlindStructure() {
        assertThrows(BusinessException.class, () -> PrizeCalculator.validatePrizeConfiguration(
                new PrizeConfiguration(BigDecimal.TEN, 0, BigDecimal.ZERO,
                        List.of(new PrizePositionConfig(1, new BigDecimal("60.00"))))));
        assertThrows(BusinessException.class, () -> TournamentValidation.validateAndNormalize("Bad",
                new TemplateConfig(null, BigDecimal.TEN, 10, null,
                        new StructureConfig(5000L, null, null, "missing-brk", null, List.of(
                                new StageConfig("lvl-1", "LEVEL", 1, 10, 100L, 50L, 0L, null))),
                        new PrizeConfiguration(BigDecimal.TEN, 0, BigDecimal.ZERO,
                                List.of(new PrizePositionConfig(1, new BigDecimal("100.00")))),
                        null)));
    }

    @Test
    void projectsClockAcrossMultipleStagesAndLatchesBuyInClosure() {
        TemplateConfig cfg = sampleTemplate();
        Instant start = Instant.parse("2026-11-26T10:00:00Z");

        // Running from stage 0 (2m = 120s), after 210s -> crosses Level 1 (120s) + Break 1 (60s) -> 30s into Level 2 (90s left)
        var after210s = TournamentClockService.project(
                "RUNNING", cfg, 0, 120L, 0L, start, null, start.plusSeconds(210));
        assertEquals(2, after210s.stageIndex());
        assertEquals(90L, after210s.remainingSeconds());
        assertEquals(210L, after210s.elapsedSeconds());
        assertTrue(after210s.buyInClosed());
        assertEquals(start.plusSeconds(180), after210s.buyInClosedAt());
        assertEquals("RUNNING", after210s.clockStatus());

        // Past final stage total duration (120+60+120+120 = 420s -> check at +600s) -> stops cleanly at last stage 0s
        var expired = TournamentClockService.project(
                "RUNNING", cfg, 0, 120L, 0L, start, null, start.plusSeconds(600));
        assertEquals(3, expired.stageIndex());
        assertEquals(0L, expired.remainingSeconds());
        assertEquals(420L, expired.elapsedSeconds());
        assertEquals("STAGE_END", expired.clockStatus());
    }
}
