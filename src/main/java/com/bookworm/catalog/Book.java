package com.bookworm.catalog;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.Set;

@Entity
@Table(name = "books")
@Getter @Setter @NoArgsConstructor
public class Book {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 140)
    private String slug;
    @Column(nullable = false, length = 200)
    private String title;
    @Column(length = 200)
    private String subtitle;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id")
    private Author author;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id")
    private Category category;

    @Column(nullable = false, columnDefinition = "text")
    private String description;
    @Column(nullable = false, columnDefinition = "text")
    private String blurb;
    @Column(nullable = false, length = 40)
    private String language;
    @Column(nullable = false, length = 20)
    private String format;

    @Column(name = "price_cents", nullable = false)
    private int priceCents;
    @Column(name = "list_price_cents", nullable = false)
    private int listPriceCents;
    @Column(name = "stock_on_hand", nullable = false)
    private int stockOnHand;
    @Column(name = "stock_reserved", nullable = false)
    private int stockReserved;

    @Column(nullable = false)
    private java.math.BigDecimal rating;
    @Column(name = "rating_count", nullable = false)
    private int ratingCount;
    @Column(name = "sales_count", nullable = false)
    private int salesCount;

    @Column(nullable = false, length = 120)
    private String publisher;
    @Column(nullable = false, length = 20)
    private String isbn;
    @Column(name = "published_on", nullable = false)
    private LocalDate publishedOn;

    @Column(name = "cover_bg", nullable = false, length = 7)
    private String coverBg;
    @Column(name = "cover_fg", nullable = false, length = 7)
    private String coverFg;
    @Column(name = "cover_accent", nullable = false, length = 7)
    private String coverAccent;

    @Column(nullable = false)
    private boolean bestseller;
    @Column(name = "new_launch", nullable = false)
    private boolean newLaunch;
    @Column(nullable = false)
    private boolean featured;

    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "book_tags", joinColumns = @JoinColumn(name = "book_id"))
    @Column(name = "tag", length = 40)
    private Set<String> tags = new LinkedHashSet<>();

    public int availableStock() {
        return stockOnHand - stockReserved;
    }
}
