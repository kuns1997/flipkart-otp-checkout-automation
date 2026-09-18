package com.flipkart.automation.gmail;

import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.exceptions.GmailAuthenticationException;
import com.flipkart.automation.exceptions.OtpTimeoutException;
import org.openqa.selenium.*;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the latest OTP out of Gmail by driving the SAME browser Selenium
 * already controls: opens a second tab, loads the Gmail inbox, searches for
 * the OTP email, opens it, and regex-extracts the code from the body - then
 * closes that tab and switches back to the original one so the caller's
 * page/session state is untouched.
 *
 * <p>This relies on Chrome being launched against a Chrome profile
 * directory that has ALREADY been manually signed into Gmail once (see
 * {@code chrome.user.data.dir} in config.properties and README "Gmail tab
 * OTP setup") - a fresh, blank WebDriver profile has no saved Google
 * session, so the Gmail tab would just show a sign-in page. If that
 * happens, {@link GmailAuthenticationException} is thrown with a message
 * pointing at that setup step rather than failing with a confusing
 * "element not found".
 *
 * <p>Locators favor Gmail's stable, accessibility-driven attributes
 * (the search box's {@code aria-label}) plus {@code div.a3s}, a message-body
 * class Gmail has kept stable for a very long time specifically because
 * third-party extensions depend on it - still, like any UI-scraping
 * approach, these should be re-verified if Gmail's markup changes.
 */
public class GmailTabOtpReader {

    private static final Logger log = LoggerFactory.getLogger(GmailTabOtpReader.class);

    private static final By searchBoxLocator = By.cssSelector("input[aria-label='Search mail'], input[name='q']");
    private static final By inboxRowLocator = By.cssSelector("tr.zA");
    private static final By messageBodyLocator = By.cssSelector("div.a3s");
    private static final By refreshButtonLocator = By.cssSelector("div[aria-label='Refresh']");

    private final WebDriver driver;

    public GmailTabOtpReader(WebDriver driver) {
        this.driver = driver;
    }

    /**
     * Opens Gmail in a new tab, polls every {@code gmail.otp.poll.interval.seconds}
     * for an email from {@code senderFilter} containing an OTP, and returns the
     * extracted code - restoring focus to the original tab before returning
     * (on success or failure alike).
     *
     * @throws OtpTimeoutException          if no matching OTP arrives before {@code timeoutSeconds}
     * @throws GmailAuthenticationException if the Gmail tab shows a sign-in page instead of the inbox
     */
    public String waitForOtp(String senderFilter, int timeoutSeconds) {
        String originalTab = driver.getWindowHandle();
        String gmailTab = openNewTab();
        driver.switchTo().window(gmailTab);

        try {
            driver.get(ConfigReader.get("gmail.tab.inbox.url"));
            waitForInboxOrFailIfLoggedOut();

            int pollIntervalSeconds = ConfigReader.getInt("gmail.otp.poll.interval.seconds");
            long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
            int attempt = 0;

            while (System.currentTimeMillis() < deadline) {
                attempt++;
                log.info("Polling Gmail inbox for OTP email (attempt {}), sender filter='{}'", attempt, senderFilter);
                String otp = searchAndExtractOtp(senderFilter);
                if (otp != null) {
                    log.info("OTP found on attempt {}: {} digits", attempt, otp.length());
                    return otp;
                }
                log.debug("Attempt {}: no matching OTP email yet.", attempt);
                sleepSeconds(pollIntervalSeconds);
            }

            String message = String.format(
                    "Timed out after %d seconds waiting for an OTP email from '%s' (%d polling attempts).",
                    timeoutSeconds, senderFilter, attempt);
            log.error(message);
            throw new OtpTimeoutException(message);
        } finally {
            driver.close();
            driver.switchTo().window(originalTab);
        }
    }

    private String openNewTab() {
        Set<String> before = new HashSet<>(driver.getWindowHandles());
        ((JavascriptExecutor) driver).executeScript("window.open('about:blank', '_blank');");

        new WebDriverWait(driver, Duration.ofSeconds(10))
                .until(d -> d.getWindowHandles().size() > before.size());

        Set<String> after = new HashSet<>(driver.getWindowHandles());
        after.removeAll(before);
        return after.iterator().next();
    }

    private void waitForInboxOrFailIfLoggedOut() {
        try {
            new WebDriverWait(driver, Duration.ofSeconds(20))
                    .until(ExpectedConditions.presenceOfElementLocated(searchBoxLocator));
        } catch (TimeoutException e) {
            String message = "Gmail inbox did not load for account '" + ConfigReader.get("gmail.account") +
                    "' - the Chrome profile (chrome.user.data.dir in config.properties) is most likely not signed " +
                    "into Gmail. See README \"Gmail tab OTP setup\" for the one-time manual login step.";
            throw new GmailAuthenticationException(message, e);
        }
    }

    private String searchAndExtractOtp(String senderFilter) {
        refreshInbox();

        WebElement searchBox = driver.findElement(searchBoxLocator);
        searchBox.clear();
        searchBox.sendKeys("from:(" + senderFilter + ") newer_than:1d");
        searchBox.sendKeys(Keys.ENTER);
        sleepMillis(1500);

        List<WebElement> rows = driver.findElements(inboxRowLocator);
        if (rows.isEmpty()) {
            return null;
        }

        rows.get(0).click();
        sleepMillis(1500);

        List<WebElement> bodies = driver.findElements(messageBodyLocator);
        if (bodies.isEmpty()) {
            return null;
        }

        String bodyText = bodies.get(0).getText();
        String regex = ConfigReader.get("gmail.otp.regex", "\\b(\\d{4,6})\\b");
        Matcher matcher = Pattern.compile(regex).matcher(bodyText);
        return matcher.find() ? matcher.group(1) : null;
    }

    private void refreshInbox() {
        try {
            driver.findElement(refreshButtonLocator).click();
        } catch (NoSuchElementException e) {
            driver.navigate().refresh();
        }
        sleepMillis(1000);
    }

    private void sleepSeconds(int seconds) {
        sleepMillis(seconds * 1000L);
    }

    private void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while polling Gmail for OTP", e);
        }
    }
}
