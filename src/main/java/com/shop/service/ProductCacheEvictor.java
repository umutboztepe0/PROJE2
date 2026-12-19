package com.shop.service;

import com.shop.config.CacheConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.Collection;

/**
 * Stock changes during checkout/cancel must not leave stale product pages in Redis.
 * Failures are logged, never thrown: the cache entry also expires by TTL.
 */
@Component
public class ProductCacheEvictor {

    private static final Logger log = LoggerFactory.getLogger(ProductCacheEvictor.class);

    private final CacheManager cacheManager;

    public ProductCacheEvictor(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    public void evict(Collection<Long> productIds) {
        try {
            Cache cache = cacheManager.getCache(CacheConfig.PRODUCT_CACHE);
            if (cache != null) {
                productIds.forEach(cache::evict);
            }
        } catch (RuntimeException ex) {
            log.warn("Could not evict product cache entries {}: {}", productIds, ex.getMessage());
        }
    }
}
