package com.flipkart.automation.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Login page of the local checkout sandbox (sandbox-app/views/login.ejs) -
 * enter identifier, request OTP, enter OTP, verify. Locators target the
 * sandbox's stable element ids directly (see sandbox-app/README notes);
 * point {@code app.base.url} at the real Flipkart site instead and these
 * would need updating to match its (frequently-rotated) markup.
 */
public class LoginPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(LoginPage.class);

    private final By identifierInput = By.id("identifier");
    private final By requestOtpButton = By.id("request-otp-btn");
    private final By otpInput = By.id("otp");
    private final By verifyOtpButton = By.id("verify-otp-btn");
    private final By postLoginUserMenu = By.id("user-menu");
    private final By otpErrorBanner = By.id("login-error");

    public LoginPage(WebDriver driver) {
        super(driver);
    }

    public void open(String baseUrl) {
        driver.get(baseUrl);
        log.info("Navigated to {}", baseUrl);
    }

    public void requestOtp(String identifier) {
        type(identifierInput, identifier);
        click(requestOtpButton);
        log.info("Requested OTP for identifier '{}'", maskIdentifier(identifier));
    }

    public void enterOtp(String otp) {
        type(otpInput, otp);
        click(verifyOtpButton);
        log.info("Submitted OTP for verification.");
    }

    public boolean isLoginErrorShown() {
        return isDisplayed(otpErrorBanner);
    }

    public boolean isLoggedIn() {
        return isDisplayed(postLoginUserMenu);
    }

    public String loggedInUserLabel() {
        return textOf(postLoginUserMenu);
    }

    private String maskIdentifier(String identifier) {
        int at = identifier.indexOf('@');
        if (at <= 1) {
            return "***";
        }
        return identifier.charAt(0) + "***" + identifier.substring(at);
    }
}
