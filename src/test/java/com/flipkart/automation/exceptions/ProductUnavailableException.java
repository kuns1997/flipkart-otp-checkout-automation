package com.flipkart.automation.exceptions;

/** Thrown when a product goes out of stock mid-flow (e.g. between search and add-to-cart, or during checkout). */
public class ProductUnavailableException extends RuntimeException {
    public ProductUnavailableException(String message) {
        super(message);
    }
}
