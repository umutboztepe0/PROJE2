package com.shop.service;

import com.shop.dto.PaymentRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SimulatedPaymentGatewayTest {

    // "Today" is December 2026
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-10T10:00:00Z"), ZoneOffset.UTC);
    private final SimulatedPaymentGateway gateway = new SimulatedPaymentGateway(clock);

    private static PaymentRequest card(String number, int month, int year) {
        return new PaymentRequest(number, "Alice Doe", month, year, "123");
    }

    @Test
    @DisplayName("test card 4242... is approved")
    void approved() {
        PaymentGateway.GatewayResult result =
                gateway.charge(card("4242424242424242", 12, 2035), new BigDecimal("50.00"));

        assertThat(result.approved()).isTrue();
        assertThat(result.failureReason()).isNull();
        assertThat(result.reference()).isNotBlank();
    }

    @Test
    @DisplayName("test card ending 0002 is declined for insufficient funds")
    void insufficientFunds() {
        PaymentGateway.GatewayResult result =
                gateway.charge(card("4000000000000002", 12, 2035), new BigDecimal("50.00"));

        assertThat(result.approved()).isFalse();
        assertThat(result.failureReason()).contains("Insufficient funds");
    }

    @Test
    @DisplayName("number failing the Luhn check is declined")
    void invalidLuhn() {
        PaymentGateway.GatewayResult result =
                gateway.charge(card("4242424242424241", 12, 2035), new BigDecimal("50.00"));

        assertThat(result.approved()).isFalse();
        assertThat(result.failureReason()).isEqualTo("Invalid card number");
    }

    @Test
    @DisplayName("card that expired last month is declined; one expiring this month is accepted")
    void expiry() {
        PaymentGateway.GatewayResult expired =
                gateway.charge(card("4242424242424242", 11, 2026), new BigDecimal("10.00"));
        PaymentGateway.GatewayResult lastValidMonth =
                gateway.charge(card("4242424242424242", 12, 2026), new BigDecimal("10.00"));

        assertThat(expired.approved()).isFalse();
        assertThat(expired.failureReason()).isEqualTo("Card expired");
        assertThat(lastValidMonth.approved()).isTrue();
    }

    @Test
    @DisplayName("amount above the simulated limit is declined, the limit itself is accepted")
    void limit() {
        PaymentGateway.GatewayResult tooMuch =
                gateway.charge(card("4242424242424242", 12, 2035), new BigDecimal("100000.01"));
        PaymentGateway.GatewayResult atLimit =
                gateway.charge(card("4242424242424242", 12, 2035), new BigDecimal("100000.00"));

        assertThat(tooMuch.approved()).isFalse();
        assertThat(atLimit.approved()).isTrue();
    }

    @Test
    @DisplayName("every attempt gets a unique transaction reference")
    void uniqueReferences() {
        String first = gateway.charge(card("4242424242424242", 12, 2035), BigDecimal.TEN).reference();
        String second = gateway.charge(card("4242424242424242", 12, 2035), BigDecimal.TEN).reference();

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    @DisplayName("Luhn helper accepts known-valid numbers and rejects bad input")
    void luhn() {
        assertThat(SimulatedPaymentGateway.passesLuhn("4242424242424242")).isTrue();
        assertThat(SimulatedPaymentGateway.passesLuhn("79927398713")).isTrue();
        assertThat(SimulatedPaymentGateway.passesLuhn("79927398710")).isFalse();
        assertThat(SimulatedPaymentGateway.passesLuhn("4242-4242")).isFalse();
    }

    @Test
    @DisplayName("PaymentRequest.toString never exposes the card number or CVV")
    void requestToStringIsMasked() {
        String text = card("4242424242424242", 12, 2035).toString();

        assertThat(text).doesNotContain("4242424242424242").doesNotContain("123");
    }
}
