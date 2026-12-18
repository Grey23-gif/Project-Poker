package com.pokercafe.tournament;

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

@Tag(name = "Tournament participants")
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearer")
public class TournamentParticipantController {
    private final TournamentParticipantService service;

    public TournamentParticipantController(TournamentParticipantService service) {
        this.service = service;
    }

    @GetMapping("/tournaments/{sessionId}/participants")
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament Participant - List session participants")
    public List<ParticipantView> list(@PathVariable UUID sessionId) {
        return service.listBySession(sessionId);
    }

    @PostMapping("/tournaments/{sessionId}/participants")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tournament Participant - Register BUY_IN or RE_ENTRY with optional table seat")
    public ParticipantView register(@PathVariable UUID sessionId, @Valid @RequestBody RegisterParticipantInput input) {
        return service.register(actor(), sessionId, input);
    }

    @PatchMapping("/tournaments/{sessionId}/participants/{participantId}")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Participant - Check in or update chip stack")
    public ParticipantView update(@PathVariable UUID sessionId, @PathVariable UUID participantId,
            @Valid @RequestBody UpdateParticipantInput input) {
        return service.update(actor(), sessionId, participantId, input);
    }

    @PostMapping("/tournaments/{sessionId}/participants/{participantId}/eliminate")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @Operation(summary = "Tournament Participant - Eliminate participant and release linked seat")
    public ParticipantView eliminate(@PathVariable UUID sessionId, @PathVariable UUID participantId,
            @Valid @RequestBody(required = false) EliminateParticipantInput input) {
        return service.eliminate(actor(), sessionId, participantId, input);
    }

    @DeleteMapping("/tournaments/{sessionId}/participants/{participantId}")
    @PreAuthorize("hasAuthority('TOUR_OPERATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Tournament Participant - Void an eligible unplayed registration, preserve history and release seat")
    public void cancelRegistration(@PathVariable UUID sessionId, @PathVariable UUID participantId,
            @Valid @RequestBody(required = false) CancelSessionInput input) {
        service.cancelRegistration(actor(), sessionId, participantId, input == null ? null : input.reason());
    }

    @GetMapping("/players/{id}/tournaments")
    @PreAuthorize("(hasRole('PLAYER') and #id.toString() == authentication.name) or (!hasRole('PLAYER') and hasAuthority('TOUR_VIEW'))")
    @Operation(summary = "Tournament Participant - Read player's tournament history")
    public List<ParticipantView> playerHistory(@PathVariable UUID id) {
        return service.listByPlayer(id);
    }
}
