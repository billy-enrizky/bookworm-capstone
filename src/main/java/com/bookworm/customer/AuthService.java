package com.bookworm.customer;

import com.bookworm.cart.CartRepository;
import com.bookworm.cart.CartService;
import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.wishlist.WishlistRepository;
import com.bookworm.wishlist.WishlistService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static com.bookworm.customer.AuthDtos.*;

@Service
public class AuthService {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private final CustomerRepository customers;
    private final SessionRepository sessions;
    private final PasswordEncoder encoder;
    private final CartRepository carts;
    private final CartService cartService;
    private final WishlistRepository wishlist;
    private final WishlistService wishlistService;
    private final ShopProperties props;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public AuthService(CustomerRepository customers, SessionRepository sessions, PasswordEncoder encoder,
                       CartRepository carts, CartService cartService, WishlistRepository wishlist,
                       WishlistService wishlistService, ShopProperties props, Clock clock) {
        this.customers = customers;
        this.sessions = sessions;
        this.encoder = encoder;
        this.carts = carts;
        this.cartService = cartService;
        this.wishlist = wishlist;
        this.wishlistService = wishlistService;
        this.props = props;
        this.clock = clock;
    }

    public record AuthResult(Customer customer, String token) {}

    @Transactional(readOnly = true)
    public Optional<Customer> resolve(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return sessions.findByTokenHashAndExpiresAtAfter(hash(token), Instant.now(clock))
                .flatMap(s -> customers.findById(s.getCustomerId()));
    }

    @Transactional
    public AuthResult createGuest() {
        UUID id = UUID.randomUUID();
        Customer customer = new Customer();
        customer.setId(id);
        customer.setEmail("guest-" + id + "@guest.bookworm.local");
        customer.setDisplayName("Guest reader");
        customer.setGuest(true);
        customer.setCreatedAt(Instant.now(clock));
        customers.save(customer);
        return new AuthResult(customer, newSession(customer));
    }

    @Transactional
    public AuthResult register(Customer current, String currentToken, RegisterRequest request) {
        String email = request.email().trim().toLowerCase();
        customers.findByEmailIgnoreCase(email).ifPresent(existing -> {
            if (current == null || !existing.getId().equals(current.getId())) {
                throw ApiException.conflict("EMAIL_TAKEN", "An account with that email already exists.");
            }
        });
        Customer customer;
        if (current != null && current.isGuest()) {
            customer = customers.findByIdForUpdate(current.getId())
                    .orElseThrow(() -> ApiException.unauthorized("The session has expired. Start a new session."));
            customer.setEmail(email);
            customer.setDisplayName(request.displayName().trim());
            customer.setPasswordHash(encoder.encode(request.password()));
            customer.setGuest(false);
        } else if (current == null) {
            customer = new Customer();
            customer.setId(UUID.randomUUID());
            customer.setEmail(email);
            customer.setDisplayName(request.displayName().trim());
            customer.setPasswordHash(encoder.encode(request.password()));
            customer.setGuest(false);
            customer.setCreatedAt(Instant.now(clock));
        } else {
            throw ApiException.conflict("ALREADY_REGISTERED", "This session already belongs to an account.");
        }
        customers.save(customer);
        sessions.deleteByCustomerId(customer.getId());
        return new AuthResult(customer, newSession(customer));
    }

    @Transactional
    public AuthResult login(Customer current, String currentToken, LoginRequest request) {
        String email = request.email().trim().toLowerCase();
        Customer user = customers.findByEmailIgnoreCase(email)
                .filter(c -> !c.isGuest() && c.getPasswordHash() != null)
                .filter(c -> encoder.matches(request.password(), c.getPasswordHash()))
                .orElseThrow(() -> new ApiException(org.springframework.http.HttpStatus.UNAUTHORIZED,
                        "INVALID_CREDENTIALS", "The email or password is incorrect."));
        if (current != null && current.isGuest() && !current.getId().equals(user.getId())) {
            cartService.mergeGuest(current.getId(), user.getId());
            wishlistService.mergeGuest(current.getId(), user.getId());
            sessions.deleteByCustomerId(current.getId());
            customers.deleteById(current.getId());
            customers.flush();
        }
        if (currentToken != null) {
            sessions.findById(hash(currentToken)).ifPresent(s -> {
                if (!s.getCustomerId().equals(user.getId())) sessions.delete(s);
            });
        }
        sessions.deleteByCustomerId(user.getId());
        return new AuthResult(user, newSession(user));
    }

    @Transactional
    public void logout(String token) {
        if (token != null) sessions.findById(hash(token)).ifPresent(sessions::delete);
    }

    @Transactional(readOnly = true)
    public SessionView view(Customer customer) {
        return new SessionView(
                new CustomerView(customer.getId(), customer.getDisplayName(), customer.getEmail(), customer.isGuest(),
                        customer.getGiftPoints(), customer.availablePoints(), customer.getWalletCents()),
                carts.sumQuantity(customer.getId()),
                wishlist.countByCustomerId(customer.getId()));
    }

    private String newSession(Customer customer) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        CustomerSession session = new CustomerSession();
        session.setTokenHash(hash(token));
        session.setCustomerId(customer.getId());
        Instant now = Instant.now(clock);
        session.setCreatedAt(now);
        session.setLastSeenAt(now);
        session.setExpiresAt(now.plus(props.sessionDays(), ChronoUnit.DAYS));
        sessions.save(session);
        return token;
    }

    public static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void cleanSessions() {
        int removed = sessions.deleteExpired(Instant.now(clock));
        if (removed > 0) log.info("removed {} expired sessions", removed);
    }
}
