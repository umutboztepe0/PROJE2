package com.shop.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.shop.dto.ProductResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;

/** Redis-backed cache for single-product lookups (the hot read path of the catalog). */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String PRODUCT_CACHE = "product";

    @Bean
    public CacheManager cacheManager(RedisConnectionFactory connectionFactory,
                                     ObjectMapper objectMapper,
                                     @Value("${app.cache.product-ttl-seconds:120}") long ttlSeconds) {
        // Typed serializer: records are final, so a typed serializer is safer than default typing.
        Jackson2JsonRedisSerializer<ProductResponse> serializer =
                new Jackson2JsonRedisSerializer<>(objectMapper.copy(), ProductResponse.class);

        RedisCacheConfiguration productConfig = RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .entryTtl(Duration.ofSeconds(ttlSeconds))
                .prefixCacheNameWith("shop:")
                .serializeValuesWith(SerializationPair.fromSerializer(serializer));

        return RedisCacheManager.builder(connectionFactory)
                .withCacheConfiguration(PRODUCT_CACHE, productConfig)
                .build();
    }
}
