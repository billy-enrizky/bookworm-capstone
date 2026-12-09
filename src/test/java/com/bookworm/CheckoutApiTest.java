package com.bookworm;

import com.bookworm.catalog.Book;
import com.bookworm.customer.Customer;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CheckoutApiTest extends IntegrationTest {

    @Test
    void buysABookWithCouponAndPointsAndReplaysThePaymentWithoutASecondCharge() throws Exception {
        Customer customer = createCustomer(500, 100_000);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);
        Book book = createBook(10, 2500);

        mvc.perform(post("/api/cart/items").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":" + book.getId() + ",\"quantity\":2}"))
                .andExpect(status().isOk());

        mvc.perform(post("/api/cart/quote").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"couponCode\":\"READMORE10\",\"giftPoints\":500}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotalCents").value(5000))
                .andExpect(jsonPath("$.couponDiscountCents").value(500))
                .andExpect(jsonPath("$.pointsDiscountCents").value(500))
                .andExpect(jsonPath("$.taxCents").value(520))
                .andExpect(jsonPath("$.deliveryCents").value(0))
                .andExpect(jsonPath("$.totalCents").value(4520));

        Map<String, Object> orderBody = orderBody("READMORE10", 500);
        MvcResult created = mvc.perform(post("/api/orders").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(orderBody)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalCents").value(4520))
                .andExpect(jsonPath("$.giftPointsUsed").value(500))
                .andReturn();
        String orderId = json.readTree(created.getResponse().getContentAsString()).get("id").asText();

        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isEqualTo(2);
        assertThat(jdbc.queryForObject("select gift_points_reserved from customers where id=?::uuid", Integer.class, customer.getId().toString())).isEqualTo(500);

        String paymentBody = "{\"method\":\"CARD\",\"cardNumber\":\"4242 4242 4242 4242\",\"cardName\":\"Test Reader\",\"cardExpiry\":\"12/29\",\"cardCvv\":\"123\"}";
        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-key-0001")
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.orderStatus").value("PAID"))
                .andExpect(jsonPath("$.idempotentReplay").value(false));

        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(8);
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isZero();
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?::uuid and status='SUCCEEDED'", Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select sum(delta_on_hand) from inventory_ledger where book_id=?", Long.class, book.getId())).isEqualTo(8L);
        assertThat(jdbc.queryForObject("select sum(delta_reserved) from inventory_ledger where book_id=?", Long.class, book.getId())).isZero();
        Customer after = fresh(customer.getId());
        assertThat(after.getGiftPoints()).isEqualTo(45);
        assertThat(after.getGiftPointsReserved()).isZero();

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-key-0001")
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.idempotentReplay").value(true));
        assertThat(jdbc.queryForObject("select count(*) from payments where order_id=?::uuid", Integer.class, orderId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(8);

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-key-0002")
                        .contentType(MediaType.APPLICATION_JSON).content(paymentBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_PAYABLE"));
    }

    @Test
    void aDeclinedCardKeepsTheReservationAndACancelReleasesItAndThePoints() throws Exception {
        Customer customer = createCustomer(500, 0);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);
        Book book = createBook(5, 3000);

        mvc.perform(post("/api/cart/items").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + book.getId() + ",\"quantity\":1}")).andExpect(status().isOk());

        String orderId = createOrder(cookie, "READMORE10", 500);
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isEqualTo(1);

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-decline-01")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"CARD\",\"cardNumber\":\"4000 0000 0000 0002\",\"cardName\":\"Test Reader\",\"cardExpiry\":\"12/29\",\"cardCvv\":\"123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("DECLINED"))
                .andExpect(jsonPath("$.orderStatus").value("PENDING_PAYMENT"));

        assertThat(jdbc.queryForObject("select stock_on_hand from books where id=?", Integer.class, book.getId())).isEqualTo(5);
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isEqualTo(1);
        assertThat(fresh(customer.getId()).getGiftPointsReserved()).isEqualTo(500);

        mvc.perform(post("/api/orders/" + orderId + "/cancel").cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(jdbc.queryForObject("select stock_reserved from books where id=?", Integer.class, book.getId())).isZero();
        Customer after = fresh(customer.getId());
        assertThat(after.getGiftPointsReserved()).isZero();
        assertThat(after.getGiftPoints()).isEqualTo(500);

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-after-cancel")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"method\":\"WALLET\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void walletPaymentDebitsExactlyOnce() throws Exception {
        Customer customer = createCustomer(0, 10_000);
        Cookie cookie = login(customer.getEmail(), TEST_PASSWORD);
        Book book = createBook(3, 2000);
        mvc.perform(post("/api/cart/items").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + book.getId() + ",\"quantity\":1}")).andExpect(status().isOk());
        String orderId = createOrder(cookie, null, 0);

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-wallet-01")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"WALLET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"));
        long afterFirst = fresh(customer.getId()).getWalletCents();
        assertThat(afterFirst).isEqualTo(10_000 - 2959);

        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(cookie)
                        .header("Idempotency-Key", "itest-wallet-01")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"WALLET\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.idempotentReplay").value(true));
        assertThat(fresh(customer.getId()).getWalletCents()).isEqualTo(afterFirst);
    }

    @Test
    void anotherCustomerCannotReadOrPayTheOrder() throws Exception {
        Customer owner = createCustomer(0, 0);
        Customer other = createCustomer(0, 100_000);
        Cookie ownerCookie = login(owner.getEmail(), TEST_PASSWORD);
        Cookie otherCookie = login(other.getEmail(), TEST_PASSWORD);
        Book book = createBook(3, 1500);
        mvc.perform(post("/api/cart/items").cookie(ownerCookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"bookId\":" + book.getId() + ",\"quantity\":1}")).andExpect(status().isOk());
        String orderId = createOrder(ownerCookie, null, 0);

        mvc.perform(get("/api/orders/" + orderId).cookie(otherCookie))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/orders/" + orderId + "/payments").cookie(otherCookie)
                        .header("Idempotency-Key", "itest-idor-0001")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"method\":\"WALLET\"}"))
                .andExpect(status().isNotFound());
    }

    private String createOrder(Cookie cookie, String coupon, int points) throws Exception {
        MvcResult result = mvc.perform(post("/api/orders").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(orderBody(coupon, points))))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }

    private Map<String, Object> orderBody(String coupon, int points) {
        Map<String, Object> body = new HashMap<>();
        body.put("firstName", "Test");
        body.put("lastName", "Reader");
        body.put("address1", "12 Queen St W");
        body.put("city", "Toronto");
        body.put("region", "ON");
        body.put("postalCode", "M5H 2N2");
        body.put("country", "Canada");
        body.put("phone", "+1 416 555 0142");
        body.put("priceCents", 1);
        if (coupon != null) body.put("couponCode", coupon);
        if (points > 0) body.put("giftPoints", points);
        return body;
    }
}
