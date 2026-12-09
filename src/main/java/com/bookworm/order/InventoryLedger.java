package com.bookworm.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "inventory_ledger")
@Getter @Setter @NoArgsConstructor
public class InventoryLedger {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "delta_on_hand", nullable = false)
    private int deltaOnHand;

    @Column(name = "delta_reserved", nullable = false)
    private int deltaReserved;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private LedgerReason reason;

    @Column(name = "order_id")
    private UUID orderId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
