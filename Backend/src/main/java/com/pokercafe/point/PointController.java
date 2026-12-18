package com.pokercafe.point;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.point.PointModels.*;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Player points")
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearer")
public class PointController {
    private final PointService pointService;

    public PointController(PointService pointService) {
        this.pointService = pointService;
    }

    @GetMapping("/point-requests")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('POINT_VIEW')")
    @Operation(summary = "Points - List paginated point requests")
    public Page<PointRequestSummary> listRequests(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) UUID sessionId,
            @RequestParam(required = false) UUID playerId,
            @RequestParam(required = false) String q) {
        return pointService.listRequests(page, size, sort, status, kind, sessionId, playerId, q);
    }

    @GetMapping("/point-requests/{id}")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('POINT_VIEW')")
    @Operation(summary = "Points - Read point request detail")
    public PointRequestDetail requestDetail(@PathVariable UUID id) {
        return pointService.requestDetail(id);
    }

    @PostMapping("/point-requests")
    @PreAuthorize("hasAuthority('POINT_REQUEST')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Points - Create manual adjustment or TOP tournament reward request")
    public PointRequestDetail createRequest(@Valid @RequestBody CreatePointRequestInput input) {
        return pointService.createRequest(actor(), input);
    }

    @PostMapping("/point-requests/{id}/approve")
    @PreAuthorize("hasAuthority('POINT_APPROVE')")
    @Operation(summary = "Points - Approve pending point request and commit immutable ledger")
    public PointRequestDetail approve(@PathVariable UUID id,
            @Valid @RequestBody(required = false) ApprovePointRequestInput input) {
        return pointService.approve(actor(), id, input);
    }

    @PostMapping("/point-requests/{id}/reject")
    @PreAuthorize("hasAuthority('POINT_APPROVE')")
    @Operation(summary = "Points - Reject pending point request")
    public PointRequestDetail reject(@PathVariable UUID id, @Valid @RequestBody RejectPointRequestInput input) {
        return pointService.reject(actor(), id, input);
    }

    @GetMapping("/point-transactions")
    @PreAuthorize("!hasRole('PLAYER') and hasAuthority('POINT_VIEW')")
    @Operation(summary = "Points - List approved immutable point ledger transactions")
    public Page<PointTransactionView> listTransactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) UUID playerId,
            @RequestParam(required = false) String kind,
            @RequestParam(required = false) UUID sessionId,
            @RequestParam(required = false) String q) {
        return pointService.listTransactions(page, size, sort, playerId, kind, sessionId, q);
    }

    @GetMapping("/players/{id}/points")
    @PreAuthorize("(hasRole('PLAYER') and #id.toString() == authentication.name) or (!hasRole('PLAYER') and hasAuthority('POINT_VIEW'))")
    @Operation(summary = "Points - Read player point balance, tier, stats and transactions")
    public PlayerPointsSummary playerPoints(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return pointService.playerPoints(id, page, size, sort);
    }

    @GetMapping("/me/point-transactions")
    @PreAuthorize("hasRole('PLAYER')")
    @Operation(summary = "Points - Read own immutable point transaction history")
    public Page<PointTransactionView> myTransactions(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return pointService.listTransactions(page, size, sort, actor(), null, null, null);
    }
}
