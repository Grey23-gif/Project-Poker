package com.pokercafe.table;

import com.pokercafe.common.CoreQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Table seat assignment")
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearer")
public class SeatAssignmentController {
    private final SeatAssignmentService seats;

    public SeatAssignmentController(SeatAssignmentService seats) {
        this.seats = seats;
    }

    @GetMapping("/tables/{id}/assignments")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_VIEW'))")
    @Operation(summary = "Seat - List active or historical seat assignments for a table")
    public List<SeatAssignmentService.AssignmentView> listByTable(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return seats.listByTable(id, activeOnly);
    }

    @PostMapping("/tables/{id}/assignments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_OPERATE'))")
    @Operation(summary = "Seat - Assign an active player to a physical table seat")
    public SeatAssignmentService.AssignmentView assign(
            @PathVariable UUID id,
            @Valid @RequestBody SeatAssignmentService.AssignInput input) {
        return seats.assign(CoreQueries.actor(), id, input);
    }

    @PostMapping("/assignments/{id}/transfer")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_OPERATE'))")
    @Operation(summary = "Seat - Atomically transfer a seated player to another seat or table")
    public SeatAssignmentService.AssignmentView transfer(
            @PathVariable UUID id,
            @Valid @RequestBody SeatAssignmentService.TransferInput input) {
        return seats.transfer(CoreQueries.actor(), id, input);
    }

    @PostMapping("/assignments/{id}/release")
    @PreAuthorize("hasRole('ADMIN') or (hasRole('CASHIER') and hasAuthority('TOUR_OPERATE'))")
    @Operation(summary = "Seat - Release an occupied seat")
    public SeatAssignmentService.AssignmentView release(@PathVariable UUID id) {
        return seats.release(CoreQueries.actor(), id);
    }
}
