package com.pokercafe.tournament;

import com.pokercafe.common.CoreQueries.Page;
import com.pokercafe.tournament.TournamentModels.*;
import static com.pokercafe.common.CoreQueries.actor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Tournament templates")
@RestController
@RequestMapping("/api/v1/tournament-templates")
@SecurityRequirement(name = "bearer")
public class TournamentTemplateController {
    private final TournamentTemplateService service;

    public TournamentTemplateController(TournamentTemplateService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament Template - List paginated templates")
    public Page<TemplateSummary> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean retired) {
        return service.list(page, size, sort, q, retired);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TOUR_VIEW')")
    @Operation(summary = "Tournament Template - Read template detail")
    public TemplateDetail detail(@PathVariable UUID id) {
        return service.detail(id);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('TOUR_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tournament Template - Create template")
    public TemplateDetail create(@Valid @RequestBody CreateTemplateInput input) {
        return service.create(actor(), input);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('TOUR_MANAGE')")
    @Operation(summary = "Tournament Template - Update or retire template")
    public TemplateDetail update(@PathVariable UUID id, @Valid @RequestBody UpdateTemplateInput input) {
        return service.update(actor(), id, input);
    }

    @PostMapping("/{id}/copy")
    @PreAuthorize("hasAuthority('TOUR_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Tournament Template - Copy template")
    public TemplateDetail copy(@PathVariable UUID id, @Valid @RequestBody(required = false) CopyTemplateInput input) {
        return service.copy(actor(), id, input);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('TOUR_MANAGE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Tournament Template - Delete unused template")
    public void delete(@PathVariable UUID id) {
        service.delete(actor(), id);
    }
}
