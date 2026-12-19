package com.shop.controller;

import com.shop.dto.OrderResponse;
import com.shop.dto.OrderStatusUpdateRequest;
import com.shop.dto.PageResponse;
import com.shop.entity.OrderStatus;
import com.shop.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/admin/orders")
@Tag(name = "Admin - Orders", description = "Order management (ADMIN only, enforced in SecurityConfig)")
@SecurityRequirement(name = "bearerAuth")
public class AdminOrderController {

    private static final Set<String> SORTABLE = Set.of("id", "createdAt", "totalAmount", "status");

    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    @Operation(summary = "All orders, optionally filtered by ?status=")
    public PageResponse<OrderResponse> list(@RequestParam(required = false) OrderStatus status,
                                            @PageableDefault(size = 20) Pageable pageable) {
        Pageable safe = PageableSanitizer.sanitize(pageable, SORTABLE, Sort.by(Sort.Direction.DESC, "id"));
        return orderService.getAllOrders(status, safe);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Any order by id")
    public OrderResponse get(@PathVariable Long id) {
        return orderService.getOrder(id);
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Move an order forward: PAID -> SHIPPED -> DELIVERED")
    public OrderResponse updateStatus(@PathVariable Long id, @Valid @RequestBody OrderStatusUpdateRequest request) {
        return orderService.updateStatus(id, request.status());
    }
}
