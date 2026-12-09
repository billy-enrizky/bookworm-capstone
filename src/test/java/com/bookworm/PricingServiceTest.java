package com.bookworm;

import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.coupon.Coupon;
import com.bookworm.coupon.CouponKind;
import com.bookworm.coupon.CouponRepository;
import com.bookworm.customer.Customer;
import com.bookworm.order.PricingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PricingServiceTest {
    private CouponRepository coupons;
    private PricingService pricing;
    private Customer customer;

    @BeforeEach
    void setUp() {
        coupons = Mockito.mock(CouponRepository.class);
        ShopProperties props = new ShopProperties(13, 699, 5000, 1, 100, 20, 15, 7, 10, "http://localhost:8080");
        pricing = new PricingService(coupons, props);
        customer = new Customer();
        customer.setGiftPoints(500);
        customer.setGiftPointsReserved(0);
        Coupon coupon = new Coupon();
        coupon.setCode("READMORE10");
        coupon.setKind(CouponKind.PERCENT);
        coupon.setValue(10);
        coupon.setMinSubtotalCents(1500);
        coupon.setMaxDiscountCents(1000);
        coupon.setActive(true);
        coupon.setDescription("10% off the subtotal, up to $10.00, on orders of $15.00 or more.");
        Mockito.when(coupons.findById("READMORE10")).thenReturn(Optional.of(coupon));
    }

    @Test
    void appliesCouponPointsDeliveryAndTaxInTheDocumentedOrder() {
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(2499, 2)), "READMORE10", 500);
        assertThat(quote.subtotalCents()).isEqualTo(4998);
        assertThat(quote.couponDiscountCents()).isEqualTo(499);
        assertThat(quote.pointsDiscountCents()).isEqualTo(500);
        assertThat(quote.giftPointsUsed()).isEqualTo(500);
        assertThat(quote.taxCents()).isEqualTo(520);
        assertThat(quote.deliveryCents()).isEqualTo(699);
        assertThat(quote.totalCents()).isEqualTo(5218);
    }

    @Test
    void deliveryIsFreeAtTheThresholdBeforeDiscounts() {
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(5000, 1)), null, 0);
        assertThat(quote.deliveryCents()).isZero();
        assertThat(quote.totalCents()).isEqualTo(5650);
    }

    @Test
    void taxRoundsHalfUpToTheCent() {
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(199, 1)), null, 0);
        assertThat(quote.taxCents()).isEqualTo(26);
        assertThat(quote.totalCents()).isEqualTo(924);
    }

    @Test
    void pointsAreCappedAtTwentyPercentAndOnlyTheAppliedPointsAreUsed() {
        customer.setGiftPoints(5000);
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(1000, 1)), null, 5000);
        assertThat(quote.pointsDiscountCents()).isEqualTo(200);
        assertThat(quote.giftPointsUsed()).isEqualTo(200);
        assertThat(quote.totalCents()).isEqualTo(800 + 104 + 699);
    }

    @Test
    void couponMaximumIsApplied() {
        Coupon coupon = new Coupon();
        coupon.setCode("SHELF20");
        coupon.setKind(CouponKind.PERCENT);
        coupon.setValue(20);
        coupon.setMinSubtotalCents(5000);
        coupon.setMaxDiscountCents(2000);
        coupon.setActive(true);
        coupon.setDescription("20% off.");
        Mockito.when(coupons.findById("SHELF20")).thenReturn(Optional.of(coupon));
        PricingService.Quote quote = pricing.quote(customer, List.of(new PricingService.Line(20000, 1)), "SHELF20", 0);
        assertThat(quote.couponDiscountCents()).isEqualTo(2000);
    }

    @Test
    void rejectsACouponBelowItsMinimum() {
        assertThatThrownBy(() -> pricing.quote(customer, List.of(new PricingService.Line(1499, 1)), "READMORE10", 0))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo("COUPON_MINIMUM_NOT_MET");
    }

    @Test
    void rejectsPointsThatAreNotInBlocksOfOneHundred() {
        assertThatThrownBy(() -> pricing.quote(customer, List.of(new PricingService.Line(2000, 1)), null, 150))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo("INVALID_POINTS");
    }

    @Test
    void rejectsAnEmptyCart() {
        assertThatThrownBy(() -> pricing.quote(customer, List.of(), null, 0))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).code())
                .isEqualTo("CART_EMPTY");
    }
}
