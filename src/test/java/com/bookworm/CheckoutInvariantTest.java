package com.bookworm;

import com.bookworm.catalog.Book;
import com.bookworm.customer.Customer;
import com.bookworm.order.OrderDtos.CreateOrderRequest;
import com.bookworm.order.OrderRepository;
import com.bookworm.order.OrderService;
import com.bookworm.order.OrderStatus;
import com.bookworm.order.OrderDtos.OrderView;
import com.bookworm.payment.PaymentMethod;
import com.bookworm.payment.PaymentService;
import com.bookworm.payment.PaymentService.PaymentRequest;
import com.bookworm.cart.CartService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Generated operation sequences against the real services and PostgreSQL.
 *
 * The property: for every sequence of place, pay, decline and cancel operations,
 * on_hand + sold is 20, reserved equals the number of pending orders, the ledger
 * agrees with the book row, and no order has more than one successful payment.
 */
class CheckoutInvariantTest extends IntegrationTest {
    private static final int INITIAL_STOCK = 20;

    @Autowired CartService cart;
    @Autowired OrderService orders;
    @Autowired PaymentService payments;
    @Autowired OrderRepository orderRepository;

    private Book book;
    private Customer customer;

    @BeforeEach
    void setUp() {
        book = createBook(INITIAL_STOCK, 2499);
        customer = createCustomer(1000, 100_000);
    }

    @Test
    void generatedSequencesPreserveTheInventoryAndPaymentInvariants() {
        for (int seed = 0; seed < 24; seed++) {
            reset();
            Random random = new Random(seed);
            for (int step = 0; step < 8; step++) {
                int action = random.nextInt(4);
                try {
                    switch (action) {
                        case 0 -> placeOne();
                        case 1 -> payOldest(true, seed, step);
                        case 2 -> payOldest(false, seed, step);
                        case 3 -> cancelOldest();
                        default -> throw new IllegalStateException();
                    }
                } catch (com.bookworm.common.ApiException expectedStateError) {
                    // A generated step may be invalid in the current state. The invariants still apply.
                }
                assertInvariants(seed, step);
            }
        }
    }

    private void reset() {
        String cid = customer.getId().toString();
        jdbc.update("delete from payments where order_id in (select id from orders where customer_id=?::uuid)", cid);
        jdbc.update("delete from order_events where order_id in (select id from orders where customer_id=?::uuid)", cid);
        jdbc.update("delete from order_items where order_id in (select id from orders where customer_id=?::uuid)", cid);
        jdbc.update("delete from inventory_ledger where order_id in (select id from orders where customer_id=?::uuid)", cid);
        jdbc.update("delete from orders where customer_id=?::uuid", cid);
        jdbc.update("delete from cart_items where customer_id=?::uuid", cid);
        jdbc.update("delete from inventory_ledger where book_id=? and reason <> 'SEED'", book.getId());
        jdbc.update("update books set stock_on_hand=?, stock_reserved=0 where id=?", INITIAL_STOCK, book.getId());
        jdbc.update("update customers set gift_points=1000, gift_points_reserved=0, wallet_cents=100000 where id=?::uuid", cid);
    }

    private void placeOne() {
        jdbc.update("delete from cart_items where customer_id=?::uuid", customer.getId().toString());
        cart.add(fresh(customer.getId()), book.getId(), 1);
        orders.create(fresh(customer.getId()), request());
    }

    private void payOldest(boolean succeed, int seed, int step) {
        List<OrderView> pending = orderRepository.findByCustomerIdAndStatusOrderByCreatedAtAsc(
                        customer.getId(), OrderStatus.PENDING_PAYMENT)
                .stream().map(orders::view).toList();
        if (pending.isEmpty()) return;
        OrderView order = pending.get(0);
        PaymentRequest request = succeed
                ? new PaymentRequest(PaymentMethod.CARD, "4242 4242 4242 4242", "Test Reader", "12/29", "123", null)
                : new PaymentRequest(PaymentMethod.CARD, "4000 0000 0000 0002", "Test Reader", "12/29", "123", null);
        payments.pay(fresh(customer.getId()), order.id(), "inv-" + seed + "-" + step + "-" + order.id(), request);
    }

    private void cancelOldest() {
        List<OrderView> pending = orderRepository.findByCustomerIdAndStatusOrderByCreatedAtAsc(
                        customer.getId(), OrderStatus.PENDING_PAYMENT)
                .stream().map(orders::view).toList();
        if (!pending.isEmpty()) orders.cancel(fresh(customer.getId()), pending.get(0).id());
    }

    private void assertInvariants(int seed, int step) {
        String context = "seed " + seed + " step " + step;
        Book b = books.findById(book.getId()).orElseThrow();
        assertThat(b.getStockOnHand()).as(context).isGreaterThanOrEqualTo(0);
        assertThat(b.getStockReserved()).as(context).isGreaterThanOrEqualTo(0);
        assertThat(b.getStockReserved()).as(context).isLessThanOrEqualTo(b.getStockOnHand());
        assertThat(jdbc.queryForObject("select coalesce(sum(delta_on_hand),0) from inventory_ledger where book_id=?",
                Long.class, book.getId())).as(context).isEqualTo((long) b.getStockOnHand());
        assertThat(jdbc.queryForObject("select coalesce(sum(delta_reserved),0) from inventory_ledger where book_id=?",
                Long.class, book.getId())).as(context).isEqualTo((long) b.getStockReserved());
        long pending = jdbc.queryForObject("select count(*) from orders where customer_id=?::uuid and status='PENDING_PAYMENT'",
                Long.class, customer.getId().toString());
        assertThat(b.getStockReserved()).as(context).isEqualTo((int) pending);
        long paidQty = jdbc.queryForObject("""
                select coalesce(sum(oi.quantity),0) from order_items oi
                join orders o on o.id=oi.order_id
                where o.customer_id=?::uuid and o.status='PAID' and oi.book_id=?
                """, Long.class, customer.getId().toString(), book.getId());
        assertThat(b.getStockOnHand() + paidQty).as(context).isEqualTo(INITIAL_STOCK);
        long duplicateSuccesses = jdbc.queryForObject("""
                select count(*) from (
                  select order_id from payments where status='SUCCEEDED'
                  group by order_id having count(*) > 1
                ) duplicates
                where order_id in (select id from orders where customer_id=?::uuid)
                """, Long.class, customer.getId().toString());
        assertThat(duplicateSuccesses).as(context).isZero();
    }

    private CreateOrderRequest request() {
        return new CreateOrderRequest(null, "Test", "Reader", "12 Queen St W", null, "Toronto", "ON", "M5H 2N2", "Canada", "+1 416 555 0142", null, 0);
    }
}
