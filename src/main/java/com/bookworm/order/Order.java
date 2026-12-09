package com.bookworm.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "orders")
@Getter @Setter @NoArgsConstructor
public class Order {
    @Id
    private UUID id;

    @Column(name = "order_number", nullable = false, unique = true, length = 24)
    private String orderNumber;

    @Column(name = "customer_id", nullable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    @Column(name = "subtotal_cents", nullable = false)
    private int subtotalCents;
    @Column(name = "coupon_code", length = 30)
    private String couponCode;
    @Column(name = "coupon_discount_cents", nullable = false)
    private int couponDiscountCents;
    @Column(name = "points_discount_cents", nullable = false)
    private int pointsDiscountCents;
    @Column(name = "tax_cents", nullable = false)
    private int taxCents;
    @Column(name = "delivery_cents", nullable = false)
    private int deliveryCents;
    @Column(name = "total_cents", nullable = false)
    private int totalCents;
    @Column(name = "gift_points_used", nullable = false)
    private int giftPointsUsed;

    @Column(nullable = false, length = 255)
    private String email;
    @Column(name = "ship_first_name", nullable = false, length = 80)
    private String shipFirstName;
    @Column(name = "ship_last_name", nullable = false, length = 80)
    private String shipLastName;
    @Column(name = "ship_address1", nullable = false, length = 200)
    private String shipAddress1;
    @Column(name = "ship_address2", length = 200)
    private String shipAddress2;
    @Column(name = "ship_city", nullable = false, length = 100)
    private String shipCity;
    @Column(name = "ship_region", nullable = false, length = 100)
    private String shipRegion;
    @Column(name = "ship_postal_code", nullable = false, length = 20)
    private String shipPostalCode;
    @Column(name = "ship_country", nullable = false, length = 80)
    private String shipCountry;
    @Column(name = "ship_phone", nullable = false, length = 30)
    private String shipPhone;

    @Column(name = "payment_method", length = 20)
    private String paymentMethod;
    @Column(name = "payment_reference", length = 60)
    private String paymentReference;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;
    @Column(name = "paid_at")
    private Instant paidAt;

    @Version
    @Column(nullable = false)
    private long version;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("id asc")
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @OrderBy("id asc")
    private List<OrderEvent> events = new ArrayList<>();

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    public void addEvent(OrderEvent event) {
        event.setOrder(this);
        events.add(event);
    }
}
