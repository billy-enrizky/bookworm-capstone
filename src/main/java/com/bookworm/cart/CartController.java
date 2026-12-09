package com.bookworm.cart;

import com.bookworm.common.ApiException;
import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import com.bookworm.order.PricingService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import static com.bookworm.cart.CartDtos.*;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService cart;

    public CartController(CartService cart) {
        this.cart = cart;
    }

    @GetMapping
    public CartView view(@AuthCustomer Customer customer) {
        return cart.view(require(customer));
    }

    @PostMapping("/items")
    public CartView add(@AuthCustomer Customer customer, @Valid @RequestBody AddItemRequest request) {
        return cart.add(require(customer), request.bookId(), request.quantity());
    }

    @PatchMapping("/items/{bookId}")
    public CartView update(@AuthCustomer Customer customer, @PathVariable long bookId,
                           @Valid @RequestBody UpdateItemRequest request) {
        return cart.update(require(customer), bookId, request.quantity());
    }

    @DeleteMapping("/items/{bookId}")
    public CartView remove(@AuthCustomer Customer customer, @PathVariable long bookId) {
        return cart.remove(require(customer), bookId);
    }

    @PostMapping("/quote")
    public PricingService.Quote quote(@AuthCustomer Customer customer, @RequestBody QuoteRequest request) {
        return cart.quote(require(customer), request.couponCode(), request.giftPoints() == null ? 0 : request.giftPoints());
    }

    private static Customer require(Customer customer) {
        if (customer == null) throw ApiException.unauthorized("Start a session first.");
        return customer;
    }
}
