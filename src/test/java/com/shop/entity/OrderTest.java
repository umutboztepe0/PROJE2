package com.shop.entity;

import com.shop.exception.InvalidOrderStateException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static com.shop.TestData.order;
import static com.shop.TestData.product;
import static com.shop.TestData.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    @Test
    @DisplayName("new order awaits payment with a zero total")
    void initialState() {
        Order order = order(1L, user(1L));

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(order.getTotalAmount()).isEqualByComparingTo("0.00");
        assertThat(order.getItems()).isEmpty();
    }

    @Test
    @DisplayName("total is the exact BigDecimal sum of all lines")
    void totals() {
        Order order = order(1L, user(1L));

        order.addItem(product(1L, "A", "19.99", 10), 2);
        order.addItem(product(2L, "B", "5.00", 10), 1);

        assertThat(order.getTotalAmount()).isEqualByComparingTo("44.98");
        assertThat(order.getItems()).hasSize(2);
        assertThat(order.getItems().get(0).getLineTotal()).isEqualByComparingTo("39.98");
    }

    @Test
    @DisplayName("order lines keep a price snapshot even if the product changes later")
    void priceSnapshot() {
        Product product = product(1L, "A", "10.00", 10);
        Order order = order(1L, user(1L));
        order.addItem(product, 1);

        product.update("A renamed", "x", new BigDecimal("99.00"), 10);

        assertThat(order.getItems().get(0).getUnitPrice()).isEqualByComparingTo("10.00");
        assertThat(order.getItems().get(0).getProductName()).isEqualTo("A");
    }

    @Test
    @DisplayName("happy path: PENDING_PAYMENT -> PAID -> SHIPPED -> DELIVERED")
    void fullLifecycle() {
        Order order = order(1L, user(1L));

        order.markPaid();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        order.ship();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        order.deliver();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    @DisplayName("an unpaid order can be cancelled")
    void cancelUnpaid() {
        Order order = order(1L, user(1L));

        order.cancel();

        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("illegal transitions are rejected")
    void illegalTransitions() {
        Order paid = order(1L, user(1L));
        paid.markPaid();
        assertThatThrownBy(paid::markPaid).isInstanceOf(InvalidOrderStateException.class);
        assertThatThrownBy(paid::cancel).isInstanceOf(InvalidOrderStateException.class);
        assertThatThrownBy(paid::deliver).isInstanceOf(InvalidOrderStateException.class);

        Order fresh = order(2L, user(1L));
        assertThatThrownBy(fresh::ship).isInstanceOf(InvalidOrderStateException.class);
        assertThatThrownBy(fresh::deliver).isInstanceOf(InvalidOrderStateException.class);

        Order cancelled = order(3L, user(1L));
        cancelled.cancel();
        assertThatThrownBy(cancelled::markPaid).isInstanceOf(InvalidOrderStateException.class);
        assertThatThrownBy(cancelled::cancel).isInstanceOf(InvalidOrderStateException.class);
    }
}
