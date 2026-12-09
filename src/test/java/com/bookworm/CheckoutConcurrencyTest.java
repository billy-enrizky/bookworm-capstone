package com.bookworm;

import com.bookworm.catalog.Book;
import com.bookworm.customer.Customer;
import com.bookworm.order.OrderDtos.CreateOrderRequest;
import com.bookworm.order.OrderService;
import com.bookworm.order.OrderDtos.OrderView;
import com.bookworm.payment.PaymentService;
import com.bookworm.payment.PaymentService.PaymentRequest;
import com.bookworm.payment.PaymentMethod;
import com.bookworm.cart.CartService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

class CheckoutConcurrencyTest extends IntegrationTest {
    @Autowired CartService cart;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;

    @Test
    void twelveRetriesWithOneKeyProduceOneChargeAndOneStockDecrement() throws Exception {
        Customer customer = createCustomer(0, 0);
        Book book = createBook(5, 2500);
        cart.add(fresh(customer.getId()), book.getId(), 2);
        OrderView order = orders.create(fresh(customer.getId()), request());

        int clients = 12;
        ExecutorService pool = Executors.newFixedThreadPool(clients);
        CountDownLatch ready = new CountDownLatch(clients);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<PaymentService.PaymentView>> futures = new ArrayList<>();
        PaymentRequest card = card();
        for (int i = 0; i < clients; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return payments.pay(fresh(customer.getId()), order.id(), "concurrent-key-0001", card);
            }));
        }
        ready.await(5, TimeUnit.SECONDS);
        start.countDown();
        int nonReplaySuccess = 0;
        int replaySuccess = 0;
        int conflicts = 0;
        for (Future<PaymentService.PaymentView> future : futures) {
            try {
                PaymentService.PaymentView result = future.get(20, TimeUnit.SECONDS);
                assertThat(result.paymentStatus()).isEqualTo("SUCCEEDED");
                if (result.idempotentReplay()) replaySuccess++;
                else nonReplaySuccess++;
            } catch (ExecutionException e) {
                if (e.getCause() instanceof com.bookworm.common.ApiException api
                        && "PAYMENT_IN_PROGRESS".equals(api.code())) {
                    conflicts++;
                } else {
                    throw e;
                }
            }
        }
        pool.shutdownNow();

        assertThat(nonReplaySuccess).isEqualTo(1);
        assertThat(nonReplaySuccess + replaySuccess + conflicts).isEqualTo(clients);
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?::uuid and idempotency_key='concurrent-key-0001'",
                Integer.class, order.id().toString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?::uuid and status='SUCCEEDED'",
                Integer.class, order.id().toString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(3);
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isZero();

        PaymentService.PaymentView replay = payments.pay(fresh(customer.getId()), order.id(), "concurrent-key-0001", card);
        assertThat(replay.paymentStatus()).isEqualTo("SUCCEEDED");
        assertThat(replay.idempotentReplay()).isTrue();
        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(3);
    }

    @Test
    void eightCustomersCompeteForOneCopyAndOnlyOneReservesIt() throws Exception {
        Book book = createBook(1, 2000);
        List<Customer> buyers = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            Customer c = createCustomer(0, 0);
            cart.add(fresh(c.getId()), book.getId(), 1);
            buyers.add(c);
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<OrderView>> futures = new ArrayList<>();
        for (Customer buyer : buyers) {
            futures.add(pool.submit(() -> {
                start.await(5, TimeUnit.SECONDS);
                return orders.create(fresh(buyer.getId()), request());
            }));
        }
        start.countDown();
        List<OrderView> winners = new ArrayList<>();
        int stockErrors = 0;
        for (Future<OrderView> future : futures) {
            try {
                winners.add(future.get(20, TimeUnit.SECONDS));
            } catch (ExecutionException e) {
                if (e.getCause() instanceof com.bookworm.common.ApiException api
                        && "INSUFFICIENT_STOCK".equals(api.code())) {
                    stockErrors++;
                } else {
                    throw e;
                }
            }
        }
        pool.shutdownNow();

        assertThat(winners).hasSize(1);
        assertThat(stockErrors).isEqualTo(7);
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(1);

        String winnerCustomerId = jdbc.queryForObject("select customer_id::text from orders where id=?::uuid",
                String.class, winners.get(0).id().toString());
        payments.pay(fresh(java.util.UUID.fromString(winnerCustomerId)), winners.get(0).id(), "oversell-key-0001", card());
        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isZero();
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isZero();
    }

    private CreateOrderRequest request() {
        return new CreateOrderRequest(null, "Test", "Reader", "12 Queen St W", null, "Toronto", "ON", "M5H 2N2", "Canada", "+1 416 555 0142", null, 0);
    }

    private PaymentRequest card() {
        return new PaymentRequest(PaymentMethod.CARD, "4242 4242 4242 4242", "Test Reader", "12/29", "123", null);
    }
}
