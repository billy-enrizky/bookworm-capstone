package com.bookworm.customer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class AuthDtos {
    private AuthDtos() {}

    public record LoginRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {}

    public record RegisterRequest(
            @NotBlank @Size(min = 2, max = 120) String displayName,
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).+$", message = "Use at least one letter and one digit.")
            String password) {}

    public record CustomerView(UUID id, String displayName, String email, boolean guest,
                               int giftPoints, int availablePoints, long walletCents) {}

    public record SessionView(CustomerView customer, int cartCount, int wishlistCount) {}
}
