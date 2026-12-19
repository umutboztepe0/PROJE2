package com.shop.dto;

import com.shop.entity.Payment;
import com.shop.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record PaymentResponse(
        Long id,
        Long orderId,
        BigDecimal amount,
        PaymentStatus status,
        String cardLast4,
        String transactionRef,
        String failureReason,
        Instant createdAt
) {
    public static PaymentResponse from(Payment payment) {
        return new PaymentResponse(
                payment.getId(),
                payment.getOrderId(),
                payment.getAmount(),
                payment.getStatus(),
                payment.getCardLast4(),
                payment.getTransactionRef(),
                payment.getFailureReason(),
                payment.getCreatedAt());
    }
}
