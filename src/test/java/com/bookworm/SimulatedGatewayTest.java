package com.bookworm;

import com.bookworm.payment.SimulatedGateway;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedGatewayTest {
    private final SimulatedGateway gateway = new SimulatedGateway(
            Clock.fixed(Instant.parse("2026-12-09T12:00:00Z"), ZoneOffset.UTC));

    @Test
    void validatesLuhn() {
        assertThat(SimulatedGateway.luhn("4242424242424242")).isTrue();
        assertThat(SimulatedGateway.luhn("4242424242424241")).isFalse();
    }

    @Test
    void acceptsAValidCard() {
        var result = gateway.chargeCard("4242 4242 4242 4242", "Avery Reader", "12/29", "123");
        assertThat(result.success()).isTrue();
        assertThat(result.reference()).startsWith("SIM-C-");
    }

    @Test
    void declinesTheDocumentedTestCard() {
        var result = gateway.chargeCard("4000 0000 0000 0002", "Avery Reader", "12/29", "123");
        assertThat(result.success()).isFalse();
        assertThat(result.failureCode()).isEqualTo("CARD_DECLINED");
    }

    @Test
    void rejectsAnExpiredCardAndBadCvv() {
        assertThat(gateway.chargeCard("4242424242424242", "Avery Reader", "01/20", "123").failureCode())
                .isEqualTo("INVALID_EXPIRY");
        assertThat(gateway.chargeCard("4242424242424242", "Avery Reader", "12/29", "1").failureCode())
                .isEqualTo("INVALID_CVV");
    }

    @Test
    void validatesUpiIds() {
        assertThat(gateway.chargeUpi("reader@upi").success()).isTrue();
        assertThat(gateway.chargeUpi("not-an-id").failureCode()).isEqualTo("INVALID_UPI");
        assertThat(gateway.chargeUpi("fail@upi").failureCode()).isEqualTo("UPI_DECLINED");
    }
}
