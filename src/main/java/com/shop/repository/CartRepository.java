package com.shop.repository;

import java.util.Map;

/** Storage port for shopping carts. The production implementation is Redis ({@link RedisCartRepository}). */
public interface CartRepository {

    /** @return productId -> quantity, empty if the user has no cart */
    Map<Long, Integer> getItems(long userId);

    void setQuantity(long userId, long productId, int quantity);

    void remove(long userId, long productId);

    void clear(long userId);
}
