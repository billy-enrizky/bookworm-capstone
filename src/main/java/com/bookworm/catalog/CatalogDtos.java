package com.bookworm.catalog;

import java.time.LocalDate;
import java.util.List;

public final class CatalogDtos {
    private CatalogDtos() {}

    public record CategoryView(long id, String slug, String name, long bookCount) {}

    public record BookCardView(
            long id,
            String slug,
            String title,
            String subtitle,
            String author,
            String description,
            int priceCents,
            int listPriceCents,
            String format,
            String language,
            String category,
            String categorySlug,
            double rating,
            int ratingCount,
            int salesCount,
            String coverBg,
            String coverFg,
            String coverAccent,
            List<String> tags,
            int availableStock,
            boolean bestseller,
            boolean newLaunch,
            String deliveryBy) {}

    public record ReviewView(long id, String author, int rating, String body, String createdAt) {}

    public record BookDetailView(
            BookCardView book,
            String publisher,
            String isbn,
            LocalDate publishedOn,
            String blurb,
            String authorBio,
            String authorPhotoTone,
            List<ReviewView> reviews) {}

    public record HomeView(
            List<CategoryView> categories,
            List<BookCardView> recommended,
            List<BookCardView> bestsellers,
            List<BookCardView> newLaunches,
            List<String> languages,
            List<String> formats,
            String recommendationSource) {}

    public record SearchView(List<BookCardView> items, boolean hasMore, int page, int size, String sort) {}
}
