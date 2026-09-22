package com.flipkart.automation.exceptions;

/** Thrown when any stage of the cart/checkout flow fails validation or an expected element does not appear. */
public class CheckoutException extends RuntimeException {
    public CheckoutException(String message) {
        super(message);
    }

    public CheckoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
