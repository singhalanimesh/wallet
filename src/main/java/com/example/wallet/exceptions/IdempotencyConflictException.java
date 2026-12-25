package com.example.wallet.exceptions;

public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException() {
        super("A request with this idempotency key is already being processed, retry shortly");
    }
}