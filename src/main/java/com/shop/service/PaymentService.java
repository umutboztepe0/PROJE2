package com.shop.service;

import com.shop.dto.PaymentRequest;
import com.shop.dto.PaymentResponse;

import java.util.List;

public interface PaymentService {

    /**
     * Charges the order's total. A declined card is a normal outcome (status DECLINED, order stays
     * payable); an order that is not awaiting payment raises a conflict.
     */
    PaymentResponse pay(Long userId, Long orderId, PaymentRequest request);

    List<PaymentResponse> getPayments(Long userId, Long orderId);
}
