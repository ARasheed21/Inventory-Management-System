package com.example.inventory.application;

/** The payment service did not answer, or not in a way that can be used. The message is for the log only. */
public class PaymentUnavailableException extends RuntimeException {

    public PaymentUnavailableException(String message) {
        super(message);
    }

    public PaymentUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
