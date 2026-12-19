package com.shop.service;

import com.shop.dto.CartItemRequest;
import com.shop.dto.CartResponse;
import com.shop.entity.Product;
import com.shop.exception.BadRequestException;
import com.shop.exception.InsufficientStockException;
import com.shop.exception.ResourceNotFoundException;
import com.shop.repository.CartRepository;
import com.shop.repository.ProductRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.shop.TestData.product;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceImplTest {

    private static final long USER = 7L;

    @Mock
    private CartRepository cartRepository;
    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private CartServiceImpl cartService;

    @Test
    @DisplayName("empty cart returns zero totals without touching the product table")
    void emptyCart() {
        when(cartRepository.getItems(USER)).thenReturn(Map.of());

        CartResponse cart = cartService.getCart(USER);

        assertThat(cart.items()).isEmpty();
        assertThat(cart.totalItems()).isZero();
        assertThat(cart.totalAmount()).isEqualByComparingTo("0.00");
        verifyNoInteractions(productRepository);
    }

    @Test
    @DisplayName("adding a new product stores the quantity and returns exact BigDecimal totals")
    void addNew() {
        Product keyboard = product(5L, "Keyboard", "19.99", 10);
        when(productRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.of(keyboard));
        when(cartRepository.getItems(USER)).thenReturn(Map.of(), Map.of(5L, 3));
        when(productRepository.findAllById(any())).thenReturn(List.of(keyboard));

        CartResponse cart = cartService.addItem(USER, new CartItemRequest(5L, 3));

        verify(cartRepository).setQuantity(USER, 5L, 3);
        assertThat(cart.totalItems()).isEqualTo(3);
        assertThat(cart.totalAmount()).isEqualByComparingTo("59.97");
        assertThat(cart.items()).hasSize(1);
        assertThat(cart.items().get(0).lineTotal()).isEqualByComparingTo("59.97");
    }

    @Test
    @DisplayName("adding an existing product increases its quantity")
    void addExisting() {
        Product keyboard = product(5L, "Keyboard", "10.00", 10);
        when(productRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.of(keyboard));
        when(cartRepository.getItems(USER)).thenReturn(Map.of(5L, 3), Map.of(5L, 5));
        when(productRepository.findAllById(any())).thenReturn(List.of(keyboard));

        CartResponse cart = cartService.addItem(USER, new CartItemRequest(5L, 2));

        verify(cartRepository).setQuantity(USER, 5L, 5);
        assertThat(cart.totalItems()).isEqualTo(5);
    }

    @Test
    @DisplayName("cannot put more in the cart than there is in stock")
    void exceedsStock() {
        Product keyboard = product(5L, "Keyboard", "10.00", 4);
        when(productRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.of(keyboard));
        when(cartRepository.getItems(USER)).thenReturn(Map.of(5L, 3));

        assertThatThrownBy(() -> cartService.addItem(USER, new CartItemRequest(5L, 2)))
                .isInstanceOf(InsufficientStockException.class);
        verify(cartRepository, never()).setQuantity(anyLong(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("unknown or inactive product cannot be added")
    void productNotFound() {
        when(productRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(USER, new CartItemRequest(5L, 1)))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(cartRepository);
    }

    @Test
    @DisplayName("a cart is limited to 50 different products")
    void distinctLimit() {
        Product extra = product(999L, "Extra", "1.00", 10);
        when(productRepository.findByIdAndActiveTrue(999L)).thenReturn(Optional.of(extra));
        Map<Long, Integer> full = new HashMap<>();
        for (long id = 1; id <= CartServiceImpl.MAX_DISTINCT_ITEMS; id++) {
            full.put(id, 1);
        }
        when(cartRepository.getItems(USER)).thenReturn(full);

        assertThatThrownBy(() -> cartService.addItem(USER, new CartItemRequest(999L, 1)))
                .isInstanceOf(BadRequestException.class);
        verify(cartRepository, never()).setQuantity(anyLong(), anyLong(), anyInt());
    }

    @Test
    @DisplayName("updateQuantity sets the new quantity")
    void updateQuantity() {
        Product keyboard = product(5L, "Keyboard", "10.00", 10);
        when(cartRepository.getItems(USER)).thenReturn(Map.of(5L, 1), Map.of(5L, 4));
        when(productRepository.findByIdAndActiveTrue(5L)).thenReturn(Optional.of(keyboard));
        when(productRepository.findAllById(any())).thenReturn(List.of(keyboard));

        CartResponse cart = cartService.updateQuantity(USER, 5L, 4);

        verify(cartRepository).setQuantity(USER, 5L, 4);
        assertThat(cart.totalItems()).isEqualTo(4);
    }

    @Test
    @DisplayName("updateQuantity fails for an item that is not in the cart")
    void updateMissingItem() {
        when(cartRepository.getItems(USER)).thenReturn(Map.of());

        assertThatThrownBy(() -> cartService.updateQuantity(USER, 5L, 2))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("products removed from the catalog are dropped from the cart view")
    void staleItemsDropped() {
        Product alive = product(1L, "Alive", "10.00", 5);
        when(cartRepository.getItems(USER)).thenReturn(Map.of(1L, 1, 2L, 1));
        when(productRepository.findAllById(any())).thenReturn(List.of(alive));

        CartResponse cart = cartService.getCart(USER);

        assertThat(cart.items()).hasSize(1);
        assertThat(cart.totalAmount()).isEqualByComparingTo("10.00");
        verify(cartRepository).remove(USER, 2L);
    }

    @Test
    @DisplayName("inactive products are dropped from the cart view too")
    void inactiveItemsDropped() {
        Product gone = product(1L, "Gone", "10.00", 5);
        gone.deactivate();
        when(cartRepository.getItems(USER)).thenReturn(Map.of(1L, 1));
        when(productRepository.findAllById(any())).thenReturn(List.of(gone));

        CartResponse cart = cartService.getCart(USER);

        assertThat(cart.items()).isEmpty();
        assertThat(cart.totalItems()).isZero();
        verify(cartRepository).remove(USER, 1L);
    }

    @Test
    @DisplayName("removeItem deletes the entry and returns the remaining cart")
    void removeItem() {
        when(cartRepository.getItems(USER)).thenReturn(Map.of());

        CartResponse cart = cartService.removeItem(USER, 5L);

        verify(cartRepository).remove(USER, 5L);
        assertThat(cart.items()).isEmpty();
    }

    @Test
    @DisplayName("clear empties the cart")
    void clear() {
        cartService.clear(USER);

        verify(cartRepository).clear(USER);
    }
}
