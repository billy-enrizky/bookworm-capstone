package com.bookworm;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SessionApiTest extends IntegrationTest {

    @Test
    void createsAGuestSessionAndUpgradesItToAnAccount() throws Exception {
        MvcResult guestResult = mvc.perform(post("/api/session"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.guest").value(true))
                .andExpect(jsonPath("$.cartCount").value(0))
                .andReturn();
        Cookie guest = cookie(guestResult);

        mvc.perform(get("/api/session").cookie(guest))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.guest").value(true));

        String email = "new-" + UUID.randomUUID() + "@bookworm.test";
        mvc.perform(post("/api/session/register").cookie(guest)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"New Reader\",\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.guest").value(false))
                .andExpect(jsonPath("$.customer.email").value(email))
                .andExpect(header().string("Set-Cookie", containsString("BW_SESSION=")));
    }

    @Test
    void rejectsDuplicateEmailAndWrongPassword() throws Exception {
        String email = "duplicate-" + UUID.randomUUID() + "@bookworm.test";
        mvc.perform(post("/api/session/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"One\",\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/session/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Two\",\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_TAKEN"));

        mvc.perform(post("/api/session/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Wrong-" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
    }

    @Test
    void loginRotatesTheCookieAndLogoutClearsTheSession() throws Exception {
        String email = "rotate-" + UUID.randomUUID() + "@bookworm.test";
        MvcResult registered = mvc.perform(post("/api/session/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Rotate\",\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isCreated()).andReturn();
        Cookie first = cookie(registered);

        MvcResult loggedIn = mvc.perform(post("/api/session/login")
                        .cookie(first)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isOk()).andReturn();
        Cookie second = cookie(loggedIn);
        org.assertj.core.api.Assertions.assertThat(second.getValue()).isNotEqualTo(first.getValue());

        mvc.perform(get("/api/session").cookie(first)).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/session").cookie(second)).andExpect(status().isNoContent());
        mvc.perform(get("/api/session").cookie(second)).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsACrossSiteOriginAndSetsSecurityHeaders() throws Exception {
        String email = "origin-" + UUID.randomUUID() + "@bookworm.test";
        mvc.perform(post("/api/session/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Origin Test\",\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/session/login")
                        .header("Origin", "https://evil.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + TEST_PASSWORD + "\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/")).andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("default-src 'self'")))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    private static Cookie cookie(MvcResult result) {
        String header = result.getResponse().getHeader("Set-Cookie");
        if (header == null) throw new IllegalStateException("No Set-Cookie header");
        String pair = header.substring(0, header.indexOf(';'));
        return new Cookie("BW_SESSION", pair.substring(pair.indexOf('=') + 1));
    }
}
