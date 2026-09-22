package com.flipkart.automation.pages;

import com.flipkart.automation.exceptions.PaymentException;
import com.flipkart.automation.utils.RetryUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Dummy/test payment page of the sandbox app - card-style test fields only,
 * no real payment gateway is ever contacted. On success the server redirects
 * to the confirmation page (which renders #payment-success-banner); on
 * failure it re-renders this page with #payment-error.
 */
public class PaymentPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(PaymentPage.class);

    private final By nameOnCardInput = By.id("name-on-card");
    private final By cardNumberInput = By.id("card-number");
    private final By cvvInput = By.id("cvv");
    private final By expiryInput = By.id("expiry");
    private final By payButton = By.id("pay-btn");
    private final By paymentSuccessBanner = By.id("payment-success-banner");
    private final By paymentFailedBanner = By.id("payment-error");

    public PaymentPage(WebDriver driver) {
        super(driver);
    }

    public void enterDummyCardDetails(String nameOnCard, String cardNumber, String cvv, String expiry) {
        type(nameOnCardInput, nameOnCard);
        type(cardNumberInput, cardNumber);
        type(cvvInput, cvv);
        type(expiryInput, expiry);
        log.info("Entered dummy payment details (test card, no real transaction).");
    }

    /**
     * Submits payment with a duplicate-submission guard: if the success banner is
     * already showing (a previous attempt actually succeeded, e.g. the page was slow
     * to respond and we're retrying), no new click is issued - this is what prevents
     * a retry from placing two orders for one scenario. The sandbox's own server-side
     * idempotency check (server.js: POST /payment/submit) backs this up independently.
     */
    public void submitPaymentIdempotently() {
        RetryUtils.retryUnless(this::isPaymentSuccessful, this::clickPay, 3);
        if (!isPaymentSuccessful()) {
            String failureDetail = isDisplayed(paymentFailedBanner) ? "Payment explicitly failed on page." :
                    "No success confirmation appeared after retries.";
            throw new PaymentException("Payment was not confirmed successful: " + failureDetail);
        }
    }

    private void clickPay() {
        click(payButton);
    }

    public boolean isPaymentSuccessful() {
        return isDisplayed(paymentSuccessBanner);
    }
}
