package com.shop.controller;

import com.shop.config.SecurityConfig;
import com.shop.dto.OrderItemResponse;
import com.shop.dto.OrderResponse;
import com.shop.dto.PageResponse;
import com.shop.entity.OrderStatus;
import com.shop.entity.Role;
import com.shop.exception.BadRequestException;
import com.shop.exception.GlobalExceptionHandler;
import com.shop.exception.InvalidOrderStateException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.security.CustomUserDetailsService;
import com.shop.security.JwtService;
import com.shop.security.RestSecurityExceptionHandler;
import com.shop.service.OrderService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static com.shop.TestData.principal;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(OrderController.class)
@Import({SecurityConfig.class, RestSecurityExceptionHandler.class, GlobalExceptionHandler.class})
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private static OrderResponse sampleOrder(OrderStatus status) {
        return new OrderResponse(100L, status, new BigDecimal("20.00"), Instant.now(),
                List.of(new OrderItemResponse(5L, "Keyboard", new BigDecimal("10.00"), 2, new BigDecimal("20.00"))));
    }

    @Test
    @DisplayName("order endpoints require authentication")
    void anonymous() throws Exception {
        mockMvc.perform(post("/api/v1/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/orders")).andExpect(status().isUnauthorized());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("POST /orders performs checkout for the authenticated user (201)")
    void checkout() throws Exception {
        when(orderService.checkout(7L)).thenReturn(sampleOrder(OrderStatus.PENDING_PAYMENT));

        mockMvc.perform(post("/api/v1/orders").with(user(principal(7L, Role.USER))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(100))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(20.0))
                .andExpect(jsonPath("$.items[0].lineTotal").value(20.0));
    }

    @Test
    @DisplayName("checkout with an empty cart is 400")
    void checkoutEmptyCart() throws Exception {
        when(orderService.checkout(7L)).thenThrow(new BadRequestException("Cart is empty"));

        mockMvc.perform(post("/api/v1/orders").with(user(principal(7L, Role.USER))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cart is empty"));
    }

    @Test
    @DisplayName("GET /orders pages the caller's orders")
    void listOrders() throws Exception {
        when(orderService.getMyOrders(eq(7L), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(sampleOrder(OrderStatus.PAID)), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/orders").with(user(principal(7L, Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("PAID"));
    }

    @Test
    @DisplayName("GET /orders rejects an unsupported sort field")
    void listOrdersBadSort() throws Exception {
        mockMvc.perform(get("/api/v1/orders").param("sort", "user,asc").with(user(principal(7L, Role.USER))))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("GET /orders/{id} of another user's order is 404")
    void getOrderNotFound() throws Exception {
        when(orderService.getMyOrder(7L, 100L)).thenThrow(new ResourceNotFoundException("Order not found"));

        mockMvc.perform(get("/api/v1/orders/100").with(user(principal(7L, Role.USER))))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("POST /orders/{id}/cancel cancels an unpaid order")
    void cancel() throws Exception {
        when(orderService.cancel(7L, 100L)).thenReturn(sampleOrder(OrderStatus.CANCELLED));

        mockMvc.perform(post("/api/v1/orders/100/cancel").with(user(principal(7L, Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    @DisplayName("cancelling a paid order is 409")
    void cancelPaid() throws Exception {
        when(orderService.cancel(7L, 100L)).thenThrow(new InvalidOrderStateException("Only an order awaiting payment can be cancelled"));

        mockMvc.perform(post("/api/v1/orders/100/cancel").with(user(principal(7L, Role.USER))))
                .andExpect(status().isConflict());
    }
}
