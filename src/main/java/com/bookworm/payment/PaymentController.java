package com.bookworm.payment;

import com.bookworm.customer.AuthCustomer;
import com.bookworm.customer.Customer;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/orders/{orderId}/payments")
public class PaymentController {
    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @PostMapping
    public PaymentService.PaymentView pay(@AuthCustomer Customer customer, @PathVariable UUID orderId,
                                          @RequestHeader(name = "Idempotency-Key", required = false) String key,
                                          @RequestBody PaymentService.PaymentRequest request) {
        return payments.pay(customer, orderId, key, request);
    }

    @GetMapping
    public List<PaymentService.PaymentView> history(@AuthCustomer Customer customer, @PathVariable UUID orderId) {
        return payments.history(customer, orderId);
    }
}
