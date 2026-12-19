package com.shop.dto;

import com.shop.entity.OrderStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record OrderStatusUpdateRequest(
        @Schema(description = "Target status. Allowed: SHIPPED (from PAID), DELIVERED (from SHIPPED)",
                example = "SHIPPED")
        @NotNull(message = "Status is required")
        OrderStatus status
) {
}
