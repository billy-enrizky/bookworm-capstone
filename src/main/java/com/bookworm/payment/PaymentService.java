package com.bookworm.payment;

import com.bookworm.cart.CartRepository;
import com.bookworm.catalog.Book;
import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import com.bookworm.order.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class PaymentService {
    private static final Logger log = LoggerFactory.getLogger(PaymentService.class);

    public record PaymentRequest(PaymentMethod method, String cardNumber, String cardName,
                                 String cardExpiry, String cardCvv, String upiId) {}

    public record PaymentView(UUID paymentId, UUID orderId, String orderNumber, String paymentStatus,
                              String orderStatus, int amountCents, String message, String reference,
                              String cardLast4, boolean idempotentReplay) {}

    private record Attempt(UUID paymentId, UUID orderId, String orderNumber, int amount,
                           PaymentMethod method, String cardLast4) {}

    private record BeginResult(PaymentView existing, Attempt attempt) {}

    private final PaymentRepository payments;
    private final OrderRepository orders;
    private final OrderService orderService;
    private final CustomerRepository customers;
    private final InventoryService inventory;
    private final CartRepository cart;
    private final SimulatedGateway gateway;
    private final ShopProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, OrderRepository orders, OrderService orderService,
                          CustomerRepository customers, InventoryService inventory, CartRepository cart,
                          SimulatedGateway gateway, ShopProperties props, Clock clock,
                          PlatformTransactionManager manager) {
        this.payments = payments;
        this.orders = orders;
        this.orderService = orderService;
        this.customers = customers;
        this.inventory = inventory;
        this.cart = cart;
        this.gateway = gateway;
        this.props = props;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    public PaymentView pay(Customer current, UUID orderId, String idempotencyKey, PaymentRequest request) {
        if (current == null) throw ApiException.unauthorized("Start a session first.");
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9._:-]{8,80}")) {
            throw ApiException.badRequest("IDEMPOTENCY_KEY_REQUIRED",
                    "Send an Idempotency-Key header with 8 to 80 letters, digits, dots, colons, dashes or underscores.");
        }
        if (request == null || request.method() == null) {
            throw ApiException.badRequest("PAYMENT_METHOD_REQUIRED", "Choose a payment method.");
        }
        BeginResult begun = Objects.requireNonNull(tx.execute(status ->
                begin(current, orderId, idempotencyKey, request)));
        if (begun.existing() != null) return begun.existing();

        Attempt attempt = begun.attempt();
        SimulatedGateway.GatewayResult result = switch (attempt.method()) {
            case CARD -> gateway.chargeCard(request.cardNumber(), request.cardName(), request.cardExpiry(), request.cardCvv());
            case UPI -> gateway.chargeUpi(request.upiId());
            case WALLET -> new SimulatedGateway.GatewayResult(true, "WALLET", null, "Wallet debit approved.");
        };
        PaymentView view = Objects.requireNonNull(tx.execute(status ->
                complete(current, attempt, result, request)));
        log.info("payment {} for order {} ended {}", view.paymentId(), view.orderNumber(), view.paymentStatus());
        return view;
    }

    private BeginResult begin(Customer current, UUID orderId, String key, PaymentRequest request) {
        Order order = orders.findByIdForUpdate(orderId)
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist."));
        if (!order.getCustomerId().equals(current.getId())) {
            throw ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
        }
        Payment existing = payments.findByOrderIdAndIdempotencyKey(orderId, key).orElse(null);
        if (existing != null) {
            if (existing.getStatus() == PaymentStatus.PENDING) {
                throw ApiException.conflict("PAYMENT_IN_PROGRESS", "A payment with this key is still in progress.");
            }
            return new BeginResult(view(existing, order, true), null);
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw ApiException.conflict("ORDER_NOT_PAYABLE", "This order is " + order.getStatus().name().toLowerCase().replace('_', ' ') + ".");
        }
        if (!order.getExpiresAt().isAfter(Instant.now(clock))) {
            orderService.expireLocked(order, "The reservation expired before payment.");
            throw ApiException.conflict("ORDER_EXPIRED", "The payment window expired. Place the order again.");
        }
        if (payments.findFirstByOrderIdAndStatus(orderId, PaymentStatus.PENDING).isPresent()) {
            throw ApiException.conflict("PAYMENT_IN_PROGRESS", "Another payment for this order is still in progress.");
        }
        String last4 = request.method() == PaymentMethod.CARD && request.cardNumber() != null
                ? request.cardNumber().replaceAll("\\D", "") : null;
        if (last4 != null && last4.length() >= 4) last4 = last4.substring(last4.length() - 4);
        else last4 = null;
        Payment payment = new Payment();
        payment.setId(UUID.randomUUID());
        payment.setOrderId(orderId);
        payment.setIdempotencyKey(key);
        payment.setMethod(request.method());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setAmountCents(order.getTotalCents());
        payment.setCardLast4(last4);
        payment.setCreatedAt(Instant.now(clock));
        payments.save(payment);
        return new BeginResult(null, new Attempt(payment.getId(), orderId, order.getOrderNumber(),
                order.getTotalCents(), request.method(), last4));
    }

    private PaymentView complete(Customer current, Attempt attempt, SimulatedGateway.GatewayResult result,
                                 PaymentRequest request) {
        Order order = orders.findByIdForUpdate(attempt.orderId())
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist."));
        Payment payment = payments.findByIdForUpdate(attempt.paymentId())
                .orElseThrow(() -> ApiException.notFound("PAYMENT_NOT_FOUND", "That payment does not exist."));
        if (payment.getStatus() != PaymentStatus.PENDING) {
            return view(payment, order, true);
        }
        if (!order.getStatus().equals(OrderStatus.PENDING_PAYMENT)) {
            return finishDeclined(payment, order, "ORDER_NOT_PAYABLE",
                    "The order is no longer payable. No money was taken.");
        }
        if (!order.getExpiresAt().isAfter(Instant.now(clock))) {
            orderService.expireLocked(order, "The reservation expired during payment.");
            return finishDeclined(payment, order, "ORDER_EXPIRED",
                    "The payment window closed. No money was taken.");
        }
        if (payment.getMethod() == PaymentMethod.WALLET) {
            Customer customer = customers.findByIdForUpdate(current.getId()).orElseThrow();
            if (customer.getWalletCents() < payment.getAmountCents()) {
                return finishDeclined(payment, order, "INSUFFICIENT_FUNDS",
                        "The wallet balance is below the order total.");
            }
            customer.setWalletCents(customer.getWalletCents() - payment.getAmountCents());
            customers.save(customer);
            result = new SimulatedGateway.GatewayResult(true, "WALLET-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(),
                    null, "Wallet debit approved.");
        }
        if (!result.success()) {
            payment.setFailureCode(result.failureCode());
            return finishDeclined(payment, order, result.failureCode(), result.message());
        }

        Customer customer = customers.findByIdForUpdate(order.getCustomerId()).orElseThrow();
        if (order.getGiftPointsUsed() > 0) {
            if (customer.getGiftPointsReserved() < order.getGiftPointsUsed()) {
                throw new IllegalStateException("Reserved gift points are below the order amount");
            }
            customer.setGiftPoints(customer.getGiftPoints() - order.getGiftPointsUsed());
            customer.setGiftPointsReserved(customer.getGiftPointsReserved() - order.getGiftPointsUsed());
        }
        int earned = (order.getTotalCents() / 100) * props.pointsPerDollar();
        customer.setGiftPoints(customer.getGiftPoints() + earned);
        customers.save(customer);

        List<Long> ids = order.getItems().stream().map(OrderItem::getBookId).toList();
        Map<Long, Book> locked = inventory.lockBooks(ids);
        for (OrderItem line : order.getItems()) {
            inventory.commitSale(locked.get(line.getBookId()), line.getQuantity(), order.getId());
        }

        Instant now = Instant.now(clock);
        OrderStatus from = order.getStatus();
        order.setStatus(OrderStatus.PAID);
        order.setPaidAt(now);
        order.setUpdatedAt(now);
        order.setPaymentMethod(payment.getMethod().name());
        order.setPaymentReference(result.reference());
        OrderEvent event = new OrderEvent();
        event.setFromStatus(from.name());
        event.setToStatus(OrderStatus.PAID.name());
        event.setReason("Payment captured with " + payment.getMethod().name() + ".");
        event.setCreatedAt(now);
        order.addEvent(event);
        orders.save(order);
        cart.deleteByCustomerAndBookIds(order.getCustomerId(), ids);

        payment.setStatus(PaymentStatus.SUCCEEDED);
        payment.setReference(result.reference());
        payment.setCompletedAt(now);
        payments.save(payment);
        return view(payment, order, false);
    }

    private PaymentView finishDeclined(Payment payment, Order order, String code, String message) {
        payment.setStatus(PaymentStatus.DECLINED);
        payment.setFailureCode(code);
        payment.setCompletedAt(Instant.now(clock));
        payments.save(payment);
        return new PaymentView(payment.getId(), order.getId(), order.getOrderNumber(), payment.getStatus().name(),
                order.getStatus().name(), payment.getAmountCents(), message, null, payment.getCardLast4(), false);
    }

    private PaymentView view(Payment payment, Order order, boolean replay) {
        String message = switch (payment.getStatus()) {
            case SUCCEEDED -> "Payment captured. The order is confirmed.";
            case DECLINED -> "The payment was declined. The reservation is held until " + order.getExpiresAt() + ".";
            case PENDING -> "The payment is in progress.";
            default -> "The payment did not complete.";
        };
        return new PaymentView(payment.getId(), order.getId(), order.getOrderNumber(), payment.getStatus().name(),
                order.getStatus().name(), payment.getAmountCents(), message, payment.getReference(),
                payment.getCardLast4(), replay);
    }

    public List<PaymentView> history(Customer current, UUID orderId) {
        if (current == null) throw ApiException.unauthorized("Start a session first.");
        Order order = orders.findById(orderId)
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist."));
        if (!order.getCustomerId().equals(current.getId())) {
            throw ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
        }
        return payments.findByOrderIdOrderByCreatedAtAsc(orderId).stream()
                .map(p -> view(p, order, false)).toList();
    }
}
