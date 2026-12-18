package com.pokercafe.report;

import com.pokercafe.report.ReportModels.PaymentReport;
import com.pokercafe.report.ShiftReportService.ShiftReportResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Payment & shift reports")
@RestController
@RequestMapping("/api/v1/reports")
@SecurityRequirement(name = "bearer")
public class PaymentAndShiftReportController {
    private final RevenueAndPaymentReportService paymentReportService;
    private final ShiftReportService shiftReportService;

    public PaymentAndShiftReportController(RevenueAndPaymentReportService paymentReportService,
            ShiftReportService shiftReportService) {
        this.paymentReportService = paymentReportService;
        this.shiftReportService = shiftReportService;
    }

    @GetMapping("/payments")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Confirmed payments and pending payments separately")
    public PaymentReport payments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID shiftId) {
        return paymentReportService.paymentReport(fromDate, toDate, shiftId);
    }

    @GetMapping("/shifts")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Shift revenue and cash reconciliation report")
    public ShiftReportResponse shifts(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "openedAt,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID cashierId,
            @RequestParam(required = false) String q) {
        return shiftReportService.report(page, size, sort, fromDate, toDate, status, cashierId, q);
    }

    @GetMapping("/shifts/export")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW') and hasAuthority('REPORT_EXPORT')")
    @Operation(summary = "Export - Shift reconciliation CSV (UTF-8 BOM, formula-safe)")
    public ResponseEntity<byte[]> exportShiftsCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID cashierId,
            @RequestParam(required = false) String q) {
        return shiftReportService.exportCsv(fromDate, toDate, status, cashierId, q);
    }
}
