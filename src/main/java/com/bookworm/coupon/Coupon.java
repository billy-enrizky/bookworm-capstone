package com.bookworm.coupon;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "coupons")
@Getter @Setter @NoArgsConstructor
public class Coupon {
    @Id
    @Column(length = 30)
    private String code;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CouponKind kind;
    @Column(nullable = false)
    private int value;
    @Column(name = "min_subtotal_cents", nullable = false)
    private int minSubtotalCents;
    @Column(name = "max_discount_cents")
    private Integer maxDiscountCents;
    @Column(nullable = false)
    private boolean active;
    @Column(nullable = false, length = 200)
    private String description;
}
