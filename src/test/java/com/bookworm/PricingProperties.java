package com.bookworm;

import com.bookworm.config.ShopProperties;
import com.bookworm.coupon.CouponRepository;
import com.bookworm.customer.Customer;
import com.bookworm.order.PricingService;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import org.mockito.Mockito;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PricingProperties {
    private final PricingService pricing = new PricingService(
            Mockito.mock(CouponRepository.class),
            new ShopProperties(13, 699, 5000, 1, 100, 20, 15, 7, 10, "http://localhost:8080"));

    @Property(tries = 300)
    void everyQuoteIsNonNegativeAndFollowsTheDocumentedArithmetic(
            @ForAll @IntRange(min = 1, max = 100_000) int price,
            @ForAll @IntRange(min = 1, max = 10) int quantity,
            @ForAll @IntRange(min = 0, max = 50) int pointBlocks) {
        int points = pointBlocks * 100;
        Customer customer = new Customer();
        customer.setGiftPoints(5000);
        customer.setGiftPointsReserved(0);
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(price, quantity)), null, points);

        int subtotal = price * quantity;
        int applied = Math.min(points, Math.min(subtotal * 20 / 100, subtotal));
        int taxable = subtotal - applied;
        int tax = (taxable * 13 + 50) / 100;
        int delivery = subtotal >= 5000 ? 0 : 699;

        assertThat(quote.subtotalCents()).isEqualTo(subtotal);
        assertThat(quote.pointsDiscountCents()).isEqualTo(applied);
        assertThat(quote.giftPointsUsed()).isEqualTo(applied);
        assertThat(quote.taxCents()).isEqualTo(tax);
        assertThat(quote.deliveryCents()).isEqualTo(delivery);
        assertThat(quote.totalCents()).isEqualTo(taxable + tax + delivery);
        assertThat(quote.totalCents()).isGreaterThanOrEqualTo(0);
    }
}
