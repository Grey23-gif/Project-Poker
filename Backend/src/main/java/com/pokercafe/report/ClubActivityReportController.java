package com.pokercafe.report;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.report.ReportModels.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Tournament, player & point reports")
@RestController
@RequestMapping("/api/v1/reports")
@SecurityRequirement(name = "bearer")
public class ClubActivityReportController {
    private final ClubActivityReportService service;

    public ClubActivityReportController(ClubActivityReportService service) {
        this.service = service;
    }

    @GetMapping("/tournaments")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Tournament summary and paginated session breakdown")
    public TournamentReport tournaments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String status) {
        return service.tournamentReport(page, size, sort, fromDate, toDate, status);
    }

    @GetMapping("/tournaments/participants")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Tournament player participation frequency and rewards")
    public Page<TournamentParticipantReportRow> tournamentParticipants(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "totalEntries,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String q) {
        return service.tournamentParticipantsReport(page, size, sort, fromDate, toDate, q);
    }

    @GetMapping("/players")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Player membership and activity report without PII")
    public PlayerReport players(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "balance,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String tier,
            @RequestParam(required = false) String q) {
        return service.playerReport(page, size, sort, fromDate, toDate, tier, q);
    }

    @GetMapping("/points")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('REPORT_VIEW')")
    @Operation(summary = "Report - Point ledger summary, reconciliation, and transactions")
    public PointReport points(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) UUID playerId) {
        return service.pointReport(page, size, sort, fromDate, toDate, kind, playerId);
    }
}
