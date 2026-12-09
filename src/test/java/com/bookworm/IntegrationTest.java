package com.bookworm;

import com.bookworm.catalog.Author;
import com.bookworm.catalog.AuthorRepository;
import com.bookworm.catalog.Book;
import com.bookworm.catalog.BookRepository;
import com.bookworm.catalog.CategoryRepository;
import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import jakarta.servlet.http.Cookie;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class IntegrationTest {
    static final String TEST_PASSWORD = "Test-" + UUID.randomUUID() + "-9";
    @Autowired MockMvc mvc;
    @Autowired BookRepository books;
    @Autowired AuthorRepository authors;
    @Autowired CategoryRepository categories;
    @Autowired CustomerRepository customers;
    @Autowired PasswordEncoder encoder;
    @Autowired JdbcTemplate jdbc;
    @Autowired ObjectMapper json;

    Book createBook(int stock, int priceCents) {
        Author author = authors.findById(1L).orElseThrow();
        Book book = new Book();
        String slug = "test-" + UUID.randomUUID();
        book.setSlug(slug);
        book.setTitle("Test Book " + slug.substring(5, 13));
        book.setSubtitle("A test fixture");
        book.setAuthor(author);
        book.setCategory(categories.findById(1L).orElseThrow());
        book.setDescription("A book created for an automated test. It has a unique slug and its own stock ledger.");
        book.setBlurb("Test blurb.");
        book.setLanguage("English");
        book.setFormat("Paperback");
        book.setPriceCents(priceCents);
        book.setListPriceCents(priceCents + 500);
        book.setStockOnHand(stock);
        book.setStockReserved(0);
        book.setRating(BigDecimal.ZERO);
        book.setRatingCount(0);
        book.setSalesCount(0);
        book.setPublisher("Test Press");
        book.setIsbn("978-0-" + String.format("%07d", Math.abs(UUID.randomUUID().hashCode()) % 10_000_000));
        book.setPublishedOn(LocalDate.now());
        book.setCoverBg("#0f62fe");
        book.setCoverFg("#ffffff");
        book.setCoverAccent("#f6d55c");
        book.setBestseller(false);
        book.setNewLaunch(false);
        book.setFeatured(false);
        book.getTags().add("Test");
        books.save(book);
        jdbc.update("insert into inventory_ledger (book_id, delta_on_hand, delta_reserved, reason) values (?, ?, 0, 'SEED')",
                book.getId(), stock);
        return book;
    }

    Customer createCustomer(int giftPoints, long walletCents) {
        Customer customer = new Customer();
        customer.setId(UUID.randomUUID());
        customer.setEmail("test-" + customer.getId() + "@bookworm.test");
        customer.setDisplayName("Test Reader");
        customer.setPasswordHash(encoder.encode(TEST_PASSWORD));
        customer.setGuest(false);
        customer.setGiftPoints(giftPoints);
        customer.setGiftPointsReserved(0);
        customer.setWalletCents(walletCents);
        customer.setCreatedAt(Instant.now());
        return customers.save(customer);
    }

    Cookie login(String email, String password) throws Exception {
        MvcResult result = mvc.perform(post("/api/session/login")
                        .contentType(APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String header = result.getResponse().getHeader("Set-Cookie");
        if (header == null) throw new IllegalStateException("Login returned no cookie");
        String pair = header.substring(0, header.indexOf(';'));
        return new Cookie("BW_SESSION", pair.substring(pair.indexOf('=') + 1));
    }

    Customer fresh(UUID id) {
        return customers.findById(id).orElseThrow();
    }
}
