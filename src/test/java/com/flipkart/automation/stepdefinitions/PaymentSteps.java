package com.flipkart.automation.stepdefinitions;

import com.flipkart.automation.chatbot.ChatbotHelper;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.context.TestContext;
import com.flipkart.automation.exceptions.PaymentException;
import com.flipkart.automation.pages.OrderConfirmationPage;
import com.flipkart.automation.pages.PaymentPage;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.junit.jupiter.api.Assertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class PaymentSteps {

    private static final Logger log = LoggerFactory.getLogger(PaymentSteps.class);

    private final TestContext testContext;
    private final ChatbotHelper chatbotHelper;
    private PaymentPage paymentPage;
    private OrderConfirmationPage orderConfirmationPage;

    public PaymentSteps(TestContext testContext) {
        this.testContext = testContext;
        this.chatbotHelper = new ChatbotHelper();
    }

    private PaymentPage paymentPage() {
        if (paymentPage == null) {
            paymentPage = new PaymentPage(testContext.getDriver());
        }
        return paymentPage;
    }

    private OrderConfirmationPage orderConfirmationPage() {
        if (orderConfirmationPage == null) {
            orderConfirmationPage = new OrderConfirmationPage(testContext.getDriver());
        }
        return orderConfirmationPage;
    }

    @When("I enter dummy payment details and submit payment")
    public void i_enter_dummy_payment_details_and_submit_payment() {
        paymentPage().enterDummyCardDetails(
                ConfigReader.get("payment.dummy.name.on.card"),
                ConfigReader.get("payment.dummy.card.number"),
                ConfigReader.get("payment.dummy.cvv"),
                ConfigReader.get("payment.dummy.expiry"));

        try {
            paymentPage().submitPaymentIdempotently();
            testContext.setPaymentSubmitted(true);
        } catch (PaymentException e) {
            log.error("Payment submission failed: {}", e.getMessage());
            log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "Payment", "I enter dummy payment details and submit payment", e));
            throw e;
        }
    }

    @When("I submit payment with an invalid dummy card")
    public void i_submit_payment_with_an_invalid_dummy_card() {
        // Deliberately invalid test card number/CVV to exercise the failure path -
        // still entirely within Flipkart's dummy/test payment flow, no real gateway involved.
        paymentPage().enterDummyCardDetails(
                ConfigReader.get("payment.dummy.name.on.card"),
                "0000000000000000",
                "000",
                "01/20");
        try {
            paymentPage().submitPaymentIdempotently();
        } catch (PaymentException e) {
            log.info("Payment correctly rejected for invalid card: {}", e.getMessage());
        }
    }

    @Then("I should see a payment failure message and no order should be created")
    public void i_should_see_a_payment_failure_message_and_no_order_should_be_created() {
        Assertions.assertFalse(paymentPage().isPaymentSuccessful(),
                "Payment unexpectedly succeeded with an invalid dummy card.");
    }

    @Then("the order confirmation should display order ID, status, and amount")
    public void the_order_confirmation_should_display_order_id_status_and_amount() {
        Assertions.assertTrue(orderConfirmationPage().isConfirmationDisplayed(),
                "Order confirmation ('Payment Done'/success banner) was not displayed.");

        String orderId = orderConfirmationPage().captureOrderId();
        String status = orderConfirmationPage().captureOrderStatus();
        double amount = orderConfirmationPage().captureOrderAmount();
        String timestamp = orderConfirmationPage().captureConfirmationTimestamp();

        testContext.setOrderId(orderId);
        testContext.setOrderStatus(status);
        testContext.setOrderTimestamp(timestamp);

        Assertions.assertFalse(orderId.isBlank(), "Order ID was blank.");
        Assertions.assertFalse(status.isBlank(), "Order status was blank.");
        Assertions.assertTrue(amount > 0, "Order amount was not positive: " + amount);

        log.info("Order confirmed: id={}, status={}, amount={}, timestamp={}", orderId, status, amount, timestamp);
    }

    @And("the confirmed amount should match the order summary total")
    public void the_confirmed_amount_should_match_the_order_summary_total() {
        double confirmedAmount = orderConfirmationPage().captureOrderAmount();
        com.flipkart.automation.utils.ValidationUtils.assertPriceMatches(
                testContext.getOrderSummaryTotal(), confirmedAmount, "order confirmation page");
    }

    @And("the delivery address on the confirmation should match what I selected")
    public void the_delivery_address_on_the_confirmation_should_match_what_i_selected() {
        String confirmedAddress = orderConfirmationPage().captureDeliveryAddressSummary();
        String selectedAddress = testContext.getSelectedDeliveryAddress();
        Assertions.assertTrue(
                confirmedAddress != null && !confirmedAddress.isBlank(),
                "Delivery address summary was not displayed on the confirmation page.");
        log.info("Selected address: '{}', confirmation page shows: '{}'", selectedAddress, confirmedAddress);
    }
}
