package com.bookworm.catalog;

import com.bookworm.common.ApiException;
import com.bookworm.customer.Customer;
import com.bookworm.review.ReviewRepository;
import jakarta.annotation.Nullable;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

import static com.bookworm.catalog.CatalogDtos.*;

@Service
public class CatalogService {
    private static final DateTimeFormatter DELIVERY = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.CANADA);
    private static final Set<String> SORTS = Set.of("relevance", "price-asc", "price-desc", "rating", "newest");

    private final BookRepository books;
    private final CategoryRepository categories;
    private final ReviewRepository reviews;
    private final Clock clock;

    public CatalogService(BookRepository books, CategoryRepository categories, ReviewRepository reviews, Clock clock) {
        this.books = books;
        this.categories = categories;
        this.reviews = reviews;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public HomeView home(@Nullable Customer customer) {
        List<BookCardView> recommended = new ArrayList<>();
        String source = "Top rated this month";
        if (customer != null && !customer.isGuest()) {
            recommended = new ArrayList<>(cards(books.recommendForCustomer(customer.getId(), 6), 3));
            if (!recommended.isEmpty()) {
                source = "From the categories in your order history";
            }
        }
        if (recommended.size() < 3) {
            Set<Long> seen = recommended.stream().map(BookCardView::id).collect(Collectors.toSet());
            for (BookCardView card : cards(books.findFeatured(PageRequest.of(0, 12)), 12)) {
                if (recommended.size() == 3) break;
                if (seen.add(card.id())) recommended.add(card);
            }
        }
        List<CategoryView> categoryViews = categories.findWithCounts().stream()
                .map(r -> new CategoryView(((Number) r[0]).longValue(), (String) r[1], (String) r[2], ((Number) r[3]).longValue()))
                .toList();
        return new HomeView(
                categoryViews,
                List.copyOf(recommended),
                cards(books.findBestsellers(PageRequest.of(0, 3)), 3),
                cards(books.findNewLaunches(PageRequest.of(0, 3)), 3),
                books.distinctLanguages(),
                books.distinctFormats(),
                source);
    }

    @Transactional(readOnly = true)
    public SearchView search(String category, String q, String language, String format,
                             Integer minPriceCents, Integer maxPriceCents, String sort, int page, int size) {
        if (page < 0) throw ApiException.badRequest("INVALID_PAGE", "Page must be zero or greater.");
        if (size < 1 || size > 60) throw ApiException.badRequest("INVALID_SIZE", "Size must be between 1 and 60.");
        String sortKey = sort == null || sort.isBlank() ? "relevance" : sort;
        if (!SORTS.contains(sortKey)) {
            throw ApiException.badRequest("INVALID_SORT", "Sort must be one of relevance, price-asc, price-desc, rating or newest.");
        }
        if (minPriceCents != null && maxPriceCents != null && minPriceCents > maxPriceCents) {
            throw ApiException.badRequest("INVALID_PRICE_RANGE", "The minimum price is above the maximum price.");
        }
        PageRequest pageable = PageRequest.of(page, size + 1, sortFor(sortKey));
        List<Book> found = books.search(blankToNull(category), blankToNull(q), blankToNull(language),
                blankToNull(format), minPriceCents, maxPriceCents, pageable);
        boolean hasMore = found.size() > size;
        List<BookCardView> items = cards(hasMore ? found.subList(0, size) : found, size);
        return new SearchView(items, hasMore, page, size, sortKey);
    }

    @Transactional(readOnly = true)
    public BookDetailView detail(String slug) {
        Book book = books.findBySlugWithDetails(slug)
                .orElseThrow(() -> ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        List<ReviewView> reviewViews = reviews.findDetailedByBook(book.getId()).stream()
                .map(r -> new ReviewView(r.getId(), r.getCustomer().getDisplayName(), r.getRating(), r.getBody(), r.getCreatedAt().toString()))
                .toList();
        return new BookDetailView(card(book), book.getPublisher(), book.getIsbn(), book.getPublishedOn(),
                book.getBlurb(), book.getAuthor().getBio(), book.getAuthor().getPhotoTone(), reviewViews);
    }

    @Transactional(readOnly = true)
    public List<BookCardView> related(String slug) {
        Book book = books.findBySlugWithDetails(slug)
                .orElseThrow(() -> ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        return cards(books.findRelated(book.getCategory().getId(), book.getId(), PageRequest.of(0, 3)), 3);
    }

    @Transactional(readOnly = true)
    public List<CategoryView> categories() {
        return categories.findWithCounts().stream()
                .map(r -> new CategoryView(((Number) r[0]).longValue(), (String) r[1], (String) r[2], ((Number) r[3]).longValue()))
                .toList();
    }

    public BookCardView card(Book b) {
        return new BookCardView(b.getId(), b.getSlug(), b.getTitle(), b.getSubtitle(), b.getAuthor().getName(),
                b.getDescription(), b.getPriceCents(), b.getListPriceCents(), b.getFormat(), b.getLanguage(),
                b.getCategory().getName(), b.getCategory().getSlug(), b.getRating().doubleValue(), b.getRatingCount(), b.getSalesCount(),
                b.getCoverBg(), b.getCoverFg(), b.getCoverAccent(), List.copyOf(b.getTags()),
                b.availableStock(), b.isBestseller(), b.isNewLaunch(), deliveryDate());
    }

    public List<BookCardView> cards(List<Book> list, int limit) {
        return list.stream().limit(limit).map(this::card).toList();
    }

    public String deliveryDate() {
        LocalDate date = LocalDate.now(clock).plusDays(2);
        while (date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY) {
            date = date.plusDays(1);
        }
        return DELIVERY.format(date);
    }

    private Sort sortFor(String key) {
        return switch (key) {
            case "price-asc" -> Sort.by(Sort.Order.asc("priceCents"), Sort.Order.asc("id"));
            case "price-desc" -> Sort.by(Sort.Order.desc("priceCents"), Sort.Order.asc("id"));
            case "rating" -> Sort.by(Sort.Order.desc("rating"), Sort.Order.desc("ratingCount"));
            case "newest" -> Sort.by(Sort.Order.desc("publishedOn"));
            default -> Sort.by(Sort.Order.desc("featured"), Sort.Order.desc("rating"), Sort.Order.desc("salesCount"));
        };
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
