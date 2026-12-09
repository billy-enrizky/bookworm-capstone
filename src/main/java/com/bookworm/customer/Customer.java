package com.bookworm.customer;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "customers")
@Getter @Setter @NoArgsConstructor
public class Customer {
    @Id
    private UUID id;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", length = 100)
    private String passwordHash;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    @Column(nullable = false)
    private boolean guest = true;

    @Column(name = "gift_points", nullable = false)
    private int giftPoints;

    @Column(name = "gift_points_reserved", nullable = false)
    private int giftPointsReserved;

    @Column(name = "wallet_cents", nullable = false)
    private long walletCents;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public int availablePoints() {
        return giftPoints - giftPointsReserved;
    }
}
