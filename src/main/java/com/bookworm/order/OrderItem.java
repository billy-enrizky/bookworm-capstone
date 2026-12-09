package com.bookworm.order;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "order_items")
@Getter @Setter @NoArgsConstructor
public class OrderItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id")
    private Order order;

    @Column(name = "book_id", nullable = false)
    private Long bookId;

    @Column(name = "book_slug", nullable = false, length = 140)
    private String bookSlug;

    @Column(nullable = false, length = 200)
    private String title;
    @Column(name = "author_name", nullable = false, length = 120)
    private String authorName;
    @Column(nullable = false, length = 20)
    private String format;
    @Column(name = "unit_price_cents", nullable = false)
    private int unitPriceCents;
    @Column(nullable = false)
    private int quantity;

    @Column(name = "cover_bg", nullable = false, length = 7)
    private String coverBg;
    @Column(name = "cover_fg", nullable = false, length = 7)
    private String coverFg;
    @Column(name = "cover_accent", nullable = false, length = 7)
    private String coverAccent;
}
