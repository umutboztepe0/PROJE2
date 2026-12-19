package com.shop.exception;

public class InsufficientStockException extends ConflictException {

    public InsufficientStockException(String productName) {
        super("Insufficient stock for product: " + productName);
    }
}
