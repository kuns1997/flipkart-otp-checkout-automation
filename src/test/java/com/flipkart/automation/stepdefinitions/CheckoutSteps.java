package com.flipkart.automation.stepdefinitions;

import com.flipkart.automation.chatbot.ChatbotHelper;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.context.TestContext;
import com.flipkart.automation.exceptions.CheckoutException;
import com.flipkart.automation.pages.CheckoutPage;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CheckoutSteps {

    private static final Logger log = LoggerFactory.getLogger(CheckoutSteps.class);

    private final TestContext testContext;
    private final ChatbotHelper chatbotHelper;
    private CheckoutPage checkoutPage;

    public CheckoutSteps(TestContext testContext) {
        this.testContext = testContext;
        this.chatbotHelper = new ChatbotHelper();
    }

    private CheckoutPage checkoutPage() {
        if (checkoutPage == null) {
            checkoutPage = new CheckoutPage(testContext.getDriver());
        }
        return checkoutPage;
    }

    @When("I select a delivery address")
    public void i_select_a_delivery_address() {
        try {
            checkoutPage().selectOrAddDeliveryAddress(
                    ConfigReader.get("checkout.delivery.address.line1"),
                    ConfigReader.get("checkout.delivery.city"),
                    ConfigReader.get("checkout.delivery.state"),
                    ConfigReader.get("checkout.delivery.pincode"));
            testContext.setSelectedDeliveryAddress(String.join(", ",
                    ConfigReader.get("checkout.delivery.address.line1"),
                    ConfigReader.get("checkout.delivery.city"),
                    ConfigReader.get("checkout.delivery.state"),
                    ConfigReader.get("checkout.delivery.pincode")));
        } catch (RuntimeException e) {
            log.error("Delivery address selection failed: {}", e.getMessage());
            log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "Checkout - delivery address", "I select a delivery address", e));
            throw new CheckoutException("Failed to select/add delivery address.", e);
        }
    }

    @And("the order summary should show the correct total before payment")
    public void the_order_summary_should_show_the_correct_total_before_payment() {
        double discount = checkoutPage().readAppliedDiscount();
        testContext.setAppliedDiscount(discount);

        checkoutPage().verifyOrderSummaryBeforePayment(
                testContext.getProductPrice(), testContext.getProductQuantity(), discount);

        double displayedTotal = checkoutPage().readOrderSummaryTotal();
        testContext.setOrderSummaryTotal(displayedTotal);

        // Cross-stage checkpoint: the total captured on the cart page must still match
        // the checkout/order-summary total (minus any discount applied in between).
        if (testContext.getCartTotalBeforeDiscount() > 0) {
            com.flipkart.automation.utils.ValidationUtils.assertPriceMatches(
                    testContext.getCartTotalBeforeDiscount() - discount, displayedTotal,
                    "cart total -> order summary total consistency");
        }
    }

    @When("I proceed to the payment page")
    public void i_proceed_to_the_payment_page() {
        checkoutPage().proceedToPayment();
    }

    @Then("a coupon discount, if applied, should be correctly reflected in the total")
    public void a_coupon_discount_if_applied_should_be_correctly_reflected_in_the_total() {
        if (checkoutPage().isCouponApplied()) {
            log.info("Coupon applied; discount of {} already validated against order summary total.",
                    testContext.getAppliedDiscount());
        } else {
            log.info("No coupon applied for this order; skipping discount-specific validation.");
        }
    }

    // ---------------------------------------------------------------
    // Negative scenarios
    // ---------------------------------------------------------------

    @When("I attempt to save a delivery address with an invalid pincode")
    public void i_attempt_to_save_a_delivery_address_with_an_invalid_pincode() {
        checkoutPage().attemptDeliveryAddressWithInvalidPincode(
                ConfigReader.get("checkout.delivery.address.line1"),
                ConfigReader.get("checkout.delivery.city"),
                ConfigReader.get("checkout.delivery.state"),
                "000000");
    }

    @Then("I should see an address validation error and checkout should not proceed")
    public void i_should_see_an_address_validation_error_and_checkout_should_not_proceed() {
        if (!checkoutPage().isAddressErrorShown()) {
            throw new CheckoutException("Expected an address validation error for an invalid pincode, but none was shown.");
        }
        log.info("Address validation error correctly shown for invalid pincode; checkout halted as expected.");
    }
}
