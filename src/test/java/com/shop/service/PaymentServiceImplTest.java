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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.shop.TestData.order;
import static com.shop.TestData.product;
import static com.shop.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    private static final long USER = 7L;
    private static final long ORDER = 100L;

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private PaymentGateway paymentGateway;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    private final PaymentRequest request = new PaymentRequest("4242424242424242", "Alice Doe", 12, 2035, "123");

    private Order pendingOrder() {
        Order order = order(ORDER, user(USER));
        order.addItem(product(1L, "A", "10.00", 9), 3); // total 30.00
        return order;
    }

    @Test
    @DisplayName("approved payment records the attempt and marks the order PAID")
    void approved() {
        Order order = pendingOrder();
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));
        when(paymentGateway.charge(request, order.getTotalAmount()))
                .thenReturn(PaymentGateway.GatewayResult.approved("ref-1"));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.pay(USER, ORDER, request);

        assertThat(response.status()).isEqualTo(PaymentStatus.APPROVED);
        assertThat(response.amount()).isEqualByComparingTo("30.00");
        assertThat(response.cardLast4()).isEqualTo("4242");
        assertThat(response.transactionRef()).isEqualTo("ref-1");
        assertThat(response.failureReason()).isNull();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
    }

    @Test
    @DisplayName("declined payment is stored but the order stays payable")
    void declined() {
        Order order = pendingOrder();
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));
        when(paymentGateway.charge(request, order.getTotalAmount()))
                .thenReturn(PaymentGateway.GatewayResult.declined("ref-2", "Insufficient funds (simulated)"));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentResponse response = paymentService.pay(USER, ORDER, request);

        assertThat(response.status()).isEqualTo(PaymentStatus.DECLINED);
        assertThat(response.failureReason()).contains("Insufficient funds");
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    @DisplayName("only the last four digits of the card are persisted")
    void storesOnlyLast4() {
        Order order = pendingOrder();
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));
        when(paymentGateway.charge(any(), any(BigDecimal.class)))
                .thenReturn(PaymentGateway.GatewayResult.approved("ref"));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        paymentService.pay(USER, ORDER, request);

        ArgumentCaptor<Payment> captor = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(captor.capture());
        assertThat(captor.getValue().getCardLast4()).isEqualTo("4242").hasSize(4);
    }

    @Test
    @DisplayName("an order that is already paid cannot be paid again")
    void alreadyPaid() {
        Order order = pendingOrder();
        order.markPaid();
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> paymentService.pay(USER, ORDER, request))
                .isInstanceOf(InvalidOrderStateException.class);
        verifyNoInteractions(paymentGateway);
        verify(paymentRepository, never()).save(any());
    }

    @Test
    @DisplayName("a cancelled order cannot be paid")
    void cancelledOrder() {
        Order order = pendingOrder();
        order.cancel();
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> paymentService.pay(USER, ORDER, request))
                .isInstanceOf(InvalidOrderStateException.class);
        verifyNoInteractions(paymentGateway);
    }

    @Test
    @DisplayName("paying someone else's order looks like not found and never charges")
    void otherUsersOrder() {
        Order order = order(ORDER, user(99L));
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> paymentService.pay(USER, ORDER, request))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(paymentGateway, paymentRepository);
    }

    @Test
    @DisplayName("paying an unknown order fails")
    void unknownOrder() {
        when(orderRepository.findByIdForUpdate(ORDER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.pay(USER, ORDER, request))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("getPayments lists attempts of an owned order")
    void getPayments() {
        Order order = pendingOrder();
        Payment payment = new Payment(ORDER, new BigDecimal("30.00"), PaymentStatus.DECLINED,
                "0002", "ref", "Insufficient funds (simulated)");
        when(orderRepository.findByIdAndUserId(ORDER, USER)).thenReturn(Optional.of(order));
        when(paymentRepository.findByOrderIdOrderByIdAsc(ORDER)).thenReturn(List.of(payment));

        List<PaymentResponse> result = paymentService.getPayments(USER, ORDER);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).status()).isEqualTo(PaymentStatus.DECLINED);
    }

    @Test
    @DisplayName("getPayments of someone else's order is not found")
    void getPaymentsNotOwned() {
        when(orderRepository.findByIdAndUserId(ORDER, USER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> paymentService.getPayments(USER, ORDER))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(paymentRepository);
    }
}
