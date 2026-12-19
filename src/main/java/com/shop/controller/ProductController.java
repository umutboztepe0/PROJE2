package com.shop.controller;

import com.shop.dto.PageResponse;
import com.shop.dto.ProductRequest;
import com.shop.dto.ProductResponse;
import com.shop.service.ProductService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

@RestController
@RequestMapping("/api/v1/products")
@Tag(name = "Products", description = "Public catalog; create/update/delete require ADMIN")
public class ProductController {

    private static final Set<String> SORTABLE = Set.of("id", "name", "price", "createdAt");

    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @GetMapping
    @Operation(summary = "List active products (paged). Optional name search via ?q=. Sort fields: id, name, price, createdAt")
    public PageResponse<ProductResponse> list(@RequestParam(required = false) String q,
                                              @PageableDefault(size = 20) Pageable pageable) {
        Pageable safe = PageableSanitizer.sanitize(pageable, SORTABLE, Sort.by(Sort.Direction.ASC, "id"));
        return productService.search(q, safe);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one active product (Redis-cached)")
    public ProductResponse get(@PathVariable Long id) {
        return productService.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "[ADMIN] Create a product")
    public ProductResponse create(@Valid @RequestBody ProductRequest request) {
        return productService.create(request);
    }

    @PutMapping("/{id}")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "[ADMIN] Update a product")
    public ProductResponse update(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "[ADMIN] Remove a product from the catalog (soft delete)")
    public void delete(@PathVariable Long id) {
        productService.delete(id);
    }
}
