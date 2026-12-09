package com.bookworm.config;

import com.bookworm.common.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * SameSite=Lax protects the session cookie from cross-site POSTs. This filter adds a second
 * check for state-changing API calls: an Origin header, when present, must match the host or
 * the configured allow list.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class OriginGuardFilter extends OncePerRequestFilter {
    private final Set<String> allowed;

    public OriginGuardFilter(ShopProperties properties) {
        this.allowed = Arrays.stream(properties.allowedOrigins().split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String method = request.getMethod();
        boolean mutating = !(method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS"));
        if (mutating && request.getRequestURI().startsWith("/api/")) {
            String origin = request.getHeader("Origin");
            if (origin != null) {
                String hostOrigin = request.getScheme() + "://" + request.getHeader("Host");
                boolean ok = origin.equals(hostOrigin) || allowed.contains(origin);
                if (!ok) {
                    response.setStatus(HttpStatus.FORBIDDEN.value());
                    response.setContentType("application/problem+json");
                    response.getWriter().write("{\"status\":403,\"code\":\"ORIGIN_REJECTED\",\"detail\":\"The request origin is not allowed.\"}");
                    return;
                }
            }
        }
        chain.doFilter(request, response);
    }
}
