package com.shop.service;

import com.shop.dto.OrderResponse;
import com.shop.entity.Order;
import com.shop.entity.OrderStatus;
import com.shop.entity.Product;
import com.shop.entity.User;
import com.shop.exception.BadRequestException;
import com.shop.exception.ConflictException;
import com.shop.exception.InsufficientStockException;
import com.shop.exception.InvalidOrderStateException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.CartRepository;
import com.shop.repository.OrderRepository;
import com.shop.repository.ProductRepository;
import com.shop.repository.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.shop.TestData.order;
import static com.shop.TestData.product;
import static com.shop.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceImplTest {

    private static final long USER = 7L;

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CartRepository cartRepository;
    @Mock
    private ProductCacheEvictor cacheEvictor;

    @InjectMocks
    private OrderServiceImpl orderService;

    // ---------- checkout ----------

    @Test
    @DisplayName("checkout locks products, decrements stock, totals exactly, then clears the cart")
    void checkoutSuccess() {
        Product a = product(1L, "A", "10.00", 5);
        Product b = product(2L, "B", "5.50", 1);
        User user = user(USER);
        when(cartRepository.getItems(USER)).thenReturn(Map.of(2L, 1, 1L, 2));
        when(productRepository.findAllByIdForUpdate(List.of(1L, 2L))).thenReturn(List.of(a, b));
        when(userRepository.getReferenceById(USER)).thenReturn(user);
        when(orderRepository.save(any(Order.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.checkout(USER);

        assertThat(response.status()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(response.totalAmount()).isEqualByComparingTo("25.50");
        assertThat(response.items()).hasSize(2);
        assertThat(a.getStockQuantity()).isEqualTo(3);
        assertThat(b.getStockQuantity()).isZero();
        verify(cartRepository).clear(USER);
        verify(cacheEvictor).evict(List.of(1L, 2L));
    }

    @Test
    @DisplayName("checkout with an empty cart is a bad request")
    void checkoutEmptyCart() {
        when(cartRepository.getItems(USER)).thenReturn(Map.of());

        assertThatThrownBy(() -> orderService.checkout(USER)).isInstanceOf(BadRequestException.class);
        verifyNoInteractions(productRepository, orderRepository);
    }

    @Test
    @DisplayName("checkout fails when a cart product no longer exists")
    void checkoutMissingProduct() {
        when(cartRepository.getItems(USER)).thenReturn(Map.of(1L, 1, 2L, 1));
        when(productRepository.findAllByIdForUpdate(List.of(1L, 2L)))
                .thenReturn(List.of(product(1L, "A", "10.00", 5)));

        assertThatThrownBy(() -> orderService.checkout(USER)).isInstanceOf(ConflictException.class);
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).clear(anyLong());
    }

    @Test
    @DisplayName("checkout fails for an inactive product")
    void checkoutInactiveProduct() {
        Product gone = product(1L, "Gone", "10.00", 5);
        gone.deactivate();
        when(cartRepository.getItems(USER)).thenReturn(Map.of(1L, 1));
        when(productRepository.findAllByIdForUpdate(List.of(1L))).thenReturn(List.of(gone));
        when(userRepository.getReferenceById(USER)).thenReturn(user(USER));

        assertThatThrownBy(() -> orderService.checkout(USER)).isInstanceOf(ConflictException.class);
        verify(orderRepository, never()).save(any());
    }

    @Test
    @DisplayName("checkout fails on insufficient stock and keeps the cart")
    void checkoutInsufficientStock() {
        Product a = product(1L, "A", "10.00", 1);
        when(cartRepository.getItems(USER)).thenReturn(Map.of(1L, 2));
        when(productRepository.findAllByIdForUpdate(List.of(1L))).thenReturn(List.of(a));
        when(userRepository.getReferenceById(USER)).thenReturn(user(USER));

        assertThatThrownBy(() -> orderService.checkout(USER)).isInstanceOf(InsufficientStockException.class);
        assertThat(a.getStockQuantity()).isEqualTo(1);
        verify(orderRepository, never()).save(any());
        verify(cartRepository, never()).clear(anyLong());
    }

    // ---------- reads ----------

    @Test
    @DisplayName("getMyOrder hides orders of other users as not found")
    void getMyOrderNotFound() {
        when(orderRepository.findByIdAndUserId(5L, USER)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.getMyOrder(USER, 5L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("getMyOrder returns the order with its lines")
    void getMyOrder() {
        Order order = order(5L, user(USER));
        order.addItem(product(1L, "A", "10.00", 5), 2);
        when(orderRepository.findByIdAndUserId(5L, USER)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.getMyOrder(USER, 5L);

        assertThat(response.id()).isEqualTo(5L);
        assertThat(response.totalAmount()).isEqualByComparingTo("20.00");
        assertThat(response.items()).hasSize(1);
    }

    @Test
    @DisplayName("getMyOrders pages the caller's orders")
    void getMyOrders() {
        Pageable pageable = PageRequest.of(0, 10);
        Order order = order(5L, user(USER));
        when(orderRepository.findByUserId(USER, pageable)).thenReturn(new PageImpl<>(List.of(order), pageable, 1));

        var page = orderService.getMyOrders(USER, pageable);

        assertThat(page.content()).hasSize(1);
        assertThat(page.totalElements()).isEqualTo(1);
    }

    // ---------- cancel ----------

    @Test
    @DisplayName("cancel returns the reserved stock and marks the order CANCELLED")
    void cancelSuccess() {
        Product a = product(1L, "A", "10.00", 3);
        Order order = order(100L, user(USER));
        order.addItem(a, 2);
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));
        when(productRepository.findAllByIdForUpdate(List.of(1L))).thenReturn(List.of(a));

        OrderResponse response = orderService.cancel(USER, 100L);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(a.getStockQuantity()).isEqualTo(5);
        verify(cacheEvictor).evict(List.of(1L));
    }

    @Test
    @DisplayName("cancel of someone else's order looks like not found and changes nothing")
    void cancelOtherUsersOrder() {
        Order order = order(100L, user(99L));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(USER, 100L)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("a paid order cannot be cancelled and no stock is returned")
    void cancelPaidOrder() {
        Order order = order(100L, user(USER));
        order.addItem(product(1L, "A", "10.00", 3), 2);
        order.markPaid();
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancel(USER, 100L)).isInstanceOf(InvalidOrderStateException.class);
        verifyNoInteractions(productRepository);
        verify(cacheEvictor, never()).evict(anyCollection());
    }

    // ---------- admin ----------

    @Test
    @DisplayName("admin can ship a paid order and then deliver it")
    void adminStatusFlow() {
        Order order = order(100L, user(USER));
        order.markPaid();
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThat(orderService.updateStatus(100L, OrderStatus.SHIPPED).status()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(orderService.updateStatus(100L, OrderStatus.DELIVERED).status()).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    @DisplayName("admin cannot ship an unpaid order")
    void adminShipUnpaid() {
        Order order = order(100L, user(USER));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(100L, OrderStatus.SHIPPED))
                .isInstanceOf(InvalidOrderStateException.class);
    }

    @Test
    @DisplayName("admin can only target SHIPPED or DELIVERED")
    void adminInvalidTarget() {
        Order order = order(100L, user(USER));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(100L, OrderStatus.CANCELLED))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> orderService.updateStatus(100L, OrderStatus.PAID))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    @DisplayName("admin update of an unknown order fails")
    void adminUnknownOrder() {
        when(orderRepository.findByIdForUpdate(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> orderService.updateStatus(1L, OrderStatus.SHIPPED))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("admin listing filters by status only when one is given")
    void adminListing() {
        Pageable pageable = PageRequest.of(0, 10);
        when(orderRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(), pageable, 0));
        when(orderRepository.findByStatus(OrderStatus.PAID, pageable)).thenReturn(new PageImpl<>(List.of(), pageable, 0));

        orderService.getAllOrders(null, pageable);
        orderService.getAllOrders(OrderStatus.PAID, pageable);

        verify(orderRepository).findAll(pageable);
        verify(orderRepository).findByStatus(OrderStatus.PAID, pageable);
    }
}
