package com.shop.service;

import com.shop.dto.CartItemRequest;
import com.shop.dto.CartResponse;

public interface CartService {

    CartResponse getCart(Long userId);

    /** Adds to the existing quantity if the product is already in the cart. */
    CartResponse addItem(Long userId, CartItemRequest request);

    /** Sets the quantity of an item that is already in the cart. */
    CartResponse updateQuantity(Long userId, Long productId, int quantity);

    CartResponse removeItem(Long userId, Long productId);

    void clear(Long userId);
}
