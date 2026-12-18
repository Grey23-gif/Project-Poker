package com.pokercafe.tournament;

import com.pokercafe.tournament.TournamentModels.ClockCommandInput;
import com.pokercafe.tournament.TournamentModels.ClockView;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Tournament clock")
@RestController
@RequestMapping("/api/v1/tournaments/{sessionId}/clock")
@SecurityRequirement(name = "bearer")
public class TournamentClockController {
    private final TournamentClockService clockService;

    public TournamentClockController(TournamentClockService clockService) {
        this.clockService = clockService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament Clock - Read projected real-time clock state")
    public ClockView getClock(@PathVariable UUID sessionId) {
        return clockService.getClock(sessionId);
    }

    @PostMapping("/start")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Start tournament clock")
    public ClockView start(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.start(actor(), sessionId, input);
    }

    @PostMapping("/pause")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Pause tournament clock")
    public ClockView pause(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.pause(actor(), sessionId, input);
    }

    @PostMapping("/resume")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Resume tournament clock")
    public ClockView resume(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.resume(actor(), sessionId, input);
    }

    @PostMapping("/next-level")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Advance to next stage")
    public ClockView nextLevel(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.nextLevel(actor(), sessionId, input);
    }

    @PostMapping("/previous-level")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Return to previous stage")
    public ClockView previousLevel(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.previousLevel(actor(), sessionId, input);
    }

    @PostMapping("/reset-level")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Clock - Reset current stage timer")
    public ClockView resetLevel(@PathVariable UUID sessionId, @Valid @RequestBody ClockCommandInput input) {
        return clockService.resetLevel(actor(), sessionId, input);
    }
}
