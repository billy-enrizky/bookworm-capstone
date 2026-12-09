package com.bookworm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bookworm")
public record ShopProperties(
        int taxRatePercent,
        int deliveryFeeCents,
        int freeDeliveryThresholdCents,
        int pointsPerDollar,
        int pointsPerDollarValue,
        int maxPointsDiscountPercent,
        int reservationMinutes,
        int sessionDays,
        int maxCartQuantity,
        String allowedOrigins) {
}
