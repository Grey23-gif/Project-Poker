package com.pokercafe;

import com.pokercafe.common.BusinessException;
import com.pokercafe.report.CsvExporter;
import com.pokercafe.report.ReportModels.PeriodComparison;
import com.pokercafe.report.ReportQuerySupport;
import com.pokercafe.report.ReportQuerySupport.DateWindow;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReportMathAndCsvTest {
    @Test
    void convertsClubDateWindowIntoExactUtcHalfOpenBounds() {
        Clock fixed = Clock.fixed(Instant.parse("2026-11-26T10:00:00Z"), ZoneOffset.UTC);
        DateWindow oneDay = ReportQuerySupport.resolveWindow(
                fixed, LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 15), 7);
        assertEquals(Instant.parse("2026-10-14T17:00:00Z"), oneDay.fromTs().toInstant());
        assertEquals(Instant.parse("2026-10-15T17:00:00Z"), oneDay.toTs().toInstant());

        DateWindow prev = ReportQuerySupport.previousWindow(oneDay);
        assertEquals(LocalDate.of(2026, 10, 14), prev.fromDate());
        assertEquals(LocalDate.of(2026, 10, 14), prev.toDate());
    }

    @Test
    void rejectsInvalidDateRangesAndHandlesZeroBaselineComparisonSafely() {
        Clock fixed = Clock.systemUTC();
        assertThrows(BusinessException.class, () -> ReportQuerySupport.resolveWindow(
                fixed, LocalDate.of(2026, 11, 20), LocalDate.of(2026, 11, 10), 7));
        assertThrows(BusinessException.class, () -> ReportQuerySupport.resolveWindow(
                fixed, LocalDate.of(2025, 1, 1), LocalDate.of(2026, 6, 1), 7));
        assertThrows(BusinessException.class, () -> ReportQuerySupport.validateGroupBy("YEAR"));
        assertThrows(BusinessException.class, () -> ReportQuerySupport.validateLowStockThreshold(0));

        DateWindow prev = ReportQuerySupport.resolveWindow(
                fixed, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 7), 7);

        PeriodComparison newAct = ReportQuerySupport.comparePeriods(prev, 250_000L, 0L, 0L);
        assertEquals("NEW_ACTIVITY", newAct.comparisonStatus());
        assertNull(newAct.changePercent());

        PeriodComparison noChange = ReportQuerySupport.comparePeriods(prev, 0L, 0L, 0L);
        assertEquals("NO_CHANGE", noChange.comparisonStatus());
        assertEquals(new BigDecimal("0.00"), noChange.changePercent());

        PeriodComparison up = ReportQuerySupport.comparePeriods(prev, 150_000L, 100_000L, 2L);
        assertEquals("UP", up.comparisonStatus());
        assertEquals(new BigDecimal("50.00"), up.changePercent());
    }

    @Test
    void escapesCsvAndBlocksFormulaInjectionPreservingNegativeNumbers() {
        assertEquals("'=CMD|'/C calc'!A0", CsvExporter.safeCell("=CMD|'/C calc'!A0"));
        assertEquals("\"'=CMD,1\"", CsvExporter.safeCell("=CMD,1"));
        assertEquals("'+1+1", CsvExporter.safeCell("+1+1"));
        assertEquals("'@SUM(A1)", CsvExporter.safeCell("@SUM(A1)"));
        assertEquals("'-cmd", CsvExporter.safeCell("-cmd"));
        assertEquals("-500.00", CsvExporter.safeCell("-500.00"));
        assertEquals("\"Hello, \"\"World\"\"\"", CsvExporter.safeCell("Hello, \"World\""));

        byte[] csv = CsvExporter.buildCsv(List.of("Customer", "Amount"),
                List.of(List.of("=1+1", -250)));
        assertEquals((byte) 0xEF, csv[0]);
        assertEquals((byte) 0xBB, csv[1]);
        assertEquals((byte) 0xBF, csv[2]);
        String body = new String(csv, 3, csv.length - 3, StandardCharsets.UTF_8);
        assertTrue(body.contains("Customer,Amount"));
        assertTrue(body.contains("'=1+1,-250"));
    }
}
