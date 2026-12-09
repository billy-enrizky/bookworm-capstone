package com.bookworm.wishlist;

import com.bookworm.catalog.Book;
import com.bookworm.catalog.BookRepository;
import com.bookworm.catalog.CatalogDtos.BookCardView;
import com.bookworm.catalog.CatalogService;
import com.bookworm.common.ApiException;
import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class WishlistService {
    private final WishlistRepository wishlist;
    private final BookRepository books;
    private final CatalogService catalog;
    private final Clock clock;
    private final CustomerRepository customers;

    public WishlistService(WishlistRepository wishlist, BookRepository books, CatalogService catalog, Clock clock,
                           CustomerRepository customers) {
        this.wishlist = wishlist;
        this.books = books;
        this.catalog = catalog;
        this.clock = clock;
        this.customers = customers;
    }

    @Transactional(readOnly = true)
    public List<BookCardView> list(Customer customer) {
        return wishlist.findDetailedByCustomer(customer.getId()).stream().map(w -> catalog.card(w.getBook())).toList();
    }

    @Transactional
    public List<BookCardView> add(Customer customer, long bookId) {
        if (wishlist.existsByCustomerIdAndBookId(customer.getId(), bookId)) {
            return list(customer);
        }
        Book book = books.findById(bookId)
                .orElseThrow(() -> ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        WishlistItem item = new WishlistItem();
        item.setCustomer(customer);
        item.setBook(book);
        item.setAddedAt(Instant.now(clock));
        wishlist.save(item);
        return list(customer);
    }

    @Transactional
    public List<BookCardView> remove(Customer customer, long bookId) {
        wishlist.findByCustomerIdAndBookId(customer.getId(), bookId).ifPresent(wishlist::delete);
        return list(customer);
    }

    @Transactional
    public void mergeGuest(UUID guestId, UUID targetId) {
        Customer target = customers.getReferenceById(targetId);
        for (WishlistItem item : wishlist.findDetailedByCustomer(guestId)) {
            if (!wishlist.existsByCustomerIdAndBookId(targetId, item.getBook().getId())) {
                WishlistItem copy = new WishlistItem();
                copy.setCustomer(target);
                copy.setBook(item.getBook());
                copy.setAddedAt(item.getAddedAt());
                wishlist.save(copy);
            }
        }
    }
}
