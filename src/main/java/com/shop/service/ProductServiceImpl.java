package com.shop.service;

import com.shop.config.CacheConfig;
import com.shop.dto.PageResponse;
import com.shop.dto.ProductRequest;
import com.shop.dto.ProductResponse;
import com.shop.entity.Product;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.ProductRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;

    public ProductServiceImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> search(String query, Pageable pageable) {
        Page<Product> page = (query == null || query.isBlank())
                ? productRepository.findByActiveTrue(pageable)
                : productRepository.findByActiveTrueAndNameContainingIgnoreCase(query.trim(), pageable);
        return PageResponse.from(page.map(ProductResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    public ProductResponse getById(Long id) {
        return productRepository.findByIdAndActiveTrue(id)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
    }

    @Override
    @Transactional
    public ProductResponse create(ProductRequest request) {
        Product product = new Product(
                request.name().trim(),
                request.description(),
                request.price(),
                request.stockQuantity());
        return ProductResponse.from(productRepository.save(product));
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        product.update(request.name().trim(), request.description(), request.price(), request.stockQuantity());
        return ProductResponse.from(product);
    }

    @Override
    @Transactional
    @CacheEvict(cacheNames = CacheConfig.PRODUCT_CACHE, key = "#id")
    public void delete(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        product.deactivate();
    }
}
