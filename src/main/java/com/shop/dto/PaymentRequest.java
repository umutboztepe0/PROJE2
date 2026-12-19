package com.shop.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Simulated card payment. Test cards: 4242424242424242 (approved), 4000000000000002 (declined).
 * The PAN and CVV are used for the simulated charge only and are never persisted or logged.
 */
public record PaymentRequest(
        @Schema(example = "4242424242424242")
        @NotBlank(message = "Card number is required")
        @Pattern(regexp = "^\\d{13,19}$", message = "Card number must be 13-19 digits")
        String cardNumber,

        @Schema(example = "Alice Doe")
        @NotBlank(message = "Card holder is required")
        @Size(max = 100, message = "Card holder must be at most 100 characters")
        String cardHolder,

        @Schema(example = "12")
        @NotNull(message = "Expiry month is required")
        @Min(value = 1, message = "Expiry month must be 1-12")
        @Max(value = 12, message = "Expiry month must be 1-12")
        Integer expiryMonth,

        @Schema(example = "2035")
        @NotNull(message = "Expiry year is required")
        @Min(value = 2000, message = "Expiry year is invalid")
        @Max(value = 2100, message = "Expiry year is invalid")
        Integer expiryYear,

        @Schema(example = "123")
        @NotBlank(message = "CVV is required")
        @Pattern(regexp = "^\\d{3,4}$", message = "CVV must be 3 or 4 digits")
        String cvv
) {
    // Never leak card data through logs.
    @Override
    public String toString() {
        return "PaymentRequest[cardNumber=***, cardHolder=" + cardHolder + ", cvv=***]";
    }
}
