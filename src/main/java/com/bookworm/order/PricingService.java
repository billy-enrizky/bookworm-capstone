package com.bookworm.order;

import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.coupon.Coupon;
import com.bookworm.coupon.CouponKind;
import com.bookworm.coupon.CouponRepository;
import com.bookworm.customer.Customer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class PricingService {
    private final CouponRepository coupons;
    private final ShopProperties props;

    public PricingService(CouponRepository coupons, ShopProperties props) {
        this.coupons = coupons;
        this.props = props;
    }

    public record Line(int unitPriceCents, int quantity) {}

    public record Quote(int subtotalCents, String couponCode, int couponDiscountCents,
                        int pointsDiscountCents, int giftPointsUsed, int giftPointsAvailable,
                        int taxCents, int deliveryCents, int totalCents,
                        int freeDeliveryThresholdCents, int taxRatePercent, List<String> notes) {}

    public Quote quote(Customer customer, List<Line> lines, String couponCode, int pointsRequested) {
        if (lines == null || lines.isEmpty()) {
            throw ApiException.badRequest("CART_EMPTY", "The cart is empty.");
        }
        if (pointsRequested < 0) {
            throw ApiException.badRequest("INVALID_POINTS", "Gift points cannot be negative.");
        }
        if (pointsRequested % 100 != 0) {
            throw ApiException.badRequest("INVALID_POINTS", "Gift points are redeemed in blocks of 100.");
        }
        int subtotal = 0;
        for (Line line : lines) {
            if (line.quantity() < 1) throw ApiException.badRequest("INVALID_QUANTITY", "Quantity must be at least one.");
            subtotal = Math.addExact(subtotal, Math.multiplyExact(line.unitPriceCents(), line.quantity()));
        }

        List<String> notes = new ArrayList<>();
        int couponDiscount = 0;
        String appliedCode = null;
        if (couponCode != null && !couponCode.isBlank()) {
            String code = couponCode.trim().toUpperCase();
            Coupon coupon = coupons.findById(code)
                    .orElseThrow(() -> ApiException.badRequest("COUPON_NOT_FOUND", "That coupon code does not exist."));
            if (!coupon.isActive()) {
                throw ApiException.badRequest("COUPON_INACTIVE", "That coupon is no longer active.");
            }
            if (subtotal < coupon.getMinSubtotalCents()) {
                throw ApiException.badRequest("COUPON_MINIMUM_NOT_MET",
                        "This coupon needs a subtotal of at least " + money(coupon.getMinSubtotalCents()) + ".");
            }
            if (coupon.getKind() == CouponKind.PERCENT) {
                couponDiscount = subtotal * coupon.getValue() / 100;
                if (coupon.getMaxDiscountCents() != null) {
                    couponDiscount = Math.min(couponDiscount, coupon.getMaxDiscountCents());
                }
            } else {
                couponDiscount = Math.min(coupon.getValue(), subtotal);
            }
            appliedCode = code;
            notes.add(coupon.getDescription());
        }

        int afterCoupon = subtotal - couponDiscount;
        int availablePoints = customer.availablePoints();
        int maxPointsDiscount = subtotal * props.maxPointsDiscountPercent() / 100;
        int pointsDiscount = Math.min(pointsRequested, maxPointsDiscount);
        pointsDiscount = Math.min(pointsDiscount, afterCoupon);
        pointsDiscount = Math.min(pointsDiscount, availablePoints);
        if (pointsRequested > 0 && pointsDiscount < pointsRequested) {
            notes.add("Gift points applied: " + pointsDiscount + ". The limit is "
                    + props.maxPointsDiscountPercent() + "% of the subtotal and the available balance.");
        }
        int pointsUsed = pointsDiscount;

        int taxable = subtotal - couponDiscount - pointsDiscount;
        int tax = (taxable * props.taxRatePercent() + 50) / 100;
        int delivery = subtotal >= props.freeDeliveryThresholdCents() ? 0 : props.deliveryFeeCents();
        int total = taxable + tax + delivery;
        return new Quote(subtotal, appliedCode, couponDiscount, pointsDiscount, pointsUsed, availablePoints,
                tax, delivery, total, props.freeDeliveryThresholdCents(), props.taxRatePercent(), List.copyOf(notes));
    }

    public static String money(int cents) {
        return "$" + (cents / 100) + "." + String.format("%02d", Math.abs(cents % 100));
    }
}
