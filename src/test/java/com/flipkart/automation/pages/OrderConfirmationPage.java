package com.flipkart.automation.pages;

import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Post-payment order confirmation page of the sandbox app: order id, status, amount, timestamp, address. */
public class OrderConfirmationPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(OrderConfirmationPage.class);

    private final By confirmationBanner = By.id("payment-success-banner");
    private final By orderIdLabel = By.id("order-id");
    private final By orderStatusLabel = By.id("order-status");
    private final By orderAmountLabel = By.id("order-amount");
    private final By orderTimestampLabel = By.id("order-timestamp");
    private final By deliveryAddressSummary = By.id("delivery-address-summary");

    public OrderConfirmationPage(WebDriver driver) {
        super(driver);
    }

    public boolean isConfirmationDisplayed() {
        return isDisplayed(confirmationBanner);
    }

    public String captureOrderId() {
        String orderId = textOf(orderIdLabel).trim();
        ValidationUtils.assertNotBlank(orderId, "Order ID");
        log.info("Captured order id: {}", orderId);
        return orderId;
    }

    public String captureOrderStatus() {
        String status = textOf(orderStatusLabel).trim();
        ValidationUtils.assertNotBlank(status, "Order status");
        return status;
    }

    public double captureOrderAmount() {
        return ValidationUtils.parsePrice(textOf(orderAmountLabel));
    }

    public String captureDeliveryAddressSummary() {
        return textOf(deliveryAddressSummary);
    }

    public String captureConfirmationTimestamp() {
        return textOf(orderTimestampLabel).trim();
    }
}
