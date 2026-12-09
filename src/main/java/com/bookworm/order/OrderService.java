package com.bookworm.order;

import com.bookworm.cart.CartDtos.CartView;
import com.bookworm.cart.CartItem;
import com.bookworm.cart.CartRepository;
import com.bookworm.cart.CartService;
import com.bookworm.catalog.Book;
import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.customer.Customer;
import com.bookworm.customer.CustomerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static com.bookworm.order.OrderDtos.*;

@Service
public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final OrderRepository orders;
    private final CartRepository cart;
    private final CartService cartService;
    private final CustomerRepository customers;
    private final InventoryService inventory;
    private final PricingService pricing;
    private final ShopProperties props;
    private final Clock clock;
    private final TransactionTemplate tx;

    public OrderService(OrderRepository orders, CartRepository cart, CartService cartService,
                        CustomerRepository customers, InventoryService inventory, PricingService pricing,
                        ShopProperties props, Clock clock, PlatformTransactionManager manager) {
        this.orders = orders;
        this.cart = cart;
        this.cartService = cartService;
        this.customers = customers;
        this.inventory = inventory;
        this.pricing = pricing;
        this.props = props;
        this.clock = clock;
        this.tx = new TransactionTemplate(manager);
    }

    @Transactional
    public OrderView create(Customer current, CreateOrderRequest request) {
        if (current == null) throw ApiException.unauthorized("Start a session first.");
        if (current.isGuest()) throw ApiException.forbidden("Create an account to place an order.");
        Customer customer = customers.findByIdForUpdate(current.getId())
                .orElseThrow(() -> ApiException.unauthorized("The session has expired."));
        List<CartItem> items = cart.findDetailedByCustomer(customer.getId());
        if (items.isEmpty()) throw ApiException.badRequest("CART_EMPTY", "The cart is empty.");
        Map<Long, Book> locked = inventory.lockBooks(items.stream().map(ci -> ci.getBook().getId()).toList());
        for (CartItem item : items) {
            Book book = locked.get(item.getBook().getId());
            if (book.availableStock() < item.getQuantity()) {
                throw ApiException.conflict("INSUFFICIENT_STOCK",
                        "Only " + book.availableStock() + " copies of " + book.getTitle() + " are available.");
            }
        }
        int points = request.giftPoints() == null ? 0 : request.giftPoints();
        PricingService.Quote quote = pricing.quote(customer, lines(items), request.couponCode(), points);
        if (quote.giftPointsUsed() > customer.availablePoints()) {
            throw ApiException.conflict("INSUFFICIENT_POINTS", "The gift point balance changed. Review the order and try again.");
        }
        Instant now = Instant.now(clock);
        Order order = new Order();
        order.setId(UUID.randomUUID());
        order.setOrderNumber(nextNumber());
        order.setCustomerId(customer.getId());
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setSubtotalCents(quote.subtotalCents());
        order.setCouponCode(quote.couponCode());
        order.setCouponDiscountCents(quote.couponDiscountCents());
        order.setPointsDiscountCents(quote.pointsDiscountCents());
        order.setTaxCents(quote.taxCents());
        order.setDeliveryCents(quote.deliveryCents());
        order.setTotalCents(quote.totalCents());
        order.setGiftPointsUsed(quote.giftPointsUsed());
        order.setEmail(request.email() == null || request.email().isBlank() ? customer.getEmail() : request.email().trim());
        order.setShipFirstName(request.firstName().trim());
        order.setShipLastName(request.lastName().trim());
        order.setShipAddress1(request.address1().trim());
        order.setShipAddress2(blank(request.address2()));
        order.setShipCity(request.city().trim());
        order.setShipRegion(request.region().trim());
        order.setShipPostalCode(request.postalCode().trim());
        order.setShipCountry(request.country().trim());
        order.setShipPhone(request.phone().trim());
        order.setCreatedAt(now);
        order.setUpdatedAt(now);
        order.setExpiresAt(now.plus(props.reservationMinutes(), ChronoUnit.MINUTES));
        for (CartItem item : items) {
            Book book = locked.get(item.getBook().getId());
            OrderItem line = new OrderItem();
            line.setBookId(book.getId());
            line.setBookSlug(book.getSlug());
            line.setTitle(book.getTitle());
            line.setAuthorName(book.getAuthor().getName());
            line.setFormat(book.getFormat());
            line.setUnitPriceCents(book.getPriceCents());
            line.setQuantity(item.getQuantity());
            line.setCoverBg(book.getCoverBg());
            line.setCoverFg(book.getCoverFg());
            line.setCoverAccent(book.getCoverAccent());
            order.addItem(line);
        }
        event(order, null, OrderStatus.PENDING_PAYMENT, "Checkout created a reservation for " + props.reservationMinutes() + " minutes.", now);
        orders.saveAndFlush(order);
        for (CartItem item : items) {
            inventory.reserve(locked.get(item.getBook().getId()), item.getQuantity(), order.getId());
        }
        if (quote.giftPointsUsed() > 0) {
            customer.setGiftPointsReserved(customer.getGiftPointsReserved() + quote.giftPointsUsed());
            customers.save(customer);
        }
        cart.deleteByCustomerAndBookIds(customer.getId(), items.stream().map(ci -> ci.getBook().getId()).toList());
        log.info("order {} created for customer {} total {}", order.getOrderNumber(), customer.getId(), order.getTotalCents());
        return view(order);
    }

    @Transactional(readOnly = true)
    public List<OrderView> list(Customer current) {
        require(current);
        return orders.findForCustomer(current.getId()).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public OrderView get(Customer current, UUID id) {
        require(current);
        return view(orders.findForCustomerById(id, current.getId())
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist.")));
    }

    @Transactional
    public OrderView cancel(Customer current, UUID id) {
        require(current);
        Order order = orders.findByIdForUpdate(id)
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist."));
        if (!order.getCustomerId().equals(current.getId())) {
            throw ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist.");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw ApiException.conflict("ORDER_NOT_CANCELLABLE", "Only an unpaid order can be cancelled.");
        }
        release(order, OrderStatus.CANCELLED, "Customer cancelled the order.");
        return view(order);
    }

    @Transactional
    public BuyAgainView buyAgain(Customer current, UUID id) {
        require(current);
        Order order = orders.findForCustomerById(id, current.getId())
                .orElseThrow(() -> ApiException.notFound("ORDER_NOT_FOUND", "That order does not exist."));
        int added = 0;
        List<String> skipped = new ArrayList<>();
        List<OrderItem> sortedLines = order.getItems().stream().sorted(java.util.Comparator.comparing(OrderItem::getBookId)).toList();
        for (OrderItem line : sortedLines) {
            Book book = inventory.lockBooks(List.of(line.getBookId())).get(line.getBookId());
            int room = Math.min(book.availableStock(), props.maxCartQuantity());
            if (room < 1) {
                skipped.add(line.getTitle());
                continue;
            }
            CartItem item = cart.findByCustomerIdAndBookId(current.getId(), book.getId()).orElse(null);
            int currentQty = item == null ? 0 : item.getQuantity();
            int desired = Math.min(currentQty + line.getQuantity(), room);
            if (desired <= currentQty) {
                skipped.add(line.getTitle());
                continue;
            }
            if (item == null) {
                item = new CartItem();
                item.setCustomer(customers.getReferenceById(current.getId()));
                item.setBook(book);
                item.setAddedAt(Instant.now(clock));
            }
            item.setQuantity(desired);
            cart.save(item);
            added++;
        }
        CartView view = cartService.view(current);
        return new BuyAgainView(added, List.copyOf(skipped), view);
    }

    public void expireDueOrders() {
        List<UUID> ids = orders.findByStatusAndExpiresAtBefore(OrderStatus.PENDING_PAYMENT, Instant.now(clock))
                .stream().map(Order::getId).toList();
        for (UUID id : ids) {
            try {
                tx.executeWithoutResult(status -> {
                    Order order = orders.findByIdForUpdate(id).orElse(null);
                    if (order == null || order.getStatus() != OrderStatus.PENDING_PAYMENT) return;
                    if (order.getExpiresAt().isAfter(Instant.now(clock))) return;
                    release(order, OrderStatus.EXPIRED, "The payment reservation expired.");
                    log.info("order {} expired and released", order.getOrderNumber());
                });
            } catch (RuntimeException ex) {
                log.error("could not expire order {}", id, ex);
            }
        }
    }

    public void expireLocked(Order order, String reason) {
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) return;
        release(order, OrderStatus.EXPIRED, reason);
    }

    private void release(Order order, OrderStatus target, String reason) {
        if (order.getGiftPointsUsed() > 0) {
            Customer customer = customers.findByIdForUpdate(order.getCustomerId()).orElseThrow();
            customer.setGiftPointsReserved(Math.max(0, customer.getGiftPointsReserved() - order.getGiftPointsUsed()));
            customers.save(customer);
        }
        List<Long> ids = order.getItems().stream().map(OrderItem::getBookId).toList();
        Map<Long, Book> locked = inventory.lockBooks(ids);
        for (OrderItem line : order.getItems()) {
            inventory.releaseReservation(locked.get(line.getBookId()), line.getQuantity(), order.getId(), LedgerReason.RELEASE);
        }
        OrderStatus from = order.getStatus();
        order.setStatus(target);
        order.setUpdatedAt(Instant.now(clock));
        event(order, from, target, reason, Instant.now(clock));
        orders.save(order);
    }

    public OrderView view(Order order) {
        AddressView address = new AddressView(order.getShipFirstName(), order.getShipLastName(), order.getShipAddress1(),
                order.getShipAddress2(), order.getShipCity(), order.getShipRegion(), order.getShipPostalCode(),
                order.getShipCountry(), order.getShipPhone());
        List<OrderLineView> lines = order.getItems().stream()
                .map(i -> new OrderLineView(i.getBookId(), i.getBookSlug(), i.getTitle(), i.getAuthorName(), i.getFormat(),
                        i.getUnitPriceCents(), i.getQuantity(), i.getUnitPriceCents() * i.getQuantity(),
                        i.getCoverBg(), i.getCoverFg(), i.getCoverAccent()))
                .toList();
        return new OrderView(order.getId(), order.getOrderNumber(), order.getStatus().name(), order.getCreatedAt(),
                order.getExpiresAt(), order.getPaidAt(), order.getSubtotalCents(), order.getCouponCode(),
                order.getCouponDiscountCents(), order.getPointsDiscountCents(), order.getTaxCents(),
                order.getDeliveryCents(), order.getTotalCents(), order.getGiftPointsUsed(), order.getEmail(),
                address, lines, order.getPaymentMethod(), order.getPaymentReference(),
                order.getStatus() == OrderStatus.PENDING_PAYMENT,
                order.getStatus() == OrderStatus.PENDING_PAYMENT);
    }

    private static List<PricingService.Line> lines(List<CartItem> items) {
        return items.stream().map(ci -> new PricingService.Line(ci.getBook().getPriceCents(), ci.getQuantity())).toList();
    }

    private String nextNumber() {
        for (int i = 0; i < 5; i++) {
            String candidate = "BW-" + DAY.format(Instant.now(clock)) + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase(Locale.ROOT);
            if (!orders.existsByOrderNumber(candidate)) return candidate;
        }
        throw new IllegalStateException("Could not allocate an order number");
    }

    private static void event(Order order, OrderStatus from, OrderStatus to, String reason, Instant at) {
        OrderEvent e = new OrderEvent();
        e.setFromStatus(from == null ? null : from.name());
        e.setToStatus(to.name());
        e.setReason(reason);
        e.setCreatedAt(at);
        order.addEvent(e);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static void require(Customer customer) {
        if (customer == null) throw ApiException.unauthorized("Start a session first.");
        if (customer.isGuest()) throw ApiException.forbidden("Create an account to use order history.");
    }
}
