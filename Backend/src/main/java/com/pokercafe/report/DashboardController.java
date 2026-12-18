package com.pokercafe.report;

import com.pokercafe.report.ReportModels.DashboardReport;
import com.pokercafe.report.ReportModels.PlayerDashboardReport;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Dashboard analytics")
@RestController
@RequestMapping("/api/v1/dashboard")
@SecurityRequirement(name = "bearer")
public class DashboardController {
    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Dashboard - Staff/Admin live operations and revenue KPIs")
    public DashboardReport dashboard(
            Authentication auth,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) Integer lowStockThreshold) {
        return service.adminDashboard(auth, fromDate, toDate, lowStockThreshold);
    }

    @GetMapping("/player")
    @PreAuthorize("hasRole('PLAYER')")
    @Operation(summary = "Dashboard - Player personal points, leaderboard rank, and tournament summary")
    public PlayerDashboardReport playerDashboard() {
        return service.playerDashboard(actor());
    }
}
