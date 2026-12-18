package com.pokercafe.pos;

import com.pokercafe.common.CoreQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Payment management")
@RestController
@RequestMapping("/api/v1/payments")
@SecurityRequirement(name = "bearer")
public class PaymentController {
    private final OrderService orders;

    public PaymentController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PAYMENT_VIEW')")
    @Operation(summary = "Payment - List payment history with pagination and filtering")
    public CoreQueries.Page<OrderService.PaymentView> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String method,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return orders.listPayments(page, size, sort, shiftId, method, status, q);
    }
}
