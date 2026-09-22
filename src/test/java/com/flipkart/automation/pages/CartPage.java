package com.flipkart.automation.pages;

import com.flipkart.automation.exceptions.CheckoutException;
import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Real Flipkart cart page (/viewcart). Locators captured by live-inspecting
 * the actual DOM (see README "Adjusting locators").
 *
 * <p>Flipkart's price-breakdown/title elements are styled via an atomic
 * CSS-in-JS system (many short, generated {@code css-*}/{@code r-*} classes
 * per element) rather than semantic component classes, so instead of
 * pinning to one exact class combination for the product title, the
 * product-name check below searches page text for the name captured on the
 * product page - more robust against Flipkart's per-render class churn,
 * and works for any product rather than one hardcoded name.
 *
 * <p>The header cart-count badge's own locator was not confirmed live;
 * {@link #readCartCount()} instead parses the "Qty: N" text already
 * confirmed on this page, which is sufficient for this project's
 * single-product/single-quantity scope.
 */
public class CartPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(CartPage.class);

    private final By cartItemPrice = By.cssSelector("div.css-146c3p1.r-op4f77.r-1rsjblm.r-9iso6");
    private final By cartItemQtyText = By.xpath("//*[contains(text(),'Qty:')]");
    private final By orderTotalValue = By.xpath("//div[contains(text(),'Total Amount')]/following-sibling::div[1]");
    private final By emptyCartMessage = By.xpath("//*[contains(text(),'empty') and contains(text(),'cart')]");
    // Flipkart has been observed rendering this label with inconsistent casing
    // ("Place Order" vs "Place order", likely an A/B test) - matched case-insensitively.
    private final By placeOrderButton = By.xpath(
            "//div[contains(translate(text(),'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'place order')]");
    private final By removeItemButton = By.xpath("//div[text()='Remove']");
    // A confirmation dialog on Remove has not been confirmed live either way; handled defensively if present.
    private final By removeConfirmButton = By.xpath(
            "//button[contains(.,'Yes') or contains(.,'Remove')] | //div[contains(.,'Yes') and contains(.,'Remove')]");

    public CartPage(WebDriver driver) {
        super(driver);
    }

    public void open(String cartUrl) {
        driver.get(cartUrl);
        log.info("Navigated to cart page: {}", cartUrl);
    }

    public boolean hasProduct(String expectedProductName) {
        if (isDisplayed(emptyCartMessage)) {
            return false;
        }
        return isDisplayed(productNameLocator(expectedProductName));
    }

    public void verifyProductDetails(String expectedName, double expectedPrice, int expectedQuantity) {
        if (!hasProduct(expectedName)) {
            throw new CheckoutException("Expected product '" + expectedName + "' not found in cart.");
        }
        double actualPrice = ValidationUtils.parsePrice(textOf(cartItemPrice));
        ValidationUtils.assertPriceMatches(expectedPrice, actualPrice, "cart page");

        int actualQuantity = readCartCount();
        ValidationUtils.assertQuantityMatches(expectedQuantity, actualQuantity, "cart page");
        log.info("Cart product details verified: name matches, price={}, quantity={}", actualPrice, actualQuantity);
    }

    /** Reads the "Qty: N" line on the cart page (single-item cart, per this project's scope). */
    public int readCartCount() {
        String text = textOf(cartItemQtyText);
        Matcher m = Pattern.compile("Qty:\\s*(\\d+)").matcher(text);
        if (!m.find()) {
            throw new CheckoutException("Could not parse quantity out of cart text: '" + text + "'");
        }
        return Integer.parseInt(m.group(1));
    }

    public double readOrderTotal() {
        return ValidationUtils.parsePrice(textOf(orderTotalValue));
    }

    public void placeOrder() {
        click(placeOrderButton);
        log.info("Clicked Place Order from cart.");
    }

    public boolean isEmpty() {
        return isDisplayed(emptyCartMessage) || driver.findElements(removeItemButton).isEmpty();
    }

    /**
     * Removes every item currently in the cart, so a scenario starts each run
     * with exactly the one product it adds itself - stray items left over from
     * an earlier interrupted run (or an earlier scenario, same real account)
     * would otherwise accumulate and break quantity/total assertions.
     */
    public void clearCart() {
        int guard = 0;
        while (!isEmpty() && guard < 10) {
            List<WebElement> removeButtons = driver.findElements(removeItemButton);
            if (removeButtons.isEmpty()) {
                break;
            }
            WebElement button = removeButtons.get(0);
            ((JavascriptExecutor) driver).executeScript("arguments[0].scrollIntoView(true);", button);
            ((JavascriptExecutor) driver).executeScript("arguments[0].click();", button);
            sleepBriefly();

            if (isDisplayed(removeConfirmButton)) {
                ((JavascriptExecutor) driver).executeScript(
                        "arguments[0].click();", driver.findElement(removeConfirmButton));
                sleepBriefly();
            }
            guard++;
        }
        log.info("Cart cleared (or already empty) after {} removal attempt(s).", guard);
    }

    private void sleepBriefly() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private By productNameLocator(String expectedProductName) {
        return By.xpath("//*[contains(text(), " + xpathLiteral(expectedProductName) + ")]");
    }

    /** Builds an XPath string literal safely even if the value itself contains single/double quotes. */
    private String xpathLiteral(String value) {
        if (!value.contains("'")) {
            return "'" + value + "'";
        }
        if (!value.contains("\"")) {
            return "\"" + value + "\"";
        }
        String[] parts = value.split("'");
        StringBuilder sb = new StringBuilder("concat(");
        for (int i = 0; i < parts.length; i++) {
            sb.append("'").append(parts[i]).append("'");
            if (i < parts.length - 1) {
                sb.append(", \"'\", ");
            }
        }
        return sb.append(")").toString();
    }
}
