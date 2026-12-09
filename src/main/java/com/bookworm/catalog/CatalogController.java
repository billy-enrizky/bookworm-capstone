package com.bookworm.catalog;

import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;

import static com.bookworm.catalog.CatalogDtos.*;

@RestController
@RequestMapping("/api/catalog")
public class CatalogController {
    private final CatalogService catalog;
    private final CoverService covers;
    private final BookRepository books;

    public CatalogController(CatalogService catalog, CoverService covers, BookRepository books) {
        this.catalog = catalog;
        this.covers = covers;
        this.books = books;
    }

    @GetMapping("/home")
    public HomeView home(@AuthCustomer Customer customer) {
        return catalog.home(customer);
    }

    @GetMapping("/books")
    public SearchView search(@RequestParam(required = false) String category,
                             @RequestParam(required = false) String q,
                             @RequestParam(required = false) String language,
                             @RequestParam(required = false) String format,
                             @RequestParam(required = false) Integer minPriceCents,
                             @RequestParam(required = false) Integer maxPriceCents,
                             @RequestParam(defaultValue = "relevance") String sort,
                             @RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "9") int size) {
        return catalog.search(category, q, language, format, minPriceCents, maxPriceCents, sort, page, size);
    }

    @GetMapping("/books/{slug}")
    public BookDetailView detail(@PathVariable String slug) {
        return catalog.detail(slug);
    }

    @GetMapping("/books/{slug}/related")
    public List<BookCardView> related(@PathVariable String slug) {
        return catalog.related(slug);
    }

    @GetMapping("/categories")
    public List<CategoryView> categories() {
        return catalog.categories();
    }

    @GetMapping(value = "/books/{id}/cover.svg", produces = "image/svg+xml")
    public ResponseEntity<String> cover(@PathVariable long id) {
        Book book = books.findWithAuthorById(id).orElseThrow(() -> com.bookworm.common.ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .contentType(MediaType.valueOf("image/svg+xml"))
                .body(covers.svg(book));
    }
}
