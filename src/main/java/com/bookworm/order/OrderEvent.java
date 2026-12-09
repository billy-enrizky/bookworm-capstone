package com.bookworm.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "order_events")
@Getter @Setter @NoArgsConstructor
public class OrderEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(name = "from_status", length = 30)
    private String fromStatus;
    @Column(name = "to_status", nullable = false, length = 30)
    private String toStatus;
    @Column(nullable = false, length = 200)
    private String reason;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
