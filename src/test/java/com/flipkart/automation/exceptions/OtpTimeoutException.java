package com.flipkart.automation.exceptions;

/** Thrown by GmailOtpReader.waitForOtp when no matching OTP email arrives within the configured timeout. */
public class OtpTimeoutException extends RuntimeException {
    public OtpTimeoutException(String message) {
        super(message);
    }

    public OtpTimeoutException(String message, Throwable cause) {
        super(message, cause);
    }
}
