package com.shop.controller;

import com.shop.config.SecurityConfig;
import com.shop.dto.OrderResponse;
import com.shop.dto.PageResponse;
import com.shop.entity.OrderStatus;
import com.shop.entity.Role;
import com.shop.exception.GlobalExceptionHandler;
import com.shop.exception.InvalidOrderStateException;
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
import org.springframework.http.MediaType;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AdminOrderController.class)
@Import({SecurityConfig.class, RestSecurityExceptionHandler.class, GlobalExceptionHandler.class})
class AdminOrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private static OrderResponse order(OrderStatus status) {
        return new OrderResponse(100L, status, new BigDecimal("20.00"), Instant.now(), List.of());
    }

    @Test
    @DisplayName("anonymous is 401, a plain USER is 403")
    void accessControl() throws Exception {
        mockMvc.perform(get("/api/v1/admin/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/orders").with(user(principal(7L, Role.USER))))
                .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/admin/orders/100/status").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SHIPPED\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(orderService);
    }

    @Test
    @DisplayName("ADMIN lists orders, optionally filtered by status")
    void list() throws Exception {
        when(orderService.getAllOrders(eq(OrderStatus.PAID), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(order(OrderStatus.PAID)), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/admin/orders").param("status", "PAID").with(user(principal(1L, Role.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status").value("PAID"));
    }

    @Test
    @DisplayName("an unknown status filter value is 400")
    void listBadStatus() throws Exception {
        mockMvc.perform(get("/api/v1/admin/orders").param("status", "BOGUS").with(user(principal(1L, Role.ADMIN))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("ADMIN moves an order to SHIPPED")
    void ship() throws Exception {
        when(orderService.updateStatus(100L, OrderStatus.SHIPPED)).thenReturn(order(OrderStatus.SHIPPED));

        mockMvc.perform(put("/api/v1/admin/orders/100/status").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SHIPPED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"));
    }

    @Test
    @DisplayName("an illegal transition is 409")
    void illegalTransition() throws Exception {
        when(orderService.updateStatus(100L, OrderStatus.DELIVERED))
                .thenThrow(new InvalidOrderStateException("Only a shipped order can be delivered"));

        mockMvc.perform(put("/api/v1/admin/orders/100/status").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("missing or unknown status value is 400")
    void invalidBody() throws Exception {
        mockMvc.perform(put("/api/v1/admin/orders/100/status").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/admin/orders/100/status").with(user(principal(1L, Role.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"TELEPORTED\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(orderService);
    }
}
