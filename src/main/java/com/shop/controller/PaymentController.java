package com.shop.controller;

import com.shop.dto.PaymentRequest;
import com.shop.dto.PaymentResponse;
import com.shop.entity.PaymentStatus;
import com.shop.security.AppUserDetails;
import com.shop.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/orders/{orderId}/payments")
@Tag(name = "Payments", description = "Simulated card payments")
@SecurityRequirement(name = "bearerAuth")
public class PaymentController {

    private final PaymentService paymentService;

    public PaymentController(PaymentService paymentService) {
        this.paymentService = paymentService;
    }

    @PostMapping
    @Operation(summary = "Pay an order (simulated). 201 = approved, 402 = declined (order stays payable). "
            + "Test cards: 4242424242424242 approves, 4000000000000002 declines.")
    public ResponseEntity<PaymentResponse> pay(@AuthenticationPrincipal AppUserDetails principal,
                                               @PathVariable Long orderId,
                                               @Valid @RequestBody PaymentRequest request) {
        PaymentResponse response = paymentService.pay(principal.getId(), orderId, request);
        HttpStatus status = response.status() == PaymentStatus.APPROVED
                ? HttpStatus.CREATED
                : HttpStatus.PAYMENT_REQUIRED;
        return ResponseEntity.status(status).body(response);
    }

    @GetMapping
    @Operation(summary = "Payment attempts of one of my orders")
    public List<PaymentResponse> list(@AuthenticationPrincipal AppUserDetails principal,
                                      @PathVariable Long orderId) {
        return paymentService.getPayments(principal.getId(), orderId);
    }
}
