package com.shop.exception;

public class InvalidOrderStateException extends ConflictException {

    public InvalidOrderStateException(String message) {
        super(message);
    }
}
