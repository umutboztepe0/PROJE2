package com.shop.controller;

import com.shop.dto.OrderResponse;
import com.shop.dto.PageResponse;
import com.shop.security.AppUserDetails;
import com.shop.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Orders", description = "Checkout and order history of the authenticated user")
@SecurityRequirement(name = "bearerAuth")
public class OrderController {

    private static final Set<String> SORTABLE = Set.of("id", "createdAt", "totalAmount", "status");

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Checkout: create an order from my cart and reserve stock")
    public OrderResponse checkout(@AuthenticationPrincipal AppUserDetails principal) {
        return orderService.checkout(principal.getId());
    }

    @GetMapping
    @Operation(summary = "My orders (paged, newest first by default)")
    public PageResponse<OrderResponse> myOrders(@AuthenticationPrincipal AppUserDetails principal,
                                                @PageableDefault(size = 20) Pageable pageable) {
        Pageable safe = PageableSanitizer.sanitize(pageable, SORTABLE, Sort.by(Sort.Direction.DESC, "id"));
        return orderService.getMyOrders(principal.getId(), safe);
    }

    @GetMapping("/{id}")
    @Operation(summary = "One of my orders")
    public OrderResponse get(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id) {
        return orderService.getMyOrder(principal.getId(), id);
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel my order while it is still awaiting payment (stock is returned)")
    public OrderResponse cancel(@AuthenticationPrincipal AppUserDetails principal, @PathVariable Long id) {
        return orderService.cancel(principal.getId(), id);
    }
}
