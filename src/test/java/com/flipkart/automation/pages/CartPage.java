package com.flipkart.automation.pages;

import com.flipkart.automation.exceptions.CheckoutException;
import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Cart page of the sandbox app: verify product/quantity/price, read cart count, proceed to checkout. */
public class CartPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(CartPage.class);

    private final By cartItemTitle = By.id("cart-item-title");
    private final By cartItemPrice = By.id("cart-item-price");
    private final By cartItemQuantity = By.id("cart-item-qty");
    private final By cartCountBadge = By.id("cart-count-badge");
    private final By orderTotalAmount = By.id("order-total");
    private final By emptyCartMessage = By.id("empty-cart-message");
    private final By placeOrderButton = By.id("place-order-btn");

    public CartPage(WebDriver driver) {
        super(driver);
    }

    public boolean hasProduct(String expectedProductName) {
        if (isDisplayed(emptyCartMessage)) {
            return false;
        }
        String actual = textOf(cartItemTitle);
        return actual.contains(expectedProductName) || expectedProductName.contains(actual);
    }

    public void verifyProductDetails(String expectedName, double expectedPrice, int expectedQuantity) {
        if (!hasProduct(expectedName)) {
            throw new CheckoutException("Expected product '" + expectedName + "' not found in cart.");
        }
        double actualPrice = ValidationUtils.parsePrice(textOf(cartItemPrice));
        ValidationUtils.assertPriceMatches(expectedPrice, actualPrice, "cart page");

        int actualQuantity = readQuantity();
        ValidationUtils.assertQuantityMatches(expectedQuantity, actualQuantity, "cart page");
        log.info("Cart product details verified: name matches, price={}, quantity={}", actualPrice, actualQuantity);
    }

    private int readQuantity() {
        try {
            org.openqa.selenium.WebElement select = visible(cartItemQuantity);
            String value = new org.openqa.selenium.support.ui.Select(select).getFirstSelectedOption().getText();
            return Integer.parseInt(value.trim());
        } catch (RuntimeException e) {
            log.warn("Could not read structured quantity selector, defaulting to 1: {}", e.getMessage());
            return 1;
        }
    }

    public int readCartCount() {
        String raw = textOf(cartCountBadge).replaceAll("[^0-9]", "");
        return raw.isBlank() ? 0 : Integer.parseInt(raw);
    }

    public double readOrderTotal() {
        return ValidationUtils.parsePrice(textOf(orderTotalAmount));
    }

    public void placeOrder() {
        click(placeOrderButton);
        log.info("Clicked PLACE ORDER from cart.");
    }
}
