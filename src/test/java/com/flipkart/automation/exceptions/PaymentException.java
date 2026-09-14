package com.flipkart.automation.exceptions;

/** Thrown when dummy payment submission fails or the success confirmation cannot be verified. */
public class PaymentException extends RuntimeException {
    public PaymentException(String message) {
        super(message);
    }

    public PaymentException(String message, Throwable cause) {
        super(message, cause);
    }
}
