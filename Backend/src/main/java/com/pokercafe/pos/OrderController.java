package com.pokercafe.pos;

import com.pokercafe.common.CoreQueries;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@Tag(name = "POS order management")
@RestController
@RequestMapping("/api/v1/orders")
@SecurityRequirement(name = "bearer")
public class OrderController {
    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - List with pagination, filtering and allowlisted sorting")
    public CoreQueries.Page<OrderService.OrderView> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID shiftId,
            @RequestParam(required = false) String paymentMethod) {
        return orders.list(page, size, sort, q, status, shiftId, paymentMethod);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Read detail with items and payment snapshot")
    public OrderService.OrderDetail detail(@PathVariable UUID id) {
        return orders.detail(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Create a DRAFT order")
    public OrderService.OrderDetail create(Authentication auth, @Valid @RequestBody OrderService.CreateOrderInput input) {
        return orders.create(CoreQueries.actor(), auth, input);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Update DRAFT metadata and discount")
    public OrderService.OrderDetail update(@PathVariable UUID id, Authentication auth,
            @Valid @RequestBody OrderService.UpdateOrderInput input) {
        return orders.update(CoreQueries.actor(), auth, id, input);
    }

    @PostMapping("/{id}/items")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Add item snapshot to DRAFT order")
    public OrderService.OrderDetail addItem(@PathVariable UUID id,
            @Valid @RequestBody OrderService.OrderItemInput input) {
        return orders.addItem(CoreQueries.actor(), id, input);
    }

    @PatchMapping("/{id}/items/{itemId}")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Update item quantity/notes and refresh snapshot price on DRAFT order")
    public OrderService.OrderDetail updateItem(@PathVariable UUID id, @PathVariable UUID itemId,
            @Valid @RequestBody OrderService.UpdateItemInput input) {
        return orders.updateItem(CoreQueries.actor(), id, itemId, input);
    }

    @DeleteMapping("/{id}/items/{itemId}")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Remove item from DRAFT order")
    public OrderService.OrderDetail deleteItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        return orders.deleteItem(CoreQueries.actor(), id, itemId);
    }

    @PostMapping("/{id}/refresh-prices")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Refresh DRAFT item unit prices from current catalog")
    public OrderService.OrderDetail refreshPrices(@PathVariable UUID id) {
        return orders.refreshPrices(CoreQueries.actor(), id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('POS_CANCEL')")
    @Operation(summary = "Order - Cancel an unpaid DRAFT or PENDING_PAYMENT order")
    public OrderService.OrderDetail cancel(@PathVariable UUID id,
            @Valid @RequestBody(required = false) OrderService.CancelInput input) {
        return orders.cancel(CoreQueries.actor(), id, input);
    }

    @PostMapping("/{id}/checkout")
    @PreAuthorize("hasAuthority('POS_ORDER')")
    @Operation(summary = "Order - Checkout with CASH or initiate BANK_TRANSFER using Idempotency-Key")
    public OrderService.OrderDetail checkout(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody OrderService.CheckoutInput input) {
        return orders.checkout(CoreQueries.actor(), id, key, input);
    }

    @PostMapping("/{id}/payment/confirm")
    @PreAuthorize("hasAuthority('PAYMENT_CONFIRM')")
    @Operation(summary = "Order - Confirm pending BANK_TRANSFER payment and deduct inventory")
    public OrderService.OrderDetail confirmPayment(@PathVariable UUID id,
            @RequestHeader("Idempotency-Key") UUID key,
            @Valid @RequestBody(required = false) OrderService.ConfirmPaymentInput input) {
        return orders.confirmPayment(CoreQueries.actor(), id, key, input);
    }
}
