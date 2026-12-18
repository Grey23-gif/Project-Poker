package com.pokercafe.shift;

import com.pokercafe.common.CoreQueries;
import com.pokercafe.pos.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Shift management")
@RestController
@RequestMapping("/api/v1")
@SecurityRequirement(name = "bearer")
public class ShiftController {
    private final ShiftService shifts;
    private final OrderService orders;

    public ShiftController(ShiftService shifts, OrderService orders) {
        this.shifts = shifts;
        this.orders = orders;
    }

    @GetMapping("/shift-templates")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - List active shift templates")
    public List<ShiftService.ShiftTemplateView> templates() {
        return shifts.templates();
    }

    @GetMapping("/shifts")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - List with pagination, filtering and allowlisted sorting")
    public CoreQueries.Page<ShiftService.ShiftView> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "openedAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) LocalDate businessDate) {
        return shifts.list(page, size, sort, q, status, businessDate);
    }

    @GetMapping("/shifts/current")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - Read currently open shift")
    public ShiftService.ShiftView current() {
        return shifts.current();
    }

    @GetMapping("/shifts/{id}")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - Read by identifier")
    public ShiftService.ShiftView detail(@PathVariable UUID id) {
        return shifts.detail(id);
    }

    @GetMapping("/shifts/{id}/summary")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - Read live or reconciled financial summary")
    public ShiftService.ShiftSummary summary(@PathVariable UUID id) {
        return shifts.summary(id);
    }

    @GetMapping("/shifts/{id}/orders")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    @Operation(summary = "Shift - List paginated orders belonging to this shift")
    public CoreQueries.Page<OrderService.OrderView> shiftOrders(
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String status) {
        shifts.detail(id);
        return orders.list(page, size, sort, null, status, id, null);
    }

    @PostMapping("/shifts/open")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_OPERATE')")
    @Operation(summary = "Shift - Open a new single active shift")
    public ShiftService.ShiftView open(@Valid @RequestBody ShiftService.OpenInput input) {
        return shifts.open(CoreQueries.actor(), input);
    }

    @PostMapping("/shifts/{id}/close")
    @PreAuthorize("hasAuthority('SHIFT_OPERATE')")
    @Operation(summary = "Shift - Close active shift with cash reconciliation")
    public ShiftService.ShiftView close(@PathVariable UUID id, @Valid @RequestBody ShiftService.CloseInput input) {
        return shifts.close(CoreQueries.actor(), id, input);
    }
}
