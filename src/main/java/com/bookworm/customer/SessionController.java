package com.bookworm.customer;

import com.bookworm.common.ApiException;
import com.bookworm.config.ShopProperties;
import com.bookworm.config.WebConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import static com.bookworm.customer.AuthDtos.*;

@RestController
@RequestMapping("/api/session")
public class SessionController {
    private final AuthService auth;
    private final ShopProperties props;

    public SessionController(AuthService auth, ShopProperties props) {
        this.auth = auth;
        this.props = props;
    }

    @GetMapping
    public SessionView current(@AuthCustomer Customer customer) {
        if (customer == null) throw ApiException.unauthorized("There is no active session.");
        return auth.view(customer);
    }

    @PostMapping
    public ResponseEntity<SessionView> create(@AuthCustomer Customer customer, HttpServletRequest request,
                                              HttpServletResponse response) {
        if (customer != null) {
            return ResponseEntity.ok(auth.view(customer));
        }
        AuthService.AuthResult result = auth.createGuest();
        SessionCookie.write(response, result.token(), props.sessionDays(), request.isSecure());
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.view(result.customer()));
    }

    @PostMapping("/register")
    public ResponseEntity<SessionView> register(@AuthCustomer Customer customer,
                                                @RequestAttribute(name = WebConfig.TOKEN_ATTR, required = false) String token,
                                                @Valid @RequestBody RegisterRequest body,
                                                HttpServletRequest request, HttpServletResponse response) {
        AuthService.AuthResult result = auth.register(customer, token, body);
        SessionCookie.write(response, result.token(), props.sessionDays(), request.isSecure());
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.view(result.customer()));
    }

    @PostMapping("/login")
    public SessionView login(@AuthCustomer Customer customer,
                             @RequestAttribute(name = WebConfig.TOKEN_ATTR, required = false) String token,
                             @Valid @RequestBody LoginRequest body,
                             HttpServletRequest request, HttpServletResponse response) {
        AuthService.AuthResult result = auth.login(customer, token, body);
        SessionCookie.write(response, result.token(), props.sessionDays(), request.isSecure());
        return auth.view(result.customer());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestAttribute(name = WebConfig.TOKEN_ATTR, required = false) String token,
                       HttpServletRequest request, HttpServletResponse response) {
        auth.logout(token);
        SessionCookie.clear(response, request.isSecure());
    }
}
