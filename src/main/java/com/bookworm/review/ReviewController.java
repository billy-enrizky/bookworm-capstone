package com.bookworm.review;

import com.bookworm.catalog.CatalogDtos.ReviewView;
import com.bookworm.catalog.CatalogService;
import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/catalog/books/{slug}/reviews")
public class ReviewController {
    private final ReviewService reviews;
    private final CatalogService catalog;

    public ReviewController(ReviewService reviews, CatalogService catalog) {
        this.reviews = reviews;
        this.catalog = catalog;
    }

    @GetMapping
    public List<ReviewView> list(@PathVariable String slug) {
        return catalog.detail(slug).reviews();
    }

    @PostMapping
    public List<ReviewView> add(@AuthCustomer Customer customer, @PathVariable String slug,
                                @RequestBody ReviewService.AddReviewRequest request) {
        return reviews.add(customer, slug, request);
    }
}
