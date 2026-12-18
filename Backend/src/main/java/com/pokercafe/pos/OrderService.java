package com.pokercafe.pos;

import com.pokercafe.audit.SecurityAudit;
import com.pokercafe.common.*;
import com.pokercafe.shift.ShiftService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
    public static final BigDecimal CASHIER_MAX_DISCOUNT = new BigDecimal("15.00");
    private static final DateTimeFormatter CODE_DATE = DateTimeFormatter.ofPattern("yyMMdd");

    public record Pricing(long subtotal, BigDecimal discountPercent, long discountAmount, long total) {}
    public record OrderItemInput(@NotNull UUID productId, @NotNull @Positive Integer quantity,
            @Size(max = 500) String notes) {}
    public record CreateOrderInput(UUID customerId, @Size(max = 150) String customerName,
            @Pattern(regexp = "[+0-9 ()-]{0,32}") String customerPhone, @Size(max = 100) String tableLabel,
            @Size(max = 1000) String notes,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal discountPercent,
            List<@Valid OrderItemInput> items) {}
    public record UpdateOrderInput(UUID customerId, @Size(max = 150) String customerName,
            @Pattern(regexp = "[+0-9 ()-]{0,32}") String customerPhone, @Size(max = 100) String tableLabel,
            @Size(max = 1000) String notes,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal discountPercent) {}
    public record UpdateItemInput(@Positive Integer quantity, @Size(max = 500) String notes) {}
    public record CancelInput(@Size(max = 500) String reason) {}
    public record CheckoutInput(@NotBlank @Pattern(regexp = "CASH|BANK_TRANSFER") String method,
            @PositiveOrZero Long amountReceived, @Size(max = 120) String providerReference) {}
    public record ConfirmPaymentInput(@Size(max = 120) String providerReference) {}

    public record OrderItemView(UUID id, UUID productId, String productName, long unitPrice, int quantity,
            long lineTotal, String notes) {}
    public record PaymentView(UUID orderId, String orderNumber, String method, String status, long orderTotal,
            long amountReceived, long changeAmount, String providerReference, UUID shiftId,
            UUID createdBy, UUID confirmedBy, OffsetDateTime createdAt, OffsetDateTime confirmedAt) {}
    public record OrderView(UUID id, String number, String status, UUID cashierId, String cashierName,
            UUID shiftId, UUID customerId, String customerName, String customerPhone, String tableLabel,
            String notes, BigDecimal discountPercent, long subtotal, long discountAmount, long total,
            String paymentMethod, String paymentStatus, OffsetDateTime createdAt, OffsetDateTime paidAt,
            OffsetDateTime cancelledAt, String cancelReason) {}
    public record OrderDetail(OrderView order, List<OrderItemView> items, PaymentView payment) {}

    private record LockedOrder(UUID id, String number, String status, UUID shiftId, UUID checkoutKey,
            BigDecimal discountPercent, long subtotal, long total) {}
    private record LockedProduct(UUID id, String code, String name, long price, boolean available, Integer stock) {}
    private record LockedItem(UUID id, UUID productId, String productName, long unitPrice, int quantity) {}
    private record PeekPayment(String orderStatus, UUID shiftId, UUID checkoutKey, String payMethod, String payStatus,
            long amountReceived, String providerReference, UUID confirmKey) {}

    private static final String ORDER_SELECT = """
            SELECT o.id, o.number, o.status, o.cashier_id, u.full_name AS cashier_name,
                   o.shift_id, o.customer_id, o.customer_name, o.customer_phone, o.table_label,
                   o.notes, o.discount_percent, o.subtotal, (o.subtotal - o.total) AS discount_amount, o.total,
                   p.method AS payment_method, p.status AS payment_status,
                   o.created_at, o.paid_at, o.cancelled_at, o.cancel_reason
            """;
    private static final String ORDER_FROM = """
            FROM orders o
            JOIN users u ON u.id = o.cashier_id
            LEFT JOIN payments p ON p.order_id = o.id
            WHERE true
            """;

    private final JdbcTemplate db;
    private final CoreQueries queries;
    private final SecurityAudit audit;

    public OrderService(JdbcTemplate db, CoreQueries queries, SecurityAudit audit) {
        this.db = db;
        this.queries = queries;
        this.audit = audit;
    }

    public static Pricing calculatePricing(long subtotal, BigDecimal discountPercent) {
        if (subtotal < 0) throw new BusinessException("Subtotal cannot be negative");
        BigDecimal pct = discountPercent == null
                ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : discountPercent.setScale(2, RoundingMode.HALF_UP);
        if (pct.compareTo(BigDecimal.ZERO) < 0 || pct.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BusinessException("Discount percent must be between 0 and 100");
        }
        long discountAmount = BigDecimal.valueOf(subtotal)
                .multiply(pct)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
        return new Pricing(subtotal, pct, discountAmount, subtotal - discountAmount);
    }

    public CoreQueries.Page<OrderView> list(int page, int size, String sort, String q, String status,
            UUID shiftId, String paymentMethod) {
        if (status != null && !status.isBlank()
                && !Set.of("DRAFT", "PENDING_PAYMENT", "PAID", "COMPLETED", "CANCELLED").contains(status)) {
            throw new BusinessException("Invalid order status filter");
        }
        if (paymentMethod != null && !paymentMethod.isBlank() && !Set.of("CASH", "BANK_TRANSFER").contains(paymentMethod)) {
            throw new BusinessException("Invalid payment method filter");
        }
        var args = new ArrayList<Object>();
        String from = ORDER_FROM
                + CoreQueries.filter(args, "strpos(lower(o.number||' '||coalesce(o.customer_name,'')||' '||coalesce(o.table_label,'')||' '||u.full_name),lower(?))>0", q)
                + CoreQueries.filter(args, "o.status=?", status)
                + CoreQueries.filter(args, "o.shift_id=?", shiftId)
                + CoreQueries.filter(args, "p.method=?", paymentMethod);
        return queries.page(OrderView.class, ORDER_SELECT.replaceFirst("(?i)^\\s*SELECT\\s+", ""), from, args,
                page, size, sort, Map.of("createdAt", "o.created_at", "total", "o.total", "number", "o.number"), "o.id");
    }

    public CoreQueries.Page<PaymentView> listPayments(int page, int size, String sort, UUID shiftId,
            String method, String status, String q) {
        if (method != null && !method.isBlank() && !Set.of("CASH", "BANK_TRANSFER").contains(method)) {
            throw new BusinessException("Invalid payment method filter");
        }
        if (status != null && !status.isBlank() && !Set.of("PENDING", "CONFIRMED", "CANCELLED").contains(status)) {
            throw new BusinessException("Invalid payment status filter");
        }
        var args = new ArrayList<Object>();
        String from = """
                FROM payments p
                JOIN orders o ON o.id = p.order_id
                WHERE true
                """
                + CoreQueries.filter(args, "p.shift_id=?", shiftId)
                + CoreQueries.filter(args, "p.method=?", method)
                + CoreQueries.filter(args, "p.status=?", status)
                + CoreQueries.filter(args, "strpos(lower(o.number||' '||coalesce(p.provider_reference,'')),lower(?))>0", q);
        String projection = """
                p.order_id, o.number AS order_number, p.method, p.status, o.total AS order_total,
                p.amount_received, p.change_amount, p.provider_reference, p.shift_id,
                p.created_by, p.confirmed_by, p.created_at, p.confirmed_at
                """;
        return queries.page(PaymentView.class, projection, from, args, page, size, sort,
                Map.of("createdAt", "p.created_at", "amountReceived", "p.amount_received"), "p.order_id");
    }

    public OrderDetail detail(UUID orderId) {
        OrderView order = queries.one(OrderView.class, ORDER_SELECT + ORDER_FROM + " AND o.id = ?", orderId);
        List<OrderItemView> items = db.query("""
                SELECT id, product_id, product_name, unit_price, quantity, (unit_price * quantity) AS line_total, notes
                FROM order_items WHERE order_id = ? ORDER BY created_at, id
                """, (rs, n) -> new OrderItemView(
                rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getString("product_name"), rs.getLong("unit_price"), rs.getInt("quantity"),
                rs.getLong("line_total"), rs.getString("notes")), orderId);
        PaymentView payment = db.query("""
                SELECT p.order_id, o.number AS order_number, p.method, p.status, o.total AS order_total,
                       p.amount_received, p.change_amount, p.provider_reference, p.shift_id,
                       p.created_by, p.confirmed_by, p.created_at, p.confirmed_at
                FROM payments p JOIN orders o ON o.id = p.order_id WHERE p.order_id = ?
                """, (rs, n) -> new PaymentView(
                rs.getObject("order_id", UUID.class), rs.getString("order_number"),
                rs.getString("method"), rs.getString("status"), rs.getLong("order_total"),
                rs.getLong("amount_received"), rs.getLong("change_amount"),
                rs.getString("provider_reference"), rs.getObject("shift_id", UUID.class),
                rs.getObject("created_by", UUID.class), rs.getObject("confirmed_by", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("confirmed_at", OffsetDateTime.class)),
                orderId).stream().findFirst().orElse(null);
        return new OrderDetail(order, items, payment);
    }

    @Transactional
    public OrderDetail create(UUID actor, Authentication auth, CreateOrderInput input) {
        BigDecimal discount = input.discountPercent() == null ? BigDecimal.ZERO : input.discountPercent();
        checkDiscountPermission(discount, auth);
        CustomerMeta customer = resolveCustomer(input.customerId(), input.customerName(), input.customerPhone());
        Instant now = Instant.now();
        String number = "POS-" + now.atZone(ShiftService.CLUB_ZONE).toLocalDate().format(CODE_DATE)
                + "-" + String.format("%04d", db.queryForObject("SELECT nextval('order_number_seq')", Long.class));
        UUID orderId = db.queryForObject("""
                INSERT INTO orders(number, cashier_id, customer_id, customer_name, customer_phone, table_label, notes, discount_percent, subtotal, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, 'DRAFT') RETURNING id
                """, UUID.class, number, actor, customer.id(), customer.name(), customer.phone(),
                trimToNull(input.tableLabel()), trimToNull(input.notes()), discount);
        if (input.items() != null && !input.items().isEmpty()) {
            Map<UUID, LockedProduct> lockedProducts = lockProductsShare(
                    input.items().stream().map(OrderItemInput::productId).toList());
            for (OrderItemInput item : input.items()) {
                LockedProduct prod = lockedProducts.get(item.productId());
                if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
                db.update("""
                        INSERT INTO order_items(order_id, product_id, product_name, unit_price, quantity, notes)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """, orderId, prod.id(), prod.name(), prod.price(), item.quantity(), trimToNull(item.notes()));
            }
            recalculateSubtotal(orderId);
        }
        audit.record("ORDER_CREATED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail update(UUID actor, Authentication auth, UUID orderId, UpdateOrderInput input) {
        LockedOrder locked = lockDraftOrder(orderId);
        if (input.discountPercent() != null) {
            checkDiscountPermission(input.discountPercent(), auth);
        }
        CustomerMeta customer = input.customerId() != null
                ? resolveCustomer(input.customerId(), input.customerName(), input.customerPhone())
                : new CustomerMeta(null, trimToNull(input.customerName()), trimToNull(input.customerPhone()));
        if (input.customerId() != null) {
            db.update("""
                    UPDATE orders SET customer_id=?, customer_name=?, customer_phone=?,
                    table_label=coalesce(?, table_label), notes=coalesce(?, notes),
                    discount_percent=coalesce(?, discount_percent), version=version+1 WHERE id=?
                    """, customer.id(), customer.name(), customer.phone(), trimToNull(input.tableLabel()),
                    trimToNull(input.notes()), input.discountPercent(), orderId);
        } else {
            db.update("""
                    UPDATE orders SET customer_name=coalesce(?, customer_name), customer_phone=coalesce(?, customer_phone),
                    table_label=coalesce(?, table_label), notes=coalesce(?, notes),
                    discount_percent=coalesce(?, discount_percent), version=version+1 WHERE id=?
                    """, customer.name(), customer.phone(), trimToNull(input.tableLabel()),
                    trimToNull(input.notes()), input.discountPercent(), orderId);
        }
        audit.record("ORDER_UPDATED", actor, orderId.toString(), true);
        if (input.discountPercent() != null && input.discountPercent().compareTo(locked.discountPercent()) != 0) {
            audit.record("ORDER_DISCOUNT_CHANGED", actor, orderId.toString(), true);
        }
        return detail(orderId);
    }

    @Transactional
    public OrderDetail addItem(UUID actor, UUID orderId, OrderItemInput input) {
        lockDraftOrder(orderId);
        LockedProduct prod = lockProductsShare(List.of(input.productId())).get(input.productId());
        if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
        db.update("""
                INSERT INTO order_items(order_id, product_id, product_name, unit_price, quantity, notes)
                VALUES (?, ?, ?, ?, ?, ?)
                """, orderId, prod.id(), prod.name(), prod.price(), input.quantity(), trimToNull(input.notes()));
        recalculateSubtotal(orderId);
        audit.record("ORDER_UPDATED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail updateItem(UUID actor, UUID orderId, UUID itemId, UpdateItemInput input) {
        lockDraftOrder(orderId);
        LockedItem existing = queries.one(LockedItem.class,
                "SELECT id, product_id, product_name, unit_price, quantity FROM order_items WHERE id = ? AND order_id = ? FOR UPDATE",
                itemId, orderId);
        LockedProduct prod = lockProductsShare(List.of(existing.productId())).get(existing.productId());
        if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
        db.update("""
                UPDATE order_items SET product_name=?, unit_price=?, quantity=coalesce(?, quantity),
                notes=coalesce(?, notes) WHERE id=? AND order_id=?
                """, prod.name(), prod.price(), input.quantity(), trimToNull(input.notes()), itemId, orderId);
        recalculateSubtotal(orderId);
        audit.record("ORDER_UPDATED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail deleteItem(UUID actor, UUID orderId, UUID itemId) {
        lockDraftOrder(orderId);
        int deleted = db.update("DELETE FROM order_items WHERE id = ? AND order_id = ?", itemId, orderId);
        if (deleted == 0) throw new ResourceNotFoundException("Order item not found");
        recalculateSubtotal(orderId);
        audit.record("ORDER_UPDATED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail refreshPrices(UUID actor, UUID orderId) {
        lockDraftOrder(orderId);
        List<LockedItem> items = loadItems(orderId);
        if (!items.isEmpty()) {
            Map<UUID, LockedProduct> products = lockProductsShare(items.stream().map(LockedItem::productId).toList());
            for (LockedItem item : items) {
                LockedProduct prod = products.get(item.productId());
                if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
                db.update("UPDATE order_items SET product_name=?, unit_price=? WHERE id=?",
                        prod.name(), prod.price(), item.id());
            }
            recalculateSubtotal(orderId);
        }
        audit.record("ORDER_UPDATED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail cancel(UUID actor, UUID orderId, CancelInput input) {
        LockedOrder order = lockAnyOrder(orderId);
        if ("PAID".equals(order.status()) || "COMPLETED".equals(order.status())) {
            throw new ConflictException("Paid orders cannot be cancelled");
        }
        if ("CANCELLED".equals(order.status())) {
            throw new ConflictException("Order is already cancelled");
        }
        if ("PENDING_PAYMENT".equals(order.status())) {
            db.update("UPDATE payments SET status = 'CANCELLED' WHERE order_id = ? AND status = 'PENDING'", orderId);
        }
        String reason = input == null ? null : trimToNull(input.reason());
        db.update("""
                UPDATE orders SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = clock_timestamp(),
                cancel_reason = ?, version = version + 1 WHERE id = ?
                """, actor, reason, orderId);
        audit.record("ORDER_CANCELLED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    @Transactional
    public OrderDetail checkout(UUID actor, UUID orderId, UUID idempotencyKey, CheckoutInput input) {
        if (queries.exists("SELECT 1 FROM orders WHERE checkout_key = ? AND id <> ?", idempotencyKey, orderId)) {
            throw new ConflictException("Idempotency-Key already used for another order");
        }
        PeekPayment peek = peekOrder(orderId);
        if (peek.checkoutKey() != null) {
            return verifyCheckoutReplay(orderId, idempotencyKey, input, peek);
        }
        // Acquire shift lock BEFORE order lock to prevent deadlocks with ShiftService.close.
        List<UUID> openShifts = db.queryForList("SELECT id FROM shifts WHERE closed_at IS NULL FOR UPDATE", UUID.class);
        if (openShifts.isEmpty()) {
            // Re-check once in case a concurrent thread committed checkout before the shift closed.
            PeekPayment after = peekOrder(orderId);
            if (after.checkoutKey() != null) return verifyCheckoutReplay(orderId, idempotencyKey, input, after);
            throw new ConflictException("An active open shift is required for checkout");
        }
        UUID shiftId = openShifts.getFirst();
        LockedOrder order = lockAnyOrder(orderId);
        if (order.checkoutKey() != null) {
            return verifyCheckoutReplay(orderId, idempotencyKey, input, peekOrder(orderId));
        }
        if (!"DRAFT".equals(order.status())) {
            throw new ConflictException("Only DRAFT orders can be checked out");
        }
        List<LockedItem> items = loadItems(orderId);
        if (items.isEmpty()) {
            throw new BusinessException("Order must contain at least one item");
        }
        long computedSubtotal = items.stream().mapToLong(i -> Math.multiplyExact(i.unitPrice(), (long) i.quantity())).sum();
        Pricing pricing = calculatePricing(computedSubtotal, order.discountPercent());
        if (computedSubtotal != order.subtotal()) {
            db.update("UPDATE orders SET subtotal = ? WHERE id = ?", computedSubtotal, orderId);
        }

        // Lock all distinct products in ascending UUID order to avoid deadlocks across multi-item checkouts.
        Map<UUID, LockedProduct> products = lockProductsUpdate(items.stream().map(LockedItem::productId).toList());
        Map<UUID, Long> requiredByProduct = new LinkedHashMap<>();
        for (LockedItem item : items) {
            LockedProduct prod = products.get(item.productId());
            if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
            if (prod.price() != item.unitPrice()) {
                throw new ConflictException("Product price changed for " + prod.code() + "; refresh draft prices before checkout");
            }
            requiredByProduct.merge(prod.id(), (long) item.quantity(), Long::sum);
        }
        for (var entry : requiredByProduct.entrySet()) {
            LockedProduct prod = products.get(entry.getKey());
            if (prod.stock() != null && prod.stock() < entry.getValue()) {
                throw new ConflictException("Insufficient stock for product " + prod.code());
            }
        }

        if ("CASH".equals(input.method())) {
            if (input.amountReceived() == null || input.amountReceived() < pricing.total()) {
                throw new BusinessException("Cash received must be at least order total");
            }
            long change = input.amountReceived() - pricing.total();
            boolean deducted = deductInventoryForOrder(actor, items, products);
            db.update("""
                    INSERT INTO payments(order_id, method, status, amount_received, change_amount, provider_reference,
                                         created_by, confirmed_by, confirmed_at, shift_id)
                    VALUES (?, 'CASH', 'CONFIRMED', ?, ?, ?, ?, ?, clock_timestamp(), ?)
                    """, orderId, input.amountReceived(), change, trimToNull(input.providerReference()), actor, actor, shiftId);
            db.update("""
                    UPDATE orders SET status = 'PAID', shift_id = ?, checkout_key = ?, paid_at = clock_timestamp(),
                    version = version + 1 WHERE id = ?
                    """, shiftId, idempotencyKey, orderId);
            if (deducted) audit.record("INVENTORY_DEDUCTED", actor, orderId.toString(), true);
            audit.record("PAYMENT_CREATED", actor, orderId.toString(), true);
            audit.record("PAYMENT_CONFIRMED", actor, orderId.toString(), true);
            audit.record("CHECKOUT_COMPLETED", actor, orderId.toString(), true);
        } else {
            if (input.amountReceived() != null && !input.amountReceived().equals(pricing.total())) {
                throw new BusinessException("Bank transfer amount must equal order total");
            }
            String providerRef = trimToNull(input.providerReference());
            if (providerRef == null) {
                providerRef = "ROYAL-" + order.number().replaceAll("[^A-Za-z0-9]", "");
            }
            db.update("""
                    INSERT INTO payments(order_id, method, status, amount_received, change_amount, provider_reference,
                                         created_by, shift_id)
                    VALUES (?, 'BANK_TRANSFER', 'PENDING', ?, 0, ?, ?, ?)
                    """, orderId, pricing.total(), providerRef, actor, shiftId);
            db.update("""
                    UPDATE orders SET status = 'PENDING_PAYMENT', shift_id = ?, checkout_key = ?,
                    version = version + 1 WHERE id = ?
                    """, shiftId, idempotencyKey, orderId);
            audit.record("PAYMENT_CREATED", actor, orderId.toString(), true);
        }
        return detail(orderId);
    }

    @Transactional
    public OrderDetail confirmPayment(UUID actor, UUID orderId, UUID idempotencyKey, ConfirmPaymentInput input) {
        if (queries.exists("SELECT 1 FROM payments WHERE confirm_key = ? AND order_id <> ?", idempotencyKey, orderId)) {
            throw new ConflictException("Idempotency-Key already used for another payment confirmation");
        }
        PeekPayment peek = peekOrder(orderId);
        String reqRef = input == null ? null : trimToNull(input.providerReference());
        if ("CONFIRMED".equals(peek.payStatus()) && peek.confirmKey() != null) {
            if (peek.confirmKey().equals(idempotencyKey)
                    && (reqRef == null || reqRef.equals(peek.providerReference()))) {
                return detail(orderId);
            }
            throw new ConflictException("Payment is already confirmed");
        }
        if (peek.shiftId() == null) {
            throw new ConflictException("Order is not pending payment in an active shift");
        }
        // Lock open shift before locking order/payment/products to preserve global lock order.
        if (db.queryForList("SELECT id FROM shifts WHERE id = ? AND closed_at IS NULL FOR UPDATE",
                UUID.class, peek.shiftId()).isEmpty()) {
            throw new ConflictException("Shift is already closed");
        }
        LockedOrder order = lockAnyOrder(orderId);
        var payRow = db.query("""
                SELECT method, status, provider_reference, confirm_key FROM payments WHERE order_id = ? FOR UPDATE
                """, (rs, n) -> new String[]{rs.getString("method"), rs.getString("status"),
                rs.getString("provider_reference"), rs.getString("confirm_key")}, orderId);
        if (payRow.isEmpty()) throw new ConflictException("Payment record not found");
        String[] pay = payRow.getFirst();
        if ("CONFIRMED".equals(pay[1]) && pay[3] != null) {
            if (UUID.fromString(pay[3]).equals(idempotencyKey) && (reqRef == null || reqRef.equals(pay[2]))) {
                return detail(orderId);
            }
            throw new ConflictException("Payment is already confirmed");
        }
        if (!"PENDING_PAYMENT".equals(order.status()) || !"PENDING".equals(pay[1]) || !"BANK_TRANSFER".equals(pay[0])) {
            throw new ConflictException("Order is not awaiting bank transfer confirmation");
        }
        List<LockedItem> items = loadItems(orderId);
        Map<UUID, LockedProduct> products = lockProductsUpdate(items.stream().map(LockedItem::productId).toList());
        Map<UUID, Long> requiredByProduct = new LinkedHashMap<>();
        for (LockedItem item : items) {
            LockedProduct prod = products.get(item.productId());
            if (!prod.available()) throw new BusinessException("Product is unavailable: " + prod.code());
            if (prod.price() != item.unitPrice()) {
                throw new ConflictException("Product price changed for " + prod.code() + "; cancel and recreate order");
            }
            requiredByProduct.merge(prod.id(), (long) item.quantity(), Long::sum);
        }
        for (var entry : requiredByProduct.entrySet()) {
            LockedProduct prod = products.get(entry.getKey());
            if (prod.stock() != null && prod.stock() < entry.getValue()) {
                throw new ConflictException("Insufficient stock for product " + prod.code());
            }
        }
        boolean deducted = deductInventoryForOrder(actor, items, products);
        db.update("""
                UPDATE payments SET status = 'CONFIRMED', confirmed_by = ?, confirmed_at = clock_timestamp(),
                confirm_key = ?, provider_reference = coalesce(?, provider_reference) WHERE order_id = ?
                """, actor, idempotencyKey, reqRef, orderId);
        db.update("UPDATE orders SET status = 'PAID', paid_at = clock_timestamp(), version = version + 1 WHERE id = ?",
                orderId);
        if (deducted) audit.record("INVENTORY_DEDUCTED", actor, orderId.toString(), true);
        audit.record("PAYMENT_CONFIRMED", actor, orderId.toString(), true);
        audit.record("CHECKOUT_COMPLETED", actor, orderId.toString(), true);
        return detail(orderId);
    }

    private boolean deductInventoryForOrder(UUID actor, List<LockedItem> items, Map<UUID, LockedProduct> products) {
        Map<UUID, Integer> runningStock = new HashMap<>();
        boolean anyDeducted = false;
        for (LockedItem item : items) {
            LockedProduct prod = products.get(item.productId());
            if (prod.stock() == null) continue; // Untracked product: never create fake stock or ledger entries.
            int before = runningStock.computeIfAbsent(prod.id(), k -> prod.stock());
            int after = before - item.quantity();
            if (after < 0) throw new ConflictException("Insufficient stock for product " + prod.code());
            runningStock.put(prod.id(), after);
            db.update("""
                    INSERT INTO inventory_transactions(product_id, order_item_id, quantity_delta, reason,
                                                       actor_id, operation, request_key, before_stock, after_stock)
                    VALUES (?, ?, ?, 'POS_CHECKOUT', ?, 'POS_SALE', NULL, ?, ?)
                    """, prod.id(), item.id(), -item.quantity(), actor, before, after);
            anyDeducted = true;
        }
        for (var entry : runningStock.entrySet()) {
            db.update("UPDATE products SET stock = ?, version = version + 1 WHERE id = ?",
                    entry.getValue(), entry.getKey());
        }
        return anyDeducted;
    }

    private OrderDetail verifyCheckoutReplay(UUID orderId, UUID key, CheckoutInput input, PeekPayment peek) {
        if (!key.equals(peek.checkoutKey())) {
            throw new ConflictException("Order checkout already initiated with another key");
        }
        if (!input.method().equals(peek.payMethod())) {
            throw new ConflictException("Idempotency-Key payload mismatch");
        }
        if ("CASH".equals(input.method())) {
            if (input.amountReceived() == null || !input.amountReceived().equals(peek.amountReceived())) {
                throw new ConflictException("Idempotency-Key payload mismatch");
            }
        } else {
            if (input.amountReceived() != null && !input.amountReceived().equals(peek.amountReceived())) {
                throw new ConflictException("Idempotency-Key payload mismatch");
            }
            String ref = trimToNull(input.providerReference());
            if (ref != null && !ref.equals(peek.providerReference())) {
                throw new ConflictException("Idempotency-Key payload mismatch");
            }
        }
        return detail(orderId);
    }

    private PeekPayment peekOrder(UUID orderId) {
        return db.query("""
                SELECT o.status AS order_status, o.shift_id, o.checkout_key,
                       p.method AS pay_method, p.status AS pay_status, COALESCE(p.amount_received, 0) AS amount_received,
                       p.provider_reference, p.confirm_key
                FROM orders o LEFT JOIN payments p ON p.order_id = o.id WHERE o.id = ?
                """, (rs, n) -> new PeekPayment(
                rs.getString("order_status"), rs.getObject("shift_id", UUID.class),
                rs.getObject("checkout_key", UUID.class), rs.getString("pay_method"),
                rs.getString("pay_status"), rs.getLong("amount_received"),
                rs.getString("provider_reference"), rs.getObject("confirm_key", UUID.class)),
                orderId).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    private LockedOrder lockAnyOrder(UUID orderId) {
        return db.query("""
                SELECT id, number, status, shift_id, checkout_key, discount_percent, subtotal, total
                FROM orders WHERE id = ? FOR UPDATE
                """, (rs, n) -> new LockedOrder(
                rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("status"),
                rs.getObject("shift_id", UUID.class), rs.getObject("checkout_key", UUID.class),
                rs.getBigDecimal("discount_percent"), rs.getLong("subtotal"), rs.getLong("total")),
                orderId).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }

    private LockedOrder lockDraftOrder(UUID orderId) {
        LockedOrder order = lockAnyOrder(orderId);
        if (!"DRAFT".equals(order.status())) {
            throw new ConflictException("Only DRAFT orders can be modified");
        }
        return order;
    }

    private List<LockedItem> loadItems(UUID orderId) {
        return db.query("""
                SELECT id, product_id, product_name, unit_price, quantity
                FROM order_items WHERE order_id = ? ORDER BY created_at, id
                """, (rs, n) -> new LockedItem(
                rs.getObject("id", UUID.class), rs.getObject("product_id", UUID.class),
                rs.getString("product_name"), rs.getLong("unit_price"), rs.getInt("quantity")), orderId);
    }

    private Map<UUID, LockedProduct> lockProductsShare(List<UUID> productIds) {
        return lockProducts(productIds, "FOR SHARE");
    }

    private Map<UUID, LockedProduct> lockProductsUpdate(List<UUID> productIds) {
        return lockProducts(productIds, "FOR UPDATE");
    }

    private Map<UUID, LockedProduct> lockProducts(List<UUID> productIds, String lockMode) {
        List<UUID> sorted = new ArrayList<>(new TreeSet<>(productIds));
        Map<UUID, LockedProduct> map = new LinkedHashMap<>();
        for (UUID pid : sorted) {
            LockedProduct p = queries.one(LockedProduct.class,
                    "SELECT id, code, name, price, available, stock FROM products WHERE id = ? " + lockMode, pid);
            map.put(pid, p);
        }
        return map;
    }

    private void recalculateSubtotal(UUID orderId) {
        Long subtotal = db.queryForObject(
                "SELECT COALESCE(SUM(unit_price::bigint * quantity), 0) FROM order_items WHERE order_id = ?",
                Long.class, orderId);
        db.update("UPDATE orders SET subtotal = ?, version = version + 1 WHERE id = ?", subtotal, orderId);
    }

    private void checkDiscountPermission(BigDecimal discount, Authentication auth) {
        if (discount != null && discount.compareTo(CASHIER_MAX_DISCOUNT) > 0) {
            boolean allowed = auth != null && auth.getAuthorities().stream()
                    .anyMatch(a -> "POS_DISCOUNT".equals(a.getAuthority()));
            if (!allowed) {
                throw new AccessDeniedException("Discount above 15% requires POS_DISCOUNT permission");
            }
        }
    }

    private record CustomerMeta(UUID id, String name, String phone) {}

    private CustomerMeta resolveCustomer(UUID customerId, String rawName, String rawPhone) {
        String name = trimToNull(rawName);
        String phone = trimToNull(rawPhone);
        if (customerId == null) return new CustomerMeta(null, name, phone);
        var rows = db.query("""
                SELECT u.full_name, u.phone FROM player_profiles p
                JOIN users u ON u.id = p.user_id
                WHERE p.user_id = ? AND u.role_code = 'PLAYER' AND u.active AND p.active
                """, (rs, n) -> new String[]{rs.getString("full_name"), rs.getString("phone")}, customerId);
        if (rows.isEmpty()) throw new BusinessException("Active player membership is required");
        String[] info = rows.getFirst();
        return new CustomerMeta(customerId, name != null ? name : info[0], phone != null ? phone : info[1]);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
