package com.shop.repository;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Repository;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Cart stored as a Redis hash: key "cart:{userId}", field = productId, value = quantity.
 * Every write refreshes the TTL, so abandoned carts expire by themselves.
 */
@Repository
public class RedisCartRepository implements CartRepository {

    private static final String KEY_PREFIX = "cart:";

    private final StringRedisTemplate redis;
    private final Duration ttl;

    public RedisCartRepository(StringRedisTemplate redis, @Value("${app.cart.ttl-days:7}") long ttlDays) {
        this.redis = redis;
        this.ttl = Duration.ofDays(ttlDays);
    }

    @Override
    public Map<Long, Integer> getItems(long userId) {
        Map<Object, Object> entries = redis.opsForHash().entries(key(userId));
        Map<Long, Integer> items = new HashMap<>();
        for (Map.Entry<Object, Object> entry : entries.entrySet()) {
            try {
                long productId = Long.parseLong(entry.getKey().toString());
                int quantity = Integer.parseInt(entry.getValue().toString());
                if (quantity > 0) {
                    items.put(productId, quantity);
                }
            } catch (NumberFormatException ignored) {
                // A malformed entry is skipped instead of breaking the whole cart.
            }
        }
        return items;
    }

    @Override
    public void setQuantity(long userId, long productId, int quantity) {
        String key = key(userId);
        redis.opsForHash().put(key, String.valueOf(productId), String.valueOf(quantity));
        redis.expire(key, ttl);
    }

    @Override
    public void remove(long userId, long productId) {
        redis.opsForHash().delete(key(userId), String.valueOf(productId));
    }

    @Override
    public void clear(long userId) {
        redis.delete(key(userId));
    }

    private static String key(long userId) {
        return KEY_PREFIX + userId;
    }
}
