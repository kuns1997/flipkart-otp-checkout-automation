package com.flipkart.automation.stepdefinitions;

import com.flipkart.automation.chatbot.ChatbotHelper;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.context.TestContext;
import com.flipkart.automation.exceptions.GmailAuthenticationException;
import com.flipkart.automation.exceptions.OtpTimeoutException;
import com.flipkart.automation.gmail.GmailOtpReader;
import com.flipkart.automation.gmail.GmailTabOtpReader;
import com.flipkart.automation.pages.LoginPage;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.junit.jupiter.api.Assertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoginSteps {

    private static final Logger log = LoggerFactory.getLogger(LoginSteps.class);

    private final TestContext testContext;
    private final ChatbotHelper chatbotHelper;
    private LoginPage loginPage;

    public LoginSteps(TestContext testContext) {
        this.testContext = testContext;
        this.chatbotHelper = new ChatbotHelper();
    }

    private LoginPage loginPage() {
        if (loginPage == null) {
            loginPage = new LoginPage(testContext.getDriver());
        }
        return loginPage;
    }

    @Given("I am on the Flipkart login page")
    public void i_am_on_the_flipkart_login_page() {
        loginPage().open(ConfigReader.get("app.base.url"));
    }

    @When("I request an OTP on the login page")
    public void i_request_an_otp_on_the_login_page() {
        String identifier = ConfigReader.get("app.login.identifier");
        testContext.setLoginIdentifier(identifier);
        loginPage().requestOtp(identifier);
        // Intentionally does NOT wait for the email here - that is entirely the next step's job.
    }

    @When("I fetch and enter the OTP from Gmail")
    public void i_fetch_and_enter_the_otp_from_gmail() {
        String senderFilter = ConfigReader.get("gmail.otp.sender.filter");
        int timeoutSeconds = ConfigReader.getInt("gmail.otp.timeout.seconds");

        String otp;
        try {
            otp = fetchOtp(senderFilter, timeoutSeconds);
        } catch (OtpTimeoutException e) {
            log.error("OTP retrieval timed out: {}", e.getMessage());
            String diagnosis = chatbotHelper.diagnose("OTP login", "I fetch and enter the OTP from Gmail", e);
            log.error("Chatbot diagnosis:\n{}", diagnosis);
            throw e;
        } catch (GmailAuthenticationException e) {
            log.error("Gmail authentication failed: {}", e.getMessage());
            String diagnosis = chatbotHelper.diagnose("OTP login", "I fetch and enter the OTP from Gmail", e);
            log.error("Chatbot diagnosis:\n{}", diagnosis);
            throw e;
        }

        loginPage().enterOtp(otp);
    }

    /**
     * Dispatches to whichever OTP retrieval mechanism {@code otp.retrieval.method}
     * selects: "api" (GmailOtpReader, Gmail API + OAuth, headless/CI-friendly) or
     * "tab" (GmailTabOtpReader, drives Gmail's web UI in a second browser tab -
     * needs chrome.user.data.dir already signed into Gmail). See README
     * "OTP retrieval mechanisms".
     */
    private String fetchOtp(String senderFilter, int timeoutSeconds) {
        String method = ConfigReader.get("otp.retrieval.method", "api").toLowerCase();
        return switch (method) {
            case "tab" -> new GmailTabOtpReader(testContext.getDriver()).waitForOtp(senderFilter, timeoutSeconds);
            case "api" -> new GmailOtpReader().waitForOtp(senderFilter, timeoutSeconds);
            default -> throw new IllegalArgumentException(
                    "Unsupported otp.retrieval.method in config.properties: '" + method + "' (expected 'api' or 'tab')");
        };
    }

    @Then("I should be logged in successfully")
    public void i_should_be_logged_in_successfully() {
        Assertions.assertTrue(loginPage().isLoggedIn(), "Post-login element (user menu) was not visible.");

        String expectedIdentifier = testContext.getLoginIdentifier();
        String displayedLabel = loginPage().loggedInUserLabel();
        Assertions.assertNotNull(displayedLabel, "Logged-in user label was null.");
        log.info("Logged in successfully. Expected identifier '{}', displayed label '{}'.",
                maskIdentifier(expectedIdentifier), displayedLabel);
    }

    private String maskIdentifier(String identifier) {
        int at = identifier.indexOf('@');
        return at <= 1 ? "***" : identifier.charAt(0) + "***" + identifier.substring(at);
    }

    // ---------------------------------------------------------------
    // Negative scenarios
    // ---------------------------------------------------------------

    private boolean otpTimeoutObserved;

    @When("I enter an invalid OTP and attempt to verify")
    public void i_enter_an_invalid_otp_and_attempt_to_verify() {
        loginPage().enterOtp("000000");
    }

    @Then("I should see a login error and remain logged out")
    public void i_should_see_a_login_error_and_remain_logged_out() {
        Assertions.assertTrue(loginPage().isLoginErrorShown(), "Expected an OTP error message to be shown.");
        Assertions.assertFalse(loginPage().isLoggedIn(), "User should not be logged in after an invalid OTP.");
    }

    @When("I attempt to fetch an OTP from a sender that never emails")
    public void i_attempt_to_fetch_an_otp_from_a_sender_that_never_emails() {
        try {
            fetchOtp("no-such-sender@example.invalid", 5);
            Assertions.fail("Expected OtpTimeoutException to be thrown.");
        } catch (OtpTimeoutException e) {
            otpTimeoutObserved = true;
            log.info("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "OTP login - negative", "I attempt to fetch an OTP from a sender that never emails", e));
        }
    }

    @Then("the OTP retrieval should fail with a timeout error")
    public void the_otp_retrieval_should_fail_with_a_timeout_error() {
        Assertions.assertTrue(otpTimeoutObserved, "Expected waitForOtp to raise OtpTimeoutException.");
    }
}
