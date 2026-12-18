package com.pokercafe.tournament;

import com.pokercafe.common.BusinessException;
import com.pokercafe.tournament.TournamentModels.*;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.*;

public final class PrizeCalculator {
    private static final BigInteger TEN_THOUSAND = BigInteger.valueOf(10_000L);
    private static final BigDecimal ONE_HUNDRED_PERCENT = new BigDecimal("100.00");

    private PrizeCalculator() {}

    public static void validatePrizeConfiguration(PrizeConfiguration cfg) {
        if (cfg == null || cfg.positions() == null || cfg.positions().isEmpty()) {
            throw new BusinessException("Prize configuration must have at least one position");
        }
        List<PrizePositionConfig> sorted = cfg.positions().stream()
                .sorted(Comparator.comparingInt(PrizePositionConfig::place))
                .toList();
        BigDecimal total = BigDecimal.ZERO;
        for (int i = 0; i < sorted.size(); i++) {
            PrizePositionConfig p = sorted.get(i);
            if (p.place() != i + 1) {
                throw new BusinessException("Prize positions must be sequential starting at 1");
            }
            total = total.add(p.percentage());
        }
        if (total.compareTo(ONE_HUNDRED_PERCENT) != 0) {
            throw new BusinessException("Prize percentages must sum to 100.00%");
        }
    }

    public static BigDecimal totalPrizePoints(PrizeConfiguration cfg, int entries) {
        if (entries < 0) {
            throw new BusinessException("Entries cannot be negative");
        }
        int extraEntries = Math.max(0, entries - cfg.entriesThreshold());
        return cfg.guaranteedPoints()
                .add(cfg.additionalPointsPerEntry().multiply(BigDecimal.valueOf(extraEntries)))
                .setScale(2, RoundingMode.HALF_UP);
    }

    public static List<PrizePayout> calculatePayouts(PrizeConfiguration cfg, int entries) {
        validatePrizeConfiguration(cfg);
        BigDecimal pool = totalPrizePoints(cfg, entries);
        long totalUnits = pool.movePointRight(2).longValueExact();

        List<PrizePositionConfig> sorted = cfg.positions().stream()
                .sorted(Comparator.comparingInt(PrizePositionConfig::place))
                .toList();

        record Allocation(int place, BigDecimal percentage, long baseUnits, BigInteger remainder) {}
        List<Allocation> baseAllocations = new ArrayList<>(sorted.size());
        long allocatedSum = 0L;

        for (PrizePositionConfig p : sorted) {
            BigInteger pctUnits = p.percentage().setScale(2, RoundingMode.HALF_UP).movePointRight(2).toBigIntegerExact();
            BigInteger numerator = BigInteger.valueOf(totalUnits).multiply(pctUnits);
            long base = numerator.divide(TEN_THOUSAND).longValueExact();
            BigInteger rem = numerator.mod(TEN_THOUSAND);
            allocatedSum += base;
            baseAllocations.add(new Allocation(p.place(), p.percentage().setScale(2, RoundingMode.HALF_UP), base, rem));
        }

        long leftover = totalUnits - allocatedSum;
        List<Allocation> byRemainder = baseAllocations.stream()
                .sorted(Comparator.comparing(Allocation::remainder).reversed()
                        .thenComparingInt(Allocation::place))
                .toList();

        Map<Integer, Long> bonusByPlace = new HashMap<>();
        for (int i = 0; i < leftover; i++) {
            bonusByPlace.merge(byRemainder.get(i).place(), 1L, Long::sum);
        }

        List<PrizePayout> payouts = new ArrayList<>(baseAllocations.size());
        for (Allocation a : baseAllocations) {
            long finalUnits = a.baseUnits() + bonusByPlace.getOrDefault(a.place(), 0L);
            payouts.add(new PrizePayout(a.place(), a.percentage(), BigDecimal.valueOf(finalUnits, 2)));
        }
        return payouts;
    }
}
