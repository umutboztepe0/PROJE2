package com.shop.controller;

import com.shop.dto.CartItemRequest;
import com.shop.dto.CartItemUpdateRequest;
import com.shop.dto.CartResponse;
import com.shop.security.AppUserDetails;
import com.shop.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@Tag(name = "Cart", description = "Redis-backed shopping cart of the authenticated user")
@SecurityRequirement(name = "bearerAuth")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "View my cart")
    public CartResponse get(@AuthenticationPrincipal AppUserDetails principal) {
        return cartService.getCart(principal.getId());
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a product to my cart (adds to the quantity if already present)")
    public CartResponse addItem(@AuthenticationPrincipal AppUserDetails principal,
                                @Valid @RequestBody CartItemRequest request) {
        return cartService.addItem(principal.getId(), request);
    }

    @PutMapping("/items/{productId}")
    @Operation(summary = "Set the quantity of a cart item")
    public CartResponse updateItem(@AuthenticationPrincipal AppUserDetails principal,
                                   @PathVariable Long productId,
                                   @Valid @RequestBody CartItemUpdateRequest request) {
        return cartService.updateQuantity(principal.getId(), productId, request.quantity());
    }

    @DeleteMapping("/items/{productId}")
    @Operation(summary = "Remove one product from my cart")
    public CartResponse removeItem(@AuthenticationPrincipal AppUserDetails principal,
                                   @PathVariable Long productId) {
        return cartService.removeItem(principal.getId(), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Empty my cart")
    public void clear(@AuthenticationPrincipal AppUserDetails principal) {
        cartService.clear(principal.getId());
    }
}
