package com.bookworm.order;

import com.bookworm.cart.CartDtos.CartView;
import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

import static com.bookworm.order.OrderDtos.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderView create(@AuthCustomer Customer customer, @Valid @RequestBody CreateOrderRequest request) {
        return orders.create(customer, request);
    }

    @GetMapping
    public List<OrderView> list(@AuthCustomer Customer customer) {
        return orders.list(customer);
    }

    @GetMapping("/{id}")
    public OrderView get(@AuthCustomer Customer customer, @PathVariable UUID id) {
        return orders.get(customer, id);
    }

    @PostMapping("/{id}/cancel")
    public OrderView cancel(@AuthCustomer Customer customer, @PathVariable UUID id) {
        return orders.cancel(customer, id);
    }

    @PostMapping("/{id}/buy-again")
    public BuyAgainView buyAgain(@AuthCustomer Customer customer, @PathVariable UUID id) {
        return orders.buyAgain(customer, id);
    }
}
