package com.shop.service;

import com.shop.dto.PaymentRequest;

import java.math.BigDecimal;

/** Port to a payment provider. The only implementation here is a simulator. */
public interface PaymentGateway {

    GatewayResult charge(PaymentRequest request, BigDecimal amount);

    record GatewayResult(boolean approved, String reference, String failureReason) {

        public static GatewayResult approved(String reference) {
            return new GatewayResult(true, reference, null);
        }

        public static GatewayResult declined(String reference, String reason) {
            return new GatewayResult(false, reference, reason);
        }
    }
}
