package com.bookworm.customer;

import com.bookworm.config.WebConfig;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 3)
public class SessionAuthFilter extends OncePerRequestFilter {
    private final AuthService auth;

    public SessionAuthFilter(AuthService auth) {
        this.auth = auth;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String token = SessionCookie.read(request);
        if (token != null) {
            auth.resolve(token).ifPresent(customer -> {
                request.setAttribute(WebConfig.CUSTOMER_ATTR, customer);
                request.setAttribute(WebConfig.TOKEN_ATTR, token);
            });
        }
        chain.doFilter(request, response);
    }
}
