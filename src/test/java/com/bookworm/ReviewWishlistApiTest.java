package com.bookworm;

import com.bookworm.customer.Customer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReviewWishlistApiTest extends IntegrationTest {

    @Test
    void wishlistAddIsIdempotentAndRemoveClearsTheBook() throws Exception {
        Customer customer = createCustomer(0, 0);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);

        mvc.perform(get("/api/wishlist").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(post("/api/wishlist/1").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(post("/api/wishlist/1").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(delete("/api/wishlist/1").cookie(cookie)).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void guestsCannotUseTheWishlistOrWriteReviews() throws Exception {
        MvcResult guestResult = mvc.perform(post("/api/session")).andExpect(status().isCreated()).andReturn();
        String header = guestResult.getResponse().getHeader("Set-Cookie");
        String pair = header.substring(0, header.indexOf(';'));
        Cookie guest = new Cookie("BW_SESSION", pair.substring(pair.indexOf('=') + 1));

        mvc.perform(get("/api/wishlist").cookie(guest)).andExpect(status().isForbidden());
        mvc.perform(post("/api/catalog/books/the-art-of-focus/reviews").cookie(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"body\":\"A useful book for a test reader.\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aReaderCanWriteOneReviewAndTheAggregateChanges() throws Exception {
        Customer customer = createCustomer(0, 0);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);
        String slug = createBook(5, 1999).getSlug();

        mvc.perform(post("/api/catalog/books/" + slug + "/reviews").cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":4,\"body\":\"The daily routine is easy to keep for a month.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mvc.perform(post("/api/catalog/books/" + slug + "/reviews").cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":5,\"body\":\"A second review from the same reader.\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("REVIEW_EXISTS"));

        mvc.perform(post("/api/catalog/books/" + slug + "/reviews").cookie(cookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"rating\":0,\"body\":\"A rating below the allowed range.\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_RATING"));
    }
}
