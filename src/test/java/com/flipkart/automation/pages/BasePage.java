package com.flipkart.automation.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;

import static com.flipkart.automation.utils.WaitUtils.retryOnStale;
import static com.flipkart.automation.utils.WaitUtils.waitClickable;
import static com.flipkart.automation.utils.WaitUtils.waitVisible;

/** Common helpers shared by every page object. */
public abstract class BasePage {

    protected final WebDriver driver;

    protected BasePage(WebDriver driver) {
        this.driver = driver;
    }

    protected WebElement visible(By locator) {
        return waitVisible(driver, locator);
    }

    protected WebElement clickable(By locator) {
        return waitClickable(driver, locator);
    }

    protected void click(By locator) {
        clickable(locator).click();
    }

    protected void type(By locator, String text) {
        // Re-locates fresh on each retry attempt (not a stashed WebElement) - on a page
        // that re-renders mid-interaction, a stored reference from one wait ago is exactly
        // what goes stale between locating and acting on it.
        retryOnStale(() -> {
            WebElement el = visible(locator);
            el.clear();
            el.sendKeys(text);
            return null;
        }, 3);
    }

    protected String textOf(By locator) {
        // Same fresh-relocate-per-attempt reasoning as type() - found live: a price
        // element re-rendered by the page's own SPA logic between being located and its
        // text being read threw StaleElementReferenceException on the very next line.
        return retryOnStale(() -> visible(locator).getText().trim(), 3);
    }

    protected boolean isDisplayed(By locator) {
        try {
            return driver.findElement(locator).isDisplayed();
        } catch (org.openqa.selenium.NoSuchElementException e) {
            return false;
        }
    }
}
