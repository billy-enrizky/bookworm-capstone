package com.bookworm.cart;

import com.bookworm.catalog.Book;
import com.bookworm.catalog.BookRepository;
import com.bookworm.catalog.CatalogService;
import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import com.bookworm.order.PricingService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.bookworm.cart.CartDtos.*;

@Service
public class CartService {
    private final CartRepository cart;
    private final BookRepository books;
    private final CatalogService catalog;
    private final PricingService pricing;
    private final ShopProperties props;
    private final Clock clock;
    private final CustomerRepository customers;

    public CartService(CartRepository cart, BookRepository books, CatalogService catalog, PricingService pricing,
                       ShopProperties props, Clock clock, CustomerRepository customers) {
        this.cart = cart;
        this.books = books;
        this.catalog = catalog;
        this.pricing = pricing;
        this.props = props;
        this.clock = clock;
        this.customers = customers;
    }

    @Transactional(readOnly = true)
    public CartView view(Customer customer) {
        List<CartItem> items = cart.findDetailedByCustomer(customer.getId());
        List<CartLineView> lines = items.stream()
                .map(ci -> new CartLineView(catalog.card(ci.getBook()), ci.getQuantity(),
                        ci.getBook().getPriceCents() * ci.getQuantity()))
                .toList();
        PricingService.Quote quote = lines.isEmpty() ? null : pricing.quote(customer, toLines(items), null, 0);
        return new CartView(lines, lines.stream().mapToInt(CartLineView::quantity).sum(), quote);
    }

    @Transactional(readOnly = true)
    public PricingService.Quote quote(Customer customer, String couponCode, int giftPoints) {
        List<CartItem> items = cart.findDetailedByCustomer(customer.getId());
        return pricing.quote(customer, toLines(items), couponCode, giftPoints);
    }

    @Transactional
    public CartView add(Customer customer, long bookId, int quantity) {
        if (quantity < 1 || quantity > props.maxCartQuantity()) {
            throw ApiException.badRequest("INVALID_QUANTITY", "Quantity must be between 1 and " + props.maxCartQuantity() + ".");
        }
        Book book = books.findById(bookId)
                .orElseThrow(() -> ApiException.notFound("BOOK_NOT_FOUND", "That book does not exist."));
        CartItem item = cart.findByCustomerIdAndBookId(customer.getId(), bookId).orElse(null);
        int existing = item == null ? 0 : item.getQuantity();
        int target = existing + quantity;
        if (target > props.maxCartQuantity()) {
            throw ApiException.conflict("CART_LIMIT", "A cart line can hold at most " + props.maxCartQuantity() + " copies.");
        }
        if (book.availableStock() < target) {
            throw ApiException.conflict("INSUFFICIENT_STOCK", "Only " + book.availableStock() + " copies are available.");
        }
        if (item == null) {
            item = new CartItem();
            item.setCustomer(customer);
            item.setBook(book);
            item.setAddedAt(Instant.now(clock));
        }
        item.setQuantity(target);
        cart.save(item);
        return view(customer);
    }

    @Transactional
    public CartView update(Customer customer, long bookId, int quantity) {
        if (quantity < 0 || quantity > props.maxCartQuantity()) {
            throw ApiException.badRequest("INVALID_QUANTITY", "Quantity must be between 0 and " + props.maxCartQuantity() + ".");
        }
        CartItem item = cart.findByCustomerIdAndBookId(customer.getId(), bookId)
                .orElseThrow(() -> ApiException.notFound("CART_ITEM_NOT_FOUND", "That book is not in the cart."));
        if (quantity == 0) {
            cart.delete(item);
            return view(customer);
        }
        if (item.getBook().availableStock() < quantity) {
            throw ApiException.conflict("INSUFFICIENT_STOCK", "Only " + item.getBook().availableStock() + " copies are available.");
        }
        item.setQuantity(quantity);
        cart.save(item);
        return view(customer);
    }

    @Transactional
    public CartView remove(Customer customer, long bookId) {
        CartItem item = cart.findByCustomerIdAndBookId(customer.getId(), bookId)
                .orElseThrow(() -> ApiException.notFound("CART_ITEM_NOT_FOUND", "That book is not in the cart."));
        cart.delete(item);
        return view(customer);
    }

    @Transactional
    public void mergeGuest(UUID guestId, UUID targetId) {
        List<CartItem> guestItems = cart.findDetailedByCustomer(guestId);
        Customer targetCustomer = customers.getReferenceById(targetId);
        for (CartItem guestItem : guestItems) {
            CartItem target = cart.findByCustomerIdAndBookId(targetId, guestItem.getBook().getId()).orElse(null);
            int current = target == null ? 0 : target.getQuantity();
            int room = Math.min(props.maxCartQuantity(), guestItem.getBook().availableStock());
            int desired = Math.min(current + guestItem.getQuantity(), room);
            if (desired <= current) continue;
            if (target == null) {
                target = new CartItem();
                target.setCustomer(targetCustomer);
                target.setBook(guestItem.getBook());
                target.setAddedAt(Instant.now(clock));
            }
            target.setQuantity(desired);
            cart.save(target);
        }
    }

    @Transactional
    public void clearForOrder(UUID customerId, List<Long> bookIds) {
        cart.deleteByCustomerAndBookIds(customerId, bookIds);
    }

    private List<PricingService.Line> toLines(List<CartItem> items) {
        return items.stream().map(ci -> new PricingService.Line(ci.getBook().getPriceCents(), ci.getQuantity())).toList();
    }
}
