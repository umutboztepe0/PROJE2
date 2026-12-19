package com.shop.controller;

import com.shop.config.SecurityConfig;
import com.shop.dto.CartItemResponse;
import com.shop.dto.CartResponse;
import com.shop.entity.Role;
import com.shop.exception.GlobalExceptionHandler;
import com.shop.exception.InsufficientStockException;
import com.shop.security.CustomUserDetailsService;
import com.shop.security.JwtService;
import com.shop.security.RestSecurityExceptionHandler;
import com.shop.service.CartService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static com.shop.TestData.principal;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@Import({SecurityConfig.class, RestSecurityExceptionHandler.class, GlobalExceptionHandler.class})
class CartControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CartService cartService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private static CartResponse sampleCart() {
        return new CartResponse(
                List.of(new CartItemResponse(5L, "Keyboard", new BigDecimal("10.00"), 2, new BigDecimal("20.00"))),
                2, new BigDecimal("20.00"));
    }

    @Test
    @DisplayName("cart endpoints require authentication")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/v1/cart")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/cart/items").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":1,\"quantity\":1}"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("GET /cart uses the id of the authenticated user")
    void getCart() throws Exception {
        when(cartService.getCart(7L)).thenReturn(sampleCart());

        mockMvc.perform(get("/api/v1/cart").with(user(principal(7L, Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(2))
                .andExpect(jsonPath("$.totalAmount").value(20.0))
                .andExpect(jsonPath("$.items[0].productName").value("Keyboard"));
    }

    @Test
    @DisplayName("POST /cart/items adds an item (201)")
    void addItem() throws Exception {
        when(cartService.addItem(org.mockito.ArgumentMatchers.eq(7L), any())).thenReturn(sampleCart());

        mockMvc.perform(post("/api/v1/cart/items").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":5,\"quantity\":2}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items.length()").value(1));
    }

    @Test
    @DisplayName("POST /cart/items validates productId and quantity bounds")
    void addItemValidation() throws Exception {
        mockMvc.perform(post("/api/v1/cart/items").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations.length()").value(2));
        mockMvc.perform(post("/api/v1/cart/items").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":5,\"quantity\":100}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(cartService);
    }

    @Test
    @DisplayName("insufficient stock is reported as 409")
    void insufficientStock() throws Exception {
        when(cartService.addItem(org.mockito.ArgumentMatchers.eq(7L), any()))
                .thenThrow(new InsufficientStockException("Keyboard"));

        mockMvc.perform(post("/api/v1/cart/items").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":5,\"quantity\":2}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Insufficient stock for product: Keyboard"));
    }

    @Test
    @DisplayName("PUT /cart/items/{id} sets the quantity")
    void updateItem() throws Exception {
        when(cartService.updateQuantity(7L, 5L, 4)).thenReturn(sampleCart());

        mockMvc.perform(put("/api/v1/cart/items/5").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":4}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("DELETE /cart/items/{id} removes one item, DELETE /cart empties the cart")
    void removeAndClear() throws Exception {
        when(cartService.removeItem(7L, 5L)).thenReturn(new CartResponse(List.of(), 0, BigDecimal.ZERO));

        mockMvc.perform(delete("/api/v1/cart/items/5").with(user(principal(7L, Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItems").value(0));
        mockMvc.perform(delete("/api/v1/cart").with(user(principal(7L, Role.USER))))
                .andExpect(status().isNoContent());

        verify(cartService).clear(7L);
    }
}
