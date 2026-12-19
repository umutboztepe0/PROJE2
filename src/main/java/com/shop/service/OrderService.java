package com.shop.service;

import com.shop.dto.OrderResponse;
import com.shop.dto.PageResponse;
import com.shop.entity.OrderStatus;
import org.springframework.data.domain.Pageable;

public interface OrderService {

    /** Turns the user's cart into an order, reserving stock atomically. */
    OrderResponse checkout(Long userId);

    PageResponse<OrderResponse> getMyOrders(Long userId, Pageable pageable);

    OrderResponse getMyOrder(Long userId, Long orderId);

    /** Cancels an unpaid order and returns its stock. */
    OrderResponse cancel(Long userId, Long orderId);

    // ---- admin ----

    PageResponse<OrderResponse> getAllOrders(OrderStatus status, Pageable pageable);

    OrderResponse getOrder(Long orderId);

    /** Allowed targets: SHIPPED (from PAID) and DELIVERED (from SHIPPED). */
    OrderResponse updateStatus(Long orderId, OrderStatus target);
}
