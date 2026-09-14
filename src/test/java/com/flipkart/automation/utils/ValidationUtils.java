package com.flipkart.automation.utils;

import com.flipkart.automation.exceptions.CheckoutException;

/**
 * Data validation checkpoints used across the checkout flow: comparing
 * values captured at one stage (e.g. product page) against what is
 * displayed at a later stage (e.g. cart or order summary), and verifying
 * coupon/discount math.
 */
public final class ValidationUtils {

    private static final double PRICE_TOLERANCE = 0.01;

    private ValidationUtils() {
    }

    public static void assertPriceMatches(double expected, double actual, String context) {
        if (Math.abs(expected - actual) > PRICE_TOLERANCE) {
            throw new CheckoutException(String.format(
                    "Price mismatch at %s: expected %.2f but UI showed %.2f", context, expected, actual));
        }
    }

    public static void assertQuantityMatches(int expected, int actual, String context) {
        if (expected != actual) {
            throw new CheckoutException(String.format(
                    "Quantity mismatch at %s: expected %d but UI showed %d", context, expected, actual));
        }
    }

    public static void assertNotBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new CheckoutException(fieldName + " was expected to be populated but was blank/null.");
        }
    }

    /**
     * Verifies that (unit price x quantity) - discount equals the displayed total, within tolerance.
     */
    public static void assertDiscountMath(double unitPrice, int quantity, double discount, double displayedTotal) {
        double expectedTotal = (unitPrice * quantity) - discount;
        if (Math.abs(expectedTotal - displayedTotal) > PRICE_TOLERANCE) {
            throw new CheckoutException(String.format(
                    "Discount math mismatch: (%.2f x %d) - %.2f = %.2f, but order summary displayed %.2f",
                    unitPrice, quantity, discount, expectedTotal, displayedTotal));
        }
    }

    public static double parsePrice(String rawText) {
        String cleaned = rawText.replaceAll("[^0-9.]", "");
        if (cleaned.isBlank()) {
            throw new CheckoutException("Could not parse a price out of UI text: '" + rawText + "'");
        }
        return Double.parseDouble(cleaned);
    }
}
