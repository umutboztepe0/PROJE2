package com.shop.controller;

import com.shop.config.SecurityConfig;
import com.shop.dto.PaymentResponse;
import com.shop.entity.PaymentStatus;
import com.shop.entity.Role;
import com.shop.exception.GlobalExceptionHandler;
import com.shop.exception.InvalidOrderStateException;
import com.shop.security.CustomUserDetailsService;
import com.shop.security.JwtService;
import com.shop.security.RestSecurityExceptionHandler;
import com.shop.service.PaymentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(PaymentController.class)
@Import({SecurityConfig.class, RestSecurityExceptionHandler.class, GlobalExceptionHandler.class})
class PaymentControllerTest {

    private static final String VALID_CARD = """
            {"cardNumber":"4242424242424242","cardHolder":"Alice Doe","expiryMonth":12,"expiryYear":2035,"cvv":"123"}""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;
    @MockitoBean
    private JwtService jwtService;
    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private static PaymentResponse payment(PaymentStatus status, String reason) {
        return new PaymentResponse(1L, 100L, new BigDecimal("20.00"), status, "4242", "ref-1", reason, Instant.now());
    }

    @Test
    @DisplayName("paying requires authentication")
    void anonymous() throws Exception {
        mockMvc.perform(post("/api/v1/orders/100/payments").contentType(MediaType.APPLICATION_JSON).content(VALID_CARD))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(paymentService);
    }

    @Test
    @DisplayName("approved payment returns 201 and never echoes the card number")
    void approved() throws Exception {
        when(paymentService.pay(eq(7L), eq(100L), any())).thenReturn(payment(PaymentStatus.APPROVED, null));

        mockMvc.perform(post("/api/v1/orders/100/payments").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CARD))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.cardLast4").value("4242"))
                .andExpect(jsonPath("$.cardNumber").doesNotExist())
                .andExpect(jsonPath("$.cvv").doesNotExist());
    }

    @Test
    @DisplayName("declined payment returns 402 with the reason")
    void declined() throws Exception {
        when(paymentService.pay(eq(7L), eq(100L), any()))
                .thenReturn(payment(PaymentStatus.DECLINED, "Insufficient funds (simulated)"));

        mockMvc.perform(post("/api/v1/orders/100/payments").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CARD))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.failureReason").value("Insufficient funds (simulated)"));
    }

    @Test
    @DisplayName("invalid card data is rejected before reaching the service")
    void validation() throws Exception {
        mockMvc.perform(post("/api/v1/orders/100/payments").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cardNumber\":\"abcd\",\"cardHolder\":\"\",\"expiryMonth\":13,\"expiryYear\":1999,\"cvv\":\"1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.violations.length()").value(5));

        verifyNoInteractions(paymentService);
    }

    @Test
    @DisplayName("paying an order that is not awaiting payment is 409")
    void notPayable() throws Exception {
        when(paymentService.pay(eq(7L), eq(100L), any()))
                .thenThrow(new InvalidOrderStateException("Order is not awaiting payment"));

        mockMvc.perform(post("/api/v1/orders/100/payments").with(user(principal(7L, Role.USER)))
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_CARD))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("GET payments lists attempts of an order")
    void list() throws Exception {
        when(paymentService.getPayments(7L, 100L)).thenReturn(List.of(payment(PaymentStatus.DECLINED, "x")));

        mockMvc.perform(get("/api/v1/orders/100/payments").with(user(principal(7L, Role.USER))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }
}
