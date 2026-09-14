package com.flipkart.automation.pages;

import com.flipkart.automation.exceptions.CheckoutException;
import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Delivery address selection + order summary screen of the sandbox app, prior to the dummy payment page. */
public class CheckoutPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(CheckoutPage.class);

    private final By addressLine1Input = By.id("address-line1");
    private final By cityInput = By.id("city");
    private final By stateInput = By.id("state");
    private final By pincodeInput = By.id("pincode");
    private final By saveAddressButton = By.id("save-address-btn");
    private final By addressErrorBanner = By.id("address-error");
    private final By continueToPaymentButton = By.id("continue-to-payment-btn");

    private final By orderSummaryTotal = By.id("order-summary-total");
    private final By couponDiscountAmount = By.id("coupon-discount");

    public CheckoutPage(WebDriver driver) {
        super(driver);
    }

    public void selectOrAddDeliveryAddress(String line1, String city, String state, String pincode) {
        type(addressLine1Input, line1);
        type(cityInput, city);
        type(stateInput, state);
        type(pincodeInput, pincode);
        click(saveAddressButton);
        log.info("Saved delivery address: {}, {}, {} {}", line1, city, state, pincode);
    }

    public void attemptDeliveryAddressWithInvalidPincode(String line1, String city, String state, String invalidPincode) {
        type(addressLine1Input, line1);
        type(cityInput, city);
        type(stateInput, state);
        type(pincodeInput, invalidPincode);
        click(saveAddressButton);
        log.info("Attempted to save delivery address with invalid pincode '{}'.", invalidPincode);
    }

    public boolean isAddressErrorShown() {
        return isDisplayed(addressErrorBanner);
    }

    public void proceedToPayment() {
        click(continueToPaymentButton);
        log.info("Proceeded from checkout/order-summary to payment.");
    }

    public double readOrderSummaryTotal() {
        return ValidationUtils.parsePrice(textOf(orderSummaryTotal));
    }

    public boolean isCouponApplied() {
        return isDisplayed(couponDiscountAmount) && !textOf(couponDiscountAmount).isBlank();
    }

    public double readAppliedDiscount() {
        if (!isCouponApplied()) {
            return 0.0;
        }
        return ValidationUtils.parsePrice(textOf(couponDiscountAmount));
    }

    public void verifyOrderSummaryBeforePayment(double expectedUnitPrice, int expectedQuantity, double expectedDiscount) {
        double displayedTotal = readOrderSummaryTotal();
        ValidationUtils.assertDiscountMath(expectedUnitPrice, expectedQuantity, expectedDiscount, displayedTotal);
        if (displayedTotal <= 0) {
            throw new CheckoutException("Order summary total was not positive before payment: " + displayedTotal);
        }
        log.info("Order summary verified before payment: total={}", displayedTotal);
    }
}
