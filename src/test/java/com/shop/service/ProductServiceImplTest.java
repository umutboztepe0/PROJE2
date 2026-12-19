package com.shop.service;

import com.shop.dto.PageResponse;
import com.shop.dto.ProductRequest;
import com.shop.dto.ProductResponse;
import com.shop.entity.Product;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.ProductRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static com.shop.TestData.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private ProductServiceImpl productService;

    private final Pageable pageable = PageRequest.of(0, 20);

    @Test
    @DisplayName("search without a query lists active products")
    void searchAll() {
        Product p = product(1L, "Keyboard", "89.90", 5);
        when(productRepository.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(p), pageable, 1));

        PageResponse<ProductResponse> result = productService.search(null, pageable);

        assertThat(result.content()).hasSize(1);
        assertThat(result.content().get(0).name()).isEqualTo("Keyboard");
        assertThat(result.totalElements()).isEqualTo(1);
        assertThat(result.page()).isZero();
    }

    @Test
    @DisplayName("blank query behaves like no query")
    void searchBlank() {
        when(productRepository.findByActiveTrue(pageable)).thenReturn(new PageImpl<>(List.of(), pageable, 0));

        productService.search("   ", pageable);

        verify(productRepository).findByActiveTrue(pageable);
        verifyNoMoreInteractions(productRepository);
    }

    @Test
    @DisplayName("search with a query trims it and filters by name")
    void searchByName() {
        when(productRepository.findByActiveTrueAndNameContainingIgnoreCase("key", pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));

        productService.search("  key ", pageable);

        verify(productRepository).findByActiveTrueAndNameContainingIgnoreCase("key", pageable);
    }

    @Test
    @DisplayName("getById returns an active product")
    void getById() {
        when(productRepository.findByIdAndActiveTrue(1L))
                .thenReturn(Optional.of(product(1L, "Keyboard", "89.90", 5)));

        ProductResponse response = productService.getById(1L);

        assertThat(response.id()).isEqualTo(1L);
        assertThat(response.price()).isEqualByComparingTo("89.90");
        assertThat(response.stockQuantity()).isEqualTo(5);
    }

    @Test
    @DisplayName("getById throws for an unknown or inactive product")
    void getByIdNotFound() {
        when(productRepository.findByIdAndActiveTrue(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getById(9L)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("create trims the name and stores the product")
    void create() {
        when(productRepository.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = productService.create(
                new ProductRequest("  Mouse ", "Wireless", new BigDecimal("25.5"), 10));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Mouse");
        assertThat(captor.getValue().getPrice()).isEqualTo(new BigDecimal("25.50"));
        assertThat(captor.getValue().getStockQuantity()).isEqualTo(10);
        assertThat(response.name()).isEqualTo("Mouse");
    }

    @Test
    @DisplayName("update changes all editable fields")
    void update() {
        Product existing = product(1L, "Old", "10.00", 1);
        when(productRepository.findById(1L)).thenReturn(Optional.of(existing));

        ProductResponse response = productService.update(1L,
                new ProductRequest("New", "Desc", new BigDecimal("12.34"), 7));

        assertThat(existing.getName()).isEqualTo("New");
        assertThat(existing.getPrice()).isEqualByComparingTo("12.34");
        assertThat(existing.getStockQuantity()).isEqualTo(7);
        assertThat(response.name()).isEqualTo("New");
    }

    @Test
    @DisplayName("update of an unknown product fails")
    void updateNotFound() {
        when(productRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.update(9L,
                new ProductRequest("New", null, BigDecimal.ONE, 1)))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("delete is a soft delete")
    void delete() {
        Product existing = product(1L, "Old", "10.00", 1);
        when(productRepository.findById(1L)).thenReturn(Optional.of(existing));

        productService.delete(1L);

        assertThat(existing.isActive()).isFalse();
    }

    @Test
    @DisplayName("delete of an unknown product fails")
    void deleteNotFound() {
        when(productRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.delete(9L)).isInstanceOf(ResourceNotFoundException.class);
    }
}
