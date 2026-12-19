package com.shop.service;

import com.shop.dto.PaymentRequest;
import com.shop.dto.PaymentResponse;
import com.shop.entity.Order;
import com.shop.entity.OrderStatus;
import com.shop.entity.Payment;
import com.shop.entity.PaymentStatus;
import com.shop.exception.InvalidOrderStateException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.OrderRepository;
import com.shop.repository.PaymentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class PaymentServiceImpl implements PaymentService {

    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentGateway paymentGateway;

    public PaymentServiceImpl(OrderRepository orderRepository,
                              PaymentRepository paymentRepository,
                              PaymentGateway paymentGateway) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
        this.paymentGateway = paymentGateway;
    }

    /**
     * The order row is locked for the duration of the call, so two simultaneous payment requests
     * for the same order are processed one after the other and the second one is rejected.
     * (A partial unique index on payments additionally enforces one APPROVED payment per order.)
     */
    @Override
    @Transactional
    public PaymentResponse pay(Long userId, Long orderId, PaymentRequest request) {
        Order order = orderRepository.findByIdForUpdate(orderId)
                .filter(o -> o.getUser().getId().equals(userId))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));

        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new InvalidOrderStateException("Order is not awaiting payment (current status: "
                    + order.getStatus() + ")");
        }

        PaymentGateway.GatewayResult result = paymentGateway.charge(request, order.getTotalAmount());

        String number = request.cardNumber();
        String last4 = number.substring(number.length() - 4);
        PaymentStatus status = result.approved() ? PaymentStatus.APPROVED : PaymentStatus.DECLINED;

        Payment payment = new Payment(order.getId(), order.getTotalAmount(), status,
                last4, result.reference(), result.failureReason());
        if (result.approved()) {
            order.markPaid();
        }
        return PaymentResponse.from(paymentRepository.save(payment));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(Long userId, Long orderId) {
        orderRepository.findByIdAndUserId(orderId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        return paymentRepository.findByOrderIdOrderByIdAsc(orderId).stream()
                .map(PaymentResponse::from)
                .toList();
    }
}
