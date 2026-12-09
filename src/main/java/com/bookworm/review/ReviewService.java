package com.bookworm.review;

import com.bookworm.catalog.Book;
import com.bookworm.catalog.BookRepository;
import com.bookworm.catalog.CatalogDtos.ReviewView;
import com.bookworm.common.ApiException;
import com.bookworm.customer.Customer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

@Service
public class ReviewService {
    private final ReviewRepository reviews;
    private final BookRepository books;
    private final Clock clock;

    public ReviewService(ReviewRepository reviews, BookRepository books, Clock clock) {
        this.reviews = reviews;
        this.books = books;
        this.clock = clock;
    }

    public record AddReviewRequest(int rating, String body) {}

    @Transactional
    public List<ReviewView> add(Customer customer, String slug, AddReviewRequest request) {
        if (customer == null) throw ApiException.unauthorized("Start a session first.");
        if (customer.isGuest()) throw ApiException.forbidden("Create an account to write a review.");
        if (request.rating() < 1 || request.rating() > 5) {
            throw ApiException.badRequest("INVALID_RATING", "Rating must be between 1 and 5.");
        }
        String body = request.body() == null ? "" : request.body().trim();
        if (body.length() < 10 || body.length() > 1000) {
            throw ApiException.badRequest("INVALID_REVIEW", "A review must be between 10 and 1000 characters.");
        }
        Book book = books.findBySlugWithDetails(slug)
                .orElseThrow(() -> ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        if (reviews.findByBookIdAndCustomerId(book.getId(), customer.getId()).isPresent()) {
            throw ApiException.conflict("REVIEW_EXISTS", "You have already reviewed this book.");
        }
        Review review = new Review();
        review.setBook(book);
        review.setCustomer(customer);
        review.setRating(request.rating());
        review.setBody(body);
        review.setCreatedAt(Instant.now(clock));
        reviews.save(review);
        recompute(book);
        return reviews.findDetailedByBook(book.getId()).stream()
                .map(r -> new ReviewView(r.getId(), r.getCustomer().getDisplayName(), r.getRating(), r.getBody(), r.getCreatedAt().toString()))
                .toList();
    }

    private void recompute(Book book) {
        Double avg = reviews.averageRating(book.getId());
        long n = reviews.countForBook(book.getId());
        BigDecimal value = avg == null ? BigDecimal.ZERO
                : new BigDecimal(avg.toString()).setScale(1, RoundingMode.HALF_UP);
        book.setRating(value);
        book.setRatingCount((int) n);
        books.save(book);
    }
}
