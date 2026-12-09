package com.bookworm.order;

import com.bookworm.catalog.Book;
import com.bookworm.catalog.BookRepository;
import com.bookworm.common.ApiException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.*;

@Service
public class InventoryService {
    private final BookRepository books;
    private final InventoryLedgerRepository ledger;
    private final Clock clock;
    private final EntityManager entityManager;

    public InventoryService(BookRepository books, InventoryLedgerRepository ledger, Clock clock,
                            EntityManager entityManager) {
        this.books = books;
        this.ledger = ledger;
        this.clock = clock;
        this.entityManager = entityManager;
    }

    public Map<Long, Book> lockBooks(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) throw ApiException.badRequest("CART_EMPTY", "The cart is empty.");
        List<Long> sorted = new ArrayList<>(new TreeSet<>(ids));
        List<Book> found = new ArrayList<>(books.findAllById(sorted));
        found.sort(java.util.Comparator.comparing(Book::getId));
        if (found.size() != sorted.size()) {
            throw ApiException.notFound("BOOK_NOT_FOUND", "A book in the order no longer exists.");
        }
        // A cart query may already have loaded these rows into the persistence context.
        // Refresh with a write lock so every transaction reads the committed stock after
        // the previous reservation releases its row lock.
        for (Book book : found) {
            entityManager.refresh(book, LockModeType.PESSIMISTIC_WRITE);
        }
        Map<Long, Book> byId = new LinkedHashMap<>();
        for (Book book : found) {
            byId.put(book.getId(), book);
        }
        return byId;
    }

    public void reserve(Book book, int quantity, UUID orderId) {
        if (quantity < 1) throw ApiException.badRequest("INVALID_QUANTITY", "Quantity must be at least one.");
        if (book.availableStock() < quantity) {
            throw ApiException.conflict("INSUFFICIENT_STOCK",
                    "Only " + book.availableStock() + " copies of " + book.getTitle() + " are available.");
        }
        book.setStockReserved(book.getStockReserved() + quantity);
        books.save(book);
        record(book.getId(), 0, quantity, LedgerReason.RESERVE, orderId);
    }

    public void releaseReservation(Book book, int quantity, UUID orderId, LedgerReason reason) {
        if (quantity < 1) return;
        if (book.getStockReserved() < quantity) {
            throw new IllegalStateException("Reservation release exceeds reserved stock for book " + book.getId());
        }
        book.setStockReserved(book.getStockReserved() - quantity);
        books.save(book);
        record(book.getId(), 0, -quantity, reason, orderId);
    }

    public void commitSale(Book book, int quantity, UUID orderId) {
        if (book.getStockReserved() < quantity) {
            throw new IllegalStateException("Sale exceeds reserved stock for book " + book.getId());
        }
        if (book.getStockOnHand() < quantity) {
            throw new IllegalStateException("Sale exceeds on-hand stock for book " + book.getId());
        }
        book.setStockOnHand(book.getStockOnHand() - quantity);
        book.setStockReserved(book.getStockReserved() - quantity);
        books.save(book);
        record(book.getId(), -quantity, -quantity, LedgerReason.SALE, orderId);
    }

    public void restock(Book book, int quantity, UUID orderId) {
        book.setStockOnHand(book.getStockOnHand() + quantity);
        books.save(book);
        record(book.getId(), quantity, 0, LedgerReason.REFUND, orderId);
    }

    public long ledgerOnHand(Long bookId) {
        return ledger.sumOnHand(bookId);
    }

    public long ledgerReserved(Long bookId) {
        return ledger.sumReserved(bookId);
    }

    private void record(Long bookId, int deltaOnHand, int deltaReserved, LedgerReason reason, UUID orderId) {
        InventoryLedger entry = new InventoryLedger();
        entry.setBookId(bookId);
        entry.setDeltaOnHand(deltaOnHand);
        entry.setDeltaReserved(deltaReserved);
        entry.setReason(reason);
        entry.setOrderId(orderId);
        entry.setCreatedAt(Instant.now(clock));
        ledger.save(entry);
    }
}
