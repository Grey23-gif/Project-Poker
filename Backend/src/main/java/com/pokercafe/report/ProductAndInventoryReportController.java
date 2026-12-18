package com.pokercafe.report;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.report.ProductAndInventoryReportService.ProductSalesReportResponse;
import com.pokercafe.report.ReportModels.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Product & inventory reports")
@RestController
@RequestMapping("/api/v1/reports")
@SecurityRequirement(name = "bearer")
public class ProductAndInventoryReportController {
    private final ProductAndInventoryReportService service;

    public ProductAndInventoryReportController(ProductAndInventoryReportService service) {
        this.service = service;
    }

    @GetMapping("/products")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Product sales using historical item snapshots and allocated discount")
    public ProductSalesReportResponse products(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "netRevenue,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q) {
        return service.productReport(page, size, sort, fromDate, toDate, category, q);
    }

    @GetMapping("/products/top-selling")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Top selling products ranked by revenue or quantity")
    public List<ProductSalesRow> topSelling(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "revenue") String sortBy,
            @RequestParam(defaultValue = "10") int limit,
            @RequestParam(required = false) String category) {
        return service.topSelling(fromDate, toDate, sortBy, limit, category);
    }

    @GetMapping("/products/export")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW') and hasAuthority('REPORT_EXPORT')")
    @Operation(summary = "Export - Product sales CSV (UTF-8 BOM, formula-safe)")
    public ResponseEntity<byte[]> exportProductsCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q) {
        return service.exportProductsCsv(fromDate, toDate, category, q);
    }

    @GetMapping("/inventory")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Inventory status and period stock movement summary")
    public InventoryReport inventory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "productName,asc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(required = false) Integer lowStockThreshold) {
        return service.inventoryReport(page, size, sort, fromDate, toDate, category, q, stockStatus, lowStockThreshold);
    }

    @GetMapping("/inventory/movements")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Paginated inventory ledger movements")
    public Page<InventoryMovementRow> inventoryMovements(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) String operation,
            @RequestParam(required = false) String q) {
        return service.inventoryMovements(page, size, sort, fromDate, toDate, productId, operation, q);
    }

    @GetMapping("/inventory/export")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW') and hasAuthority('REPORT_EXPORT')")
    @Operation(summary = "Export - Inventory report CSV (UTF-8 BOM, formula-safe)")
    public ResponseEntity<byte[]> exportInventoryCsv(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String stockStatus,
            @RequestParam(required = false) Integer lowStockThreshold) {
        return service.exportInventoryCsv(fromDate, toDate, category, q, stockStatus, lowStockThreshold);
    }
}
