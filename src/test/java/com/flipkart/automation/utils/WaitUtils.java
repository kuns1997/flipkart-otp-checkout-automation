package com.flipkart.automation.utils;

import com.flipkart.automation.config.ConfigReader;
import org.openqa.selenium.By;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.function.Supplier;

/**
 * Centralized explicit-wait + stale-element-retry helpers so page objects
 * don't each reimplement their own wait/retry logic.
 */
public final class WaitUtils {

    private WaitUtils() {
    }

    public static WebDriverWait waiter(WebDriver driver) {
        int seconds = ConfigReader.getInt("explicit.wait.seconds");
        return new WebDriverWait(driver, Duration.ofSeconds(seconds));
    }

    public static WebElement waitVisible(WebDriver driver, By locator) {
        return waiter(driver).until(ExpectedConditions.visibilityOfElementLocated(locator));
    }

    public static WebElement waitClickable(WebDriver driver, By locator) {
        return waiter(driver).until(ExpectedConditions.elementToBeClickable(locator));
    }

    /**
     * Retries an action a few times on StaleElementReferenceException, which is the
     * most common flake source on dynamic pages like Flipkart's cart/checkout.
     */
    public static <T> T retryOnStale(Supplier<T> action, int maxAttempts) {
        StaleElementReferenceException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return action.get();
            } catch (StaleElementReferenceException e) {
                last = e;
            }
        }
        throw last;
    }
}
