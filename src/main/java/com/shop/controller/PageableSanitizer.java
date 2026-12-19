package com.shop.controller;

import com.shop.exception.BadRequestException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Set;

/** Only whitelisted sort fields reach the database, so clients cannot probe the schema via ?sort=. */
final class PageableSanitizer {

    private PageableSanitizer() {
    }

    static Pageable sanitize(Pageable pageable, Set<String> allowedProperties, Sort defaultSort) {
        if (pageable.getSort().isUnsorted()) {
            return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), defaultSort);
        }
        for (Sort.Order order : pageable.getSort()) {
            if (!allowedProperties.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort property: " + order.getProperty());
            }
        }
        return pageable;
    }
}
