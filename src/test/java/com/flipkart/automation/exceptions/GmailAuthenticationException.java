package com.flipkart.automation.exceptions;

/**
 * Thrown when Gmail authentication fails, for either OTP retrieval
 * mechanism: {@code GmailOtpReader} (OAuth against the Gmail API - token
 * refresh/consent failure) or {@code GmailTabOtpReader} (the Gmail inbox
 * tab shows a sign-in page instead of the inbox, almost always because
 * chrome.user.data.dir has not been manually signed into Gmail yet - see
 * README "Gmail tab OTP setup").
 */
public class GmailAuthenticationException extends RuntimeException {
    public GmailAuthenticationException(String message) {
        super(message);
    }

    public GmailAuthenticationException(String message, Throwable cause) {
        super(message, cause);
    }
}
