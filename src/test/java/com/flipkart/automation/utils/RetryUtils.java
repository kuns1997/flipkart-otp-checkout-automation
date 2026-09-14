package com.flipkart.automation.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.BooleanSupplier;

/**
 * Generic bounded retry helper. Used for payment submission: retries a
 * failed submit WITHOUT resubmitting if the previous attempt actually went
 * through, by checking an idempotency guard before each retry (see
 * PaymentPage#submitPaymentIdempotently, which uses this).
 */
public final class RetryUtils {

    private static final Logger log = LoggerFactory.getLogger(RetryUtils.class);

    private RetryUtils() {
    }

    /**
     * Runs {@code action} up to {@code maxAttempts} times, stopping as soon as
     * {@code alreadySucceeded} reports true (checked both before the first
     * attempt and after every failed one) - this is what prevents a retry
     * from creating a duplicate order after a slow-but-successful submission.
     */
    public static void retryUnless(BooleanSupplier alreadySucceeded, Runnable action, int maxAttempts) {
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (alreadySucceeded.getAsBoolean()) {
                log.info("Skipping retry attempt {}: success condition already satisfied.", attempt);
                return;
            }
            try {
                log.info("Attempt {}/{}", attempt, maxAttempts);
                action.run();
                if (alreadySucceeded.getAsBoolean()) {
                    return;
                }
            } catch (RuntimeException e) {
                log.warn("Attempt {}/{} failed: {}", attempt, maxAttempts, e.getMessage());
                if (attempt == maxAttempts) {
                    throw e;
                }
            }
        }
    }
}
