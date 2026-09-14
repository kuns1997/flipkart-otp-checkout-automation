package com.flipkart.automation.exceptions;

/** Thrown when OAuth authentication or token refresh against the Gmail API fails. */
public class GmailAuthenticationException extends RuntimeException {
    public GmailAuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}
