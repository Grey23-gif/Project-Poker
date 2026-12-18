package com.pokercafe.tournament;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.tournament.TournamentModels.*;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Tournaments")
@RestController
@RequestMapping("/api/v1/tournaments")
@SecurityRequirement(name = "bearer")
public class TournamentController {
    private final TournamentSessionService service;

    public TournamentController(TournamentSessionService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament - List paginated tournament sessions")
    public Page<SessionView> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean archived) {
        return service.list(page, size, sort, q, status, archived);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament - Read session detail including snapshot, clock, and results")
    public SessionDetail detail(@PathVariable UUID id) {
        return service.detail(id);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament - Read audit & statistics adjustment history")
    public List<SessionHistoryEvent> history(@PathVariable UUID id) {
        return service.history(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('TOUR_OPERATE', 'TOUR_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tournament - Create tournament session from active template")
    public SessionDetail create(@Valid @RequestBody CreateSessionInput input) {
        return service.create(actor(), input);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('TOUR_OPERATE', 'TOUR_MANAGE')")
    @Operation(summary = "Tournament - Update pre-start session metadata")
    public SessionDetail update(@PathVariable UUID id, @Valid @RequestBody UpdateSessionInput input) {
        return service.update(actor(), id, input);
    }

    @PostMapping("/{id}/close-buy-in")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament - Close buy-in and re-entry registration")
    public SessionDetail closeBuyIn(@PathVariable UUID id,
            @Valid @RequestBody(required = false) CloseBuyInInput input) {
        return service.closeBuyIn(actor(), id, input);
    }

    @PostMapping("/{id}/statistics-adjustments")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament - Adjust entries, unique players, remaining, or issued chips with reason")
    public SessionDetail adjustStatistics(@PathVariable UUID id, @Valid @RequestBody StatisticsAdjustmentInput input) {
        return service.adjustStatistics(actor(), id, input);
    }

    @PostMapping("/{id}/reset")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament - Reset tournament while preserving cancelled snapshot history")
    public SessionDetail reset(@PathVariable UUID id, @Valid @RequestBody ResetSessionInput input) {
        return service.reset(actor(), id, input);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament - Cancel pre-completion tournament session")
    public SessionDetail cancel(@PathVariable UUID id, @Valid @RequestBody CancelSessionInput input) {
        return service.cancel(actor(), id, input);
    }

    @PostMapping("/{id}/end")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament - Finalize results, stop clock, and generate pending reward batch")
    public SessionDetail end(@PathVariable UUID id, @Valid @RequestBody(required = false) EndSessionInput input) {
        return service.end(actor(), id, input);
    }
}
