package com.bookworm.payment;

import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

@Component
public class SimulatedGateway {
    public record GatewayResult(boolean success, String reference, String failureCode, String message) {}

    private static final String DECLINE_CARD = "4000000000000002";
    private final Clock clock;

    public SimulatedGateway(Clock clock) {
        this.clock = clock;
    }

    public GatewayResult chargeCard(String number, String name, String expiry, String cvv) {
        String digits = number == null ? "" : number.replaceAll("[\\s-]", "");
        if (!digits.matches("\\d{16}") || !luhn(digits)) {
            return new GatewayResult(false, null, "INVALID_CARD", "Enter a valid 16 digit card number.");
        }
        if (name == null || name.trim().length() < 2) {
            return new GatewayResult(false, null, "INVALID_NAME", "Enter the name printed on the card.");
        }
        if (cvv == null || !cvv.matches("\\d{3,4}")) {
            return new GatewayResult(false, null, "INVALID_CVV", "Enter a 3 or 4 digit security code.");
        }
        if (!validExpiry(expiry)) {
            return new GatewayResult(false, null, "INVALID_EXPIRY", "Enter an expiry date in MM/YY format that is in the future.");
        }
        if (digits.equals(DECLINE_CARD)) {
            return new GatewayResult(false, null, "CARD_DECLINED", "The bank declined this card. Try another card.");
        }
        return new GatewayResult(true, "SIM-C-" + ref(), null, "Card authorized.");
    }

    public GatewayResult chargeUpi(String upiId) {
        if (upiId == null || !upiId.trim().toLowerCase(Locale.ROOT).matches("[a-z0-9._-]{2,}@[a-z]{2,}")) {
            return new GatewayResult(false, null, "INVALID_UPI", "Enter a UPI id in the form name@bank.");
        }
        if (upiId.trim().equalsIgnoreCase("fail@upi")) {
            return new GatewayResult(false, null, "UPI_DECLINED", "The UPI request was declined.");
        }
        return new GatewayResult(true, "SIM-U-" + ref(), null, "UPI request approved.");
    }

    public void refund(String reference) {
        // The simulation has no external ledger. The reference is kept on the payment for reconciliation.
    }

    private boolean validExpiry(String expiry) {
        if (expiry == null || !expiry.matches("(0[1-9]|1[0-2])/\\d{2}")) return false;
        try {
            YearMonth month = YearMonth.parse(expiry, DateTimeFormatter.ofPattern("MM/yy"));
            return !month.isBefore(YearMonth.now(clock));
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean luhn(String digits) {
        int sum = 0;
        boolean doubleDigit = false;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubleDigit) {
                d *= 2;
                if (d > 9) d -= 9;
            }
            sum += d;
            doubleDigit = !doubleDigit;
        }
        return sum % 10 == 0;
    }

    private static String ref() {
        return UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }
}
