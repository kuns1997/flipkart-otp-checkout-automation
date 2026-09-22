package com.flipkart.automation.stepdefinitions;

import com.flipkart.automation.api.ApiResponse;
import com.flipkart.automation.api.PaymentApiClient;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.utils.ValidationUtils;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.junit.jupiter.api.Assertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * API-level (no browser) positive/negative integration tests for the payment
 * sandbox's own HTTP endpoints - see {@link PaymentApiClient}. Independent of
 * every UI step class: this exercises server.js directly, so it also runs
 * (and fails fast, with a clear connection-refused message) without Chrome or
 * a live Flipkart session, as long as the sandbox app is running locally.
 */
public class PaymentApiSteps {

    private static final Logger log = LoggerFactory.getLogger(PaymentApiSteps.class);
    private static final Pattern ORDER_ID_PATTERN = Pattern.compile("id=\"order-id\">([^<]+)<");
    private static final Pattern ORDER_STATUS_PATTERN = Pattern.compile("id=\"order-status\">([^<]+)<");
    private static final Pattern ORDER_AMOUNT_PATTERN = Pattern.compile("id=\"order-amount\">([^<]+)<");

    private PaymentApiClient apiClient;
    private double amount;
    private String productName;
    private String addressSummary;
    private ApiResponse lastPaymentResponse;
    private String firstOrderId;
    private String secondSessionOrderId;

    @Given("a fresh payment API session for amount {double}, product {string} and address {string}")
    public void a_fresh_payment_api_session_for_amount_product_and_address(
            double amount, String productName, String addressSummary) {
        this.amount = amount;
        this.productName = productName;
        this.addressSummary = addressSummary;
        this.apiClient = new PaymentApiClient(ConfigReader.get("payment.sandbox.host"));

        ApiResponse getPayment = apiClient.getPaymentPage(amount, productName, addressSummary);
        Assertions.assertEquals(200, getPayment.statusCode(),
                "GET /payment did not return 200 - is the sandbox app running? (npm start in sandbox-app/)");
        log.info("New payment API session established for amount={}, product='{}'", amount, productName);
    }

    @Given("I have already submitted a successful payment via the API")
    public void i_have_already_submitted_a_successful_payment_via_the_api() {
        ApiResponse response = apiClient.submitPayment(amount, productName, addressSummary, validTestCard());
        Assertions.assertTrue(response.isRedirect(), "Expected the first payment to succeed and redirect.");
        firstOrderId = extractOrderId(apiClient.getConfirmation());
        log.info("First successful payment captured order id: {}", firstOrderId);
    }

    @When("I submit payment via the API with a valid test card")
    public void i_submit_payment_via_the_api_with_a_valid_test_card() {
        lastPaymentResponse = apiClient.submitPayment(amount, productName, addressSummary, validTestCard());
    }

    @When("I submit payment via the API with a valid test card again")
    public void i_submit_payment_via_the_api_with_a_valid_test_card_again() {
        lastPaymentResponse = apiClient.submitPayment(amount, productName, addressSummary, validTestCard());
    }

    @When("I submit payment via the API with an invalid card number")
    public void i_submit_payment_via_the_api_with_an_invalid_card_number() {
        lastPaymentResponse = apiClient.submitPayment(amount, productName, addressSummary, "0000000000000000");
    }

    @When("I submit payment via the API with no card number")
    public void i_submit_payment_via_the_api_with_no_card_number() {
        lastPaymentResponse = apiClient.submitPaymentMissingCardNumber(amount, productName, addressSummary);
    }

    @When("a second, independent payment API session pays for amount {double}, product {string} and address {string}")
    public void a_second_independent_payment_api_session_pays_for_amount_product_and_address(
            double secondAmount, String secondProduct, String secondAddress) {
        PaymentApiClient secondClient = new PaymentApiClient(ConfigReader.get("payment.sandbox.host"));
        ApiResponse getPayment = secondClient.getPaymentPage(secondAmount, secondProduct, secondAddress);
        Assertions.assertEquals(200, getPayment.statusCode(), "Second session's GET /payment did not return 200.");

        ApiResponse submit = secondClient.submitPayment(secondAmount, secondProduct, secondAddress, validTestCard());
        Assertions.assertTrue(submit.isRedirect(), "Expected the second session's payment to succeed and redirect.");
        secondSessionOrderId = extractOrderId(secondClient.getConfirmation());
        log.info("Second, independent session captured order id: {}", secondSessionOrderId);
    }

    @Then("the second session's order ID should be different from the first session's order ID")
    public void the_second_sessions_order_id_should_be_different_from_the_first_sessions_order_id() {
        Assertions.assertNotEquals(firstOrderId, secondSessionOrderId,
                "Two independent sessions ended up with the SAME order id - session isolation failed.");
        log.info("Session isolation confirmed: first={}, second={}", firstOrderId, secondSessionOrderId);
    }

    @Then("GET on the sandbox root should redirect to the payment page")
    public void get_on_the_sandbox_root_should_redirect_to_the_payment_page() {
        PaymentApiClient rootClient = new PaymentApiClient(ConfigReader.get("payment.sandbox.host"));
        ApiResponse response = rootClient.getRoot();
        Assertions.assertTrue(response.isRedirect(),
                "Expected GET / to redirect (3xx) but got HTTP " + response.statusCode());
        Assertions.assertNotNull(response.location(), "Redirect response had no Location header.");
        Assertions.assertTrue(response.location().contains("/payment"),
                "Expected redirect to /payment but got: " + response.location());
    }

    @Then("the API payment response should redirect to the confirmation page")
    public void the_api_payment_response_should_redirect_to_the_confirmation_page() {
        Assertions.assertTrue(lastPaymentResponse.isRedirect(),
                "Expected a redirect (3xx) but got HTTP " + lastPaymentResponse.statusCode());
        Assertions.assertNotNull(lastPaymentResponse.location(), "Redirect response had no Location header.");
        Assertions.assertTrue(lastPaymentResponse.location().contains("/confirmation"),
                "Expected redirect to /confirmation but got: " + lastPaymentResponse.location());
    }

    @Then("the API payment response should be rejected with a card-declined error")
    public void the_api_payment_response_should_be_rejected_with_a_card_declined_error() {
        Assertions.assertEquals(402, lastPaymentResponse.statusCode(),
                "Expected HTTP 402 for a declined card, got " + lastPaymentResponse.statusCode());
        Assertions.assertTrue(lastPaymentResponse.bodyContains("id=\"payment-error\""),
                "Expected the payment-error banner in the response body for a declined card.");
    }

    @Then("the API confirmation response should show a confirmed order with amount {double}")
    public void the_api_confirmation_response_should_show_a_confirmed_order_with_amount(double expectedAmount) {
        ApiResponse confirmation = apiClient.getConfirmation();
        Assertions.assertEquals(200, confirmation.statusCode(),
                "Expected 200 from /confirmation after a successful payment, got " + confirmation.statusCode());

        String orderId = extractOrderId(confirmation);
        String status = extractGroup(ORDER_STATUS_PATTERN, confirmation.body());
        double actualAmount = ValidationUtils.parsePrice(extractGroup(ORDER_AMOUNT_PATTERN, confirmation.body()));

        Assertions.assertFalse(orderId.isBlank(), "Order ID was blank in the confirmation response.");
        Assertions.assertEquals("Confirmed", status, "Order status was not 'Confirmed'.");
        ValidationUtils.assertPriceMatches(expectedAmount, actualAmount, "payment API confirmation");
        log.info("API confirmation verified: id={}, status={}, amount={}", orderId, status, actualAmount);
    }

    @Then("the order ID returned should be the same as the first successful payment")
    public void the_order_id_returned_should_be_the_same_as_the_first_successful_payment() {
        String secondOrderId = extractOrderId(apiClient.getConfirmation());
        Assertions.assertEquals(firstOrderId, secondOrderId,
                "A resubmitted payment created a NEW order instead of returning the original one - idempotency guard failed.");
        log.info("Idempotency confirmed: both submissions resolve to order id {}", secondOrderId);
    }

    @And("the API confirmation endpoint should report no order in this session")
    public void the_api_confirmation_endpoint_should_report_no_order_in_this_session() {
        ApiResponse confirmation = apiClient.getConfirmation();
        Assertions.assertEquals(404, confirmation.statusCode(),
                "Expected 404 ('no order in this session') but got " + confirmation.statusCode());
        Assertions.assertTrue(confirmation.bodyContains("No order in this session"),
                "Expected the 'No order in this session' message in the response body.");
    }

    private String validTestCard() {
        return ConfigReader.get("payment.dummy.card.number");
    }

    private String extractOrderId(ApiResponse confirmation) {
        return extractGroup(ORDER_ID_PATTERN, confirmation.body());
    }

    private String extractGroup(Pattern pattern, String body) {
        Matcher m = pattern.matcher(body == null ? "" : body);
        if (!m.find()) {
            throw new AssertionError("Could not find pattern " + pattern + " in response body:\n" + body);
        }
        return m.group(1).trim();
    }
}
