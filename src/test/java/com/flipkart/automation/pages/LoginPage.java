package com.flipkart.automation.pages;

import org.openqa.selenium.By;
import org.openqa.selenium.StaleElementReferenceException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Real Flipkart login page (https://www.flipkart.com/login). Locators below
 * were captured by live-inspecting the actual DOM (see README "Adjusting
 * locators" - Flipkart's CSS classes are auto-generated/rotate, so these
 * favor stable attributes and visible text where possible, but should still
 * be re-verified periodically).
 *
 * <p>Flow, confirmed by driving a real browser through it:
 * <ol>
 *   <li>The login form defaults to a mobile-number field (type="number",
 *       "+91" prefix). A "Use Email-ID" toggle switches it to an email
 *       field (type="email") - both share the same input class, so
 *       {@code type} is the discriminator.</li>
 *   <li>Clicking "Continue" with the email does NOT immediately show the
 *       OTP screen - Flipkart first resolves the account's verification
 *       type client-side (reflected in a {@code verificationType} URL query
 *       param) and re-renders the SAME form; a second click on the
 *       (re-rendered, so re-located) "Continue" button is what actually
 *       advances to the OTP-entry screen for an existing OTP-based
 *       account.</li>
 *   <li>For an email with NO existing Flipkart account, that second step
 *       instead shows "Looks like you're new here! Sign up with your
 *       number to continue" - Flipkart requires a phone number for new
 *       signups, there is no email-only signup path.</li>
 *   <li>The OTP-entry screen has been observed both as a single combined
 *       {@code input[type='number']} field AND as 6 separate single-digit
 *       boxes (same field, apparently an A/B test) - {@link #enterOtp}
 *       detects which is showing and handles either.</li>
 * </ol>
 *
 * <p>Confirmed end to end with a real account: OTP requested, fetched via
 * {@code GmailOtpReader}, entered, and verified into the actual logged-in
 * Flipkart homepage.
 */
public class LoginPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(LoginPage.class);

    private final By useEmailIdToggle = By.xpath("//span[contains(text(),'Use Email-ID')]");
    private final By emailInput = By.cssSelector("input.jwCbxy[type='email']");
    // Case-insensitive: Flipkart has been observed A/B-testing button label casing
    // elsewhere ("Place Order" vs "Place order" on the cart page) - matching case
    // exactly here would be a latent flakiness risk even though only one casing has
    // been directly observed for these two buttons so far.
    private final By continueButton = By.xpath(
            "//button[contains(translate(.,'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'continue')]");
    // Flipkart renders the OTP entry as EITHER a single combined input OR 6 separate
    // single-digit boxes (observed both ways, even on this same standalone login page -
    // apparently an A/B test) - enterOtp() below detects which and handles either.
    private final By otpInputs = By.cssSelector("input[type='number']");
    private final By verifyButton = By.xpath(
            "//button[contains(translate(.,'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'verify')]");
    private final By newAccountBanner = By.xpath("//*[contains(text(),\"Looks like you're new here\")]");

    // Confirmed against a completed real login: the header's "Login" link/text is only
    // present when logged out - once authenticated it is replaced entirely (by the
    // account name, or "Flipkart" itself if no display name is set on the account),
    // and no element with the exact text "Login" remains anywhere on the page.
    private final By loginLinkStillPresent = By.xpath("//a[normalize-space(text())='Login']");
    private final By accountDropdown = By.xpath("//header//*[normalize-space(text())='Flipkart' or @role='button'][1]");
    private final By otpErrorBanner = By.xpath("//*[contains(text(),'Incorrect OTP') or contains(text(),'Invalid') or contains(text(),'expired')]");

    public LoginPage(WebDriver driver) {
        super(driver);
    }

    public void open(String baseUrl) {
        driver.get(baseUrl);
        log.info("Navigated to {}", baseUrl);
    }

    /**
     * Switches the login form to email mode, enters the identifier, and clicks
     * Continue twice - the first click resolves the account's verification
     * type (updates the URL, re-renders the same form), the second actually
     * advances to the OTP-entry screen. If the email has no existing account,
     * this instead lands on Flipkart's phone-number signup prompt.
     */
    public void requestOtp(String identifier) {
        // Wait for (not just check) the toggle: right after navigation, isDisplayed()'s
        // unwaited findElement can race the page render and false-negative, silently
        // skipping this click and leaving the phone-number field showing instead.
        click(useEmailIdToggle);
        type(emailInput, identifier);
        String urlBeforeFirstClick = driver.getCurrentUrl();
        click(continueButton);

        // Waits for the actual signal (URL gains verificationType=, confirmed present for
        // both existing-account and new-account cases) rather than guessing a fixed delay -
        // a blind sleep here was a real source of flakiness under variable page/network speed.
        waiter().until(d -> !d.getCurrentUrl().equals(urlBeforeFirstClick) || d.getCurrentUrl().contains("verificationType="));

        clickContinueIfPresent();

        // Second click leads to one of two outcomes depending on account state; wait for
        // whichever actually shows rather than a fixed delay.
        waiter().until(ExpectedConditions.or(
                ExpectedConditions.visibilityOfElementLocated(otpInputs),
                ExpectedConditions.presenceOfElementLocated(newAccountBanner)));

        if (isDisplayed(newAccountBanner)) {
            log.warn("Identifier '{}' has no existing Flipkart account - Flipkart requires a phone number for new " +
                    "signups, so no OTP email will be sent for an email-only identifier.", maskIdentifier(identifier));
        }
        log.info("Requested OTP for identifier '{}'", maskIdentifier(identifier));
    }

    private void clickContinueIfPresent() {
        List<WebElement> continues = driver.findElements(continueButton);
        for (WebElement b : continues) {
            if (b.isDisplayed() && b.isEnabled()) {
                try {
                    b.click();
                } catch (StaleElementReferenceException e) {
                    // Re-rendered mid-click; re-locate and retry once.
                    List<WebElement> retry = driver.findElements(continueButton);
                    if (!retry.isEmpty()) {
                        retry.get(0).click();
                    }
                }
                return;
            }
        }
    }

    public void enterOtp(String otp) {
        List<WebElement> boxes = waiter().until(d -> {
            List<WebElement> visible = d.findElements(otpInputs).stream()
                    .filter(WebElement::isDisplayed)
                    .toList();
            return visible.isEmpty() ? null : visible;
        });

        if (boxes.size() >= otp.length()) {
            for (int i = 0; i < otp.length(); i++) {
                boxes.get(i).sendKeys(String.valueOf(otp.charAt(i)));
            }
        } else {
            boxes.get(0).sendKeys(otp);
        }

        click(verifyButton);
        log.info("Submitted OTP for verification.");
    }

    private org.openqa.selenium.support.ui.WebDriverWait waiter() {
        return com.flipkart.automation.utils.WaitUtils.waiter(driver);
    }

    public boolean isNewAccountPromptShown() {
        return isDisplayed(newAccountBanner);
    }

    public boolean isLoginErrorShown() {
        return isDisplayed(otpErrorBanner);
    }

    public boolean isLoggedIn() {
        return !isDisplayed(loginLinkStillPresent);
    }

    public String loggedInUserLabel() {
        try {
            return textOf(accountDropdown);
        } catch (RuntimeException e) {
            return "(logged in - account label not captured)";
        }
    }

    private String maskIdentifier(String identifier) {
        int at = identifier.indexOf('@');
        if (at <= 1) {
            return "***";
        }
        return identifier.charAt(0) + "***" + identifier.substring(at);
    }
}
