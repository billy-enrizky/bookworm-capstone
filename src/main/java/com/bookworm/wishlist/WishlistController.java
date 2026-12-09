package com.bookworm.wishlist;

import com.bookworm.catalog.CatalogDtos.BookCardView;
import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import com.bookworm.common.ApiException;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/wishlist")
public class WishlistController {
    private final WishlistService wishlist;

    public WishlistController(WishlistService wishlist) {
        this.wishlist = wishlist;
    }

    @GetMapping
    public List<BookCardView> list(@AuthCustomer Customer customer) {
        require(customer);
        return wishlist.list(customer);
    }

    @PostMapping("/{bookId}")
    public List<BookCardView> add(@AuthCustomer Customer customer, @PathVariable long bookId) {
        require(customer);
        return wishlist.add(customer, bookId);
    }

    @DeleteMapping("/{bookId}")
    public List<BookCardView> remove(@AuthCustomer Customer customer, @PathVariable long bookId) {
        require(customer);
        return wishlist.remove(customer, bookId);
    }

    private static void require(Customer customer) {
        if (customer == null) throw ApiException.unauthorized("Start a session first.");
        if (customer.isGuest()) throw ApiException.forbidden("Create an account to use the wishlist.");
    }
}
