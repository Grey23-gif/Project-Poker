package com.pokercafe;

import com.pokercafe.common.BusinessException;
import com.pokercafe.pos.OrderService;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PosPricingTest {
    @Test void calculatesExactVndDiscountWithHalfUpRounding() {
        var zero = OrderService.calculatePricing(135000L, null);
        assertEquals(0L, zero.discountAmount());
        assertEquals(135000L, zero.total());

        // 155000 * 5% = 7750
        var five = OrderService.calculatePricing(155000L, new BigDecimal("5"));
        assertEquals(7750L, five.discountAmount());
        assertEquals(147250L, five.total());

        // 105 * 50% = 52.5 -> rounds half up to 53, total = 52
        var halfUp = OrderService.calculatePricing(105L, new BigDecimal("50"));
        assertEquals(53L, halfUp.discountAmount());
        assertEquals(52L, halfUp.total());

        var full = OrderService.calculatePricing(100000L, new BigDecimal("100"));
        assertEquals(100000L, full.discountAmount());
        assertEquals(0L, full.total());
    }

    @Test void rejectsNegativeSubtotalOrOutOfBoundsDiscount() {
        assertThrows(BusinessException.class, () -> OrderService.calculatePricing(-1L, BigDecimal.ZERO));
        assertThrows(BusinessException.class, () -> OrderService.calculatePricing(1000L, new BigDecimal("-0.01")));
        assertThrows(BusinessException.class, () -> OrderService.calculatePricing(1000L, new BigDecimal("100.01")));
    }
}
