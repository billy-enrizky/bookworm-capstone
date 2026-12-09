package com.bookworm.order;

import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderDtos {
    private OrderDtos() {}

    public record CreateOrderRequest(
            @Email @Size(max = 255) String email,
            @NotBlank @Size(max = 80) String firstName,
            @NotBlank @Size(max = 80) String lastName,
            @NotBlank @Size(max = 200) String address1,
            @Size(max = 200) String address2,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String region,
            @NotBlank @Size(max = 20) String postalCode,
            @NotBlank @Size(max = 80) String country,
            @NotBlank @Size(max = 30) String phone,
            @Size(max = 30) String couponCode,
            @Min(0) @Max(100000) Integer giftPoints) {}

    public record AddressView(String firstName, String lastName, String address1, String address2,
                              String city, String region, String postalCode, String country, String phone) {}

    public record OrderLineView(long bookId, String slug, String title, String author, String format,
                                int unitPriceCents, int quantity, int lineTotalCents,
                                String coverBg, String coverFg, String coverAccent) {}

    public record OrderView(UUID id, String number, String status, Instant createdAt, Instant expiresAt,
                            Instant paidAt, int subtotalCents, String couponCode, int couponDiscountCents,
                            int pointsDiscountCents, int taxCents, int deliveryCents, int totalCents,
                            int giftPointsUsed, String email, AddressView shipTo, List<OrderLineView> items,
                            String paymentMethod, String paymentReference, boolean canPay, boolean canCancel) {}

    public record BuyAgainView(int addedLines, List<String> skipped, com.bookworm.cart.CartDtos.CartView cart) {}
}
