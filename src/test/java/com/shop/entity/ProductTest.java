package com.shop.entity;

import com.shop.exception.InsufficientStockException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductTest {

    @Test
    @DisplayName("price is normalized to two decimals")
    void priceScale() {
        Product product = new Product("Pen", null, new BigDecimal("10"), 1);

        assertThat(product.getPrice()).isEqualTo(new BigDecimal("10.00"));
        assertThat(product.getPrice().scale()).isEqualTo(2);
    }

    @Test
    @DisplayName("decreaseStock removes exactly the requested quantity")
    void decrease() {
        Product product = new Product("Pen", null, new BigDecimal("1.00"), 5);

        product.decreaseStock(3);

        assertThat(product.getStockQuantity()).isEqualTo(2);
    }

    @Test
    @DisplayName("decreaseStock can take the last unit but never go negative")
    void decreaseBounds() {
        Product product = new Product("Pen", null, new BigDecimal("1.00"), 2);

        assertThatThrownBy(() -> product.decreaseStock(3)).isInstanceOf(InsufficientStockException.class);
        assertThat(product.getStockQuantity()).isEqualTo(2);

        product.decreaseStock(2);
        assertThat(product.getStockQuantity()).isZero();
    }

    @Test
    @DisplayName("non-positive quantities are rejected")
    void nonPositive() {
        Product product = new Product("Pen", null, new BigDecimal("1.00"), 2);

        assertThatThrownBy(() -> product.decreaseStock(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> product.decreaseStock(-1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> product.increaseStock(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("increaseStock adds to the stock")
    void increase() {
        Product product = new Product("Pen", null, new BigDecimal("1.00"), 2);

        product.increaseStock(4);

        assertThat(product.getStockQuantity()).isEqualTo(6);
    }

    @Test
    @DisplayName("deactivate hides the product")
    void deactivate() {
        Product product = new Product("Pen", null, new BigDecimal("1.00"), 2);

        product.deactivate();

        assertThat(product.isActive()).isFalse();
    }
}
