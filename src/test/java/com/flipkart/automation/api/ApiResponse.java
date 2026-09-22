package com.flipkart.automation.api;

/**
 * A minimal snapshot of an HTTP response from the payment sandbox: enough
 * for an API-level assertion (status code, redirect target, raw body) without
 * pulling in a JSON model for a server that only ever renders HTML/text.
 */
public record ApiResponse(int statusCode, String location, String body) {

    public boolean isRedirect() {
        return statusCode >= 300 && statusCode < 400;
    }

    public boolean bodyContains(String needle) {
        return body != null && body.contains(needle);
    }
}
