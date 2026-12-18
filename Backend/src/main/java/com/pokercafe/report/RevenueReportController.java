package com.pokercafe.report;

import com.pokercafe.report.ReportModels.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Revenue reports")
@RestController
@RequestMapping("/api/v1/reports/revenue")
@SecurityRequirement(name = "bearer")
public class RevenueReportController {
    private final RevenueAndPaymentReportService service;

    public RevenueReportController(RevenueAndPaymentReportService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Revenue summary and period comparison")
    public RevenueSummary summary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String paymentMethod) {
        return service.revenueSummary(fromDate, toDate, shiftId, paymentMethod);
    }

    @GetMapping("/trend")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Continuous revenue trend by DAY, WEEK, or MONTH")
    public RevenueTrendReport trend(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "DAY") String groupBy,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String paymentMethod) {
        return service.revenueTrend(fromDate, toDate, groupBy, shiftId, paymentMethod);
    }

    @GetMapping("/by-payment-method")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Confirmed revenue breakdown by payment method")
    public PaymentReport byPaymentMethod(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID shiftId) {
        return service.paymentReport(fromDate, toDate, shiftId);
    }

    @GetMapping("/by-category")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Confirmed revenue breakdown by category with exact discount allocation")
    public CategoryRevenueReport byCategory(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String paymentMethod) {
        return service.byCategory(fromDate, toDate, shiftId, paymentMethod);
    }

    @GetMapping("/export")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW') and hasAuthority('REPORT_EXPORT')")
    @Operation(summary = "Export - Confirmed revenue orders CSV (UTF-8 BOM, formula-safe)")
    public ResponseEntity<byte[]> exportCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String paymentMethod) {
        return service.exportRevenueCsv(fromDate, toDate, shiftId, paymentMethod);
    }
}
