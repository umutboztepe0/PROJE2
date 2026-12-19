package com.shop.service;

import com.shop.dto.PageResponse;
import com.shop.dto.ProductRequest;
import com.shop.dto.ProductResponse;
import org.springframework.data.domain.Pageable;

public interface ProductService {

    /** Active products only; optional case-insensitive name filter. */
    PageResponse<ProductResponse> search(String query, Pageable pageable);

    ProductResponse getById(Long id);

    ProductResponse create(ProductRequest request);

    ProductResponse update(Long id, ProductRequest request);

    /** Soft delete: the product disappears from the catalog but past orders keep referencing it. */
    void delete(Long id);
}
