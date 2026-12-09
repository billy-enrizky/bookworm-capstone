package com.bookworm;

import com.bookworm.customer.Customer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CatalogApiTest extends IntegrationTest {

    @Test
    void homeReturnsTheShelfInThreeSections() throws Exception {
        mvc.perform(get("/api/catalog/home"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.categories.length()").value(16))
                .andExpect(jsonPath("$.categories[?(@.slug=='self-help')].bookCount").value(hasItem(4)))
                .andExpect(jsonPath("$.recommended.length()").value(3))
                .andExpect(jsonPath("$.bestsellers.length()").value(3))
                .andExpect(jsonPath("$.newLaunches.length()").value(3))
                .andExpect(jsonPath("$.languages", hasItem("English")))
                .andExpect(jsonPath("$.formats", hasItem("Paperback")));
    }

    @Test
    void searchFindsATitleAndAFiltersCategory() throws Exception {
        mvc.perform(get("/api/catalog/books").param("q", "focus"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].slug").value("the-art-of-focus"));

        mvc.perform(get("/api/catalog/books").param("category", "self-help"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(4));
    }

    @Test
    void sortsByPriceAndValidatesTheRange() throws Exception {
        mvc.perform(get("/api/catalog/books").param("sort", "price-asc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].priceCents", lessThanOrEqualTo(1099)));

        mvc.perform(get("/api/catalog/books").param("minPriceCents", "5000").param("maxPriceCents", "1000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_RANGE"));
    }

    @Test
    void detailCarriesReviewsAndWriterFacts() throws Exception {
        mvc.perform(get("/api/catalog/books/the-art-of-focus"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.book.title").value("The Art of Focus"))
                .andExpect(jsonPath("$.book.rating").value(4.7))
                .andExpect(jsonPath("$.book.categorySlug").value("self-help"))
                .andExpect(jsonPath("$.reviews.length()").value(3))
                .andExpect(jsonPath("$.authorBio", containsString("attention")));
    }

    @Test
    void theApiReferenceDirectoryServesTheVendoredPage() throws Exception {
        mvc.perform(get("/api-docs/"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Book Worm API")));
        mvc.perform(get("/api-docs"))
                .andExpect(status().isOk());
    }

    @Test
    void homeForANewAccountFallsBackToFeaturedBooks() throws Exception {
        Customer customer = createCustomer(0, 0);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);
        mvc.perform(get("/api/catalog/home").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recommended.length()").value(3))
                .andExpect(jsonPath("$.recommendationSource").value("Top rated this month"));
    }

    @Test
    void coverIsSvgAndUnknownBooksReturnProblemJson() throws Exception {
        mvc.perform(get("/api/catalog/books/1/cover.svg"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/svg+xml"))
                .andExpect(content().string(containsString("The Art of Focus")));

        mvc.perform(get("/api/catalog/books/does-not-exist"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentType("application/problem+json"))
                .andExpect(jsonPath("$.code").value("BOOK_NOT_FOUND"));
    }
}
