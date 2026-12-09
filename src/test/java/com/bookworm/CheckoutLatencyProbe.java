package com.bookworm;

import com.bookworm.catalog.Book;
import com.bookworm.customer.Customer;
import com.bookworm.order.OrderDtos.CreateOrderRequest;
import com.bookworm.order.OrderDtos.OrderView;
import com.bookworm.order.OrderService;
import com.bookworm.payment.PaymentMethod;
import com.bookworm.payment.PaymentService;
import com.bookworm.payment.PaymentService.PaymentRequest;
import com.bookworm.cart.CartService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Not part of the regular suite: this probe records exact service-layer
 * checkout latency for the evidence pack. Run it explicitly:
 *
 * mvn -q -Dtest=CheckoutLatencyProbe test
 */
class CheckoutLatencyProbe extends IntegrationTest {
    private static final int WARMUP = 5;
    private static final int SAMPLES = 30;

    @Autowired CartService cart;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;

    @Test
    void recordCheckoutLatency() throws Exception {
        List<Long> createNs = new ArrayList<>();
        List<Long> payNs = new ArrayList<>();
        for (int i = 0; i < WARMUP + SAMPLES; i++) {
            Book book = createBook(2, 1000);
            Customer customer = createCustomer(0, 0);
            cart.add(fresh(customer.getId()), book.getId(), 1);
            long t0 = System.nanoTime();
            OrderView order = orders.create(fresh(customer.getId()), request());
            long t1 = System.nanoTime();
            payments.pay(fresh(customer.getId()), order.id(), "latency-" + i, card());
            long t2 = System.nanoTime();
            if (i >= WARMUP) {
                createNs.add(t1 - t0);
                payNs.add(t2 - t1);
            }
        }
        createNs.sort(Long::compareTo);
        payNs.sort(Long::compareTo);
        double createP50 = ms(percentile(createNs, 50));
        double createP95 = ms(percentile(createNs, 95));
        double payP50 = ms(percentile(payNs, 50));
        double payP95 = ms(percentile(payNs, 95));
        double createMax = ms(createNs.get(createNs.size() - 1));
        double payMax = ms(payNs.get(payNs.size() - 1));
        assertThat(createP95).isLessThan(2000.0);
        assertThat(payP95).isLessThan(2000.0);

        String json = """
                {
                  "samples": %d,
                  "warmup": %d,
                  "createP50Ms": %.1f,
                  "createP95Ms": %.1f,
                  "createMaxMs": %.1f,
                  "payP50Ms": %.1f,
                  "payP95Ms": %.1f,
                  "payMaxMs": %.1f,
                  "database": "PostgreSQL 16.16",
                  "note": "Service layer, one copy per order, warm Java process."
                }
                """.formatted(SAMPLES, WARMUP, createP50, createP95, createMax, payP50, payP95, payMax);
        Path out = Path.of("local_docs/evidence/load/checkout-latency.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, json);
    }

    private static long percentile(List<Long> sorted, int p) {
        int index = (int) Math.ceil(p / 100.0 * sorted.size()) - 1;
        return sorted.get(Math.max(0, index));
    }

    private static double ms(long ns) {
        return Math.round(ns / 100_000.0) / 10.0;
    }

    private CreateOrderRequest request() {
        return new CreateOrderRequest(null, "Test", "Reader", "12 Queen St W", null, "Toronto", "ON",
                "M5H 2N2", "Canada", "+1 416 555 0142", null, 0);
    }

    private PaymentRequest card() {
        return new PaymentRequest(PaymentMethod.CARD, "4242 4242 4242 4242", "Test Reader", "12/29", "123", null);
    }
}
