package com.shop.service;

import com.shop.dto.PaymentRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.YearMonth;
import java.util.UUID;

/**
 * Deterministic fake card processor, no network involved.
 * Rules, in order:
 * <ol>
 *   <li>number fails the Luhn check -> declined</li>
 *   <li>card expired (before the current month) -> declined</li>
 *   <li>number ends with 0002 -> declined (insufficient funds), e.g. 4000000000000002</li>
 *   <li>amount above 100000.00 -> declined (limit)</li>
 *   <li>otherwise approved, e.g. 4242424242424242</li>
 * </ol>
 */
@Component
public class SimulatedPaymentGateway implements PaymentGateway {

    static final BigDecimal LIMIT = new BigDecimal("100000.00");

    private final Clock clock;

    public SimulatedPaymentGateway(Clock clock) {
        this.clock = clock;
    }

    @Override
    public GatewayResult charge(PaymentRequest request, BigDecimal amount) {
        String reference = UUID.randomUUID().toString();

        if (!passesLuhn(request.cardNumber())) {
            return GatewayResult.declined(reference, "Invalid card number");
        }
        YearMonth expiry = YearMonth.of(request.expiryYear(), request.expiryMonth());
        if (expiry.isBefore(YearMonth.now(clock))) {
            return GatewayResult.declined(reference, "Card expired");
        }
        if (request.cardNumber().endsWith("0002")) {
            return GatewayResult.declined(reference, "Insufficient funds (simulated)");
        }
        if (amount.compareTo(LIMIT) > 0) {
            return GatewayResult.declined(reference, "Amount exceeds the simulated limit");
        }
        return GatewayResult.approved(reference);
    }

    static boolean passesLuhn(String number) {
        int sum = 0;
        boolean doubleIt = false;
        for (int i = number.length() - 1; i >= 0; i--) {
            char c = number.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
            int digit = c - '0';
            if (doubleIt) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            doubleIt = !doubleIt;
        }
        return sum % 10 == 0;
    }
}
