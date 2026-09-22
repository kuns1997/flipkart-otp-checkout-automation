package com.flipkart.automation.hooks;

import com.flipkart.automation.chatbot.ChatbotHelper;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.context.TestContext;
import io.cucumber.java.After;
import io.cucumber.java.AfterStep;
import io.cucumber.java.Before;
import io.cucumber.java.Scenario;
import io.github.bonigarcia.wdm.WebDriverManager;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;

/**
 * Scenario lifecycle: WebDriver setup/teardown, and failure escalation.
 *
 * <p>On any failed step, the last thrown exception isn't directly available
 * from the Cucumber {@link Scenario} API, so failure diagnostics here work
 * off the step text + scenario status; step definitions that catch and
 * classify specific exceptions (OtpTimeoutException, CheckoutException,
 * PaymentException, etc.) additionally call
 * {@code ChatbotHelper.diagnose(...)} directly at the point of failure so the
 * chatbot gets the real exception, not just "the scenario failed" - see
 * LoginSteps/CheckoutSteps/PaymentSteps for those call sites. This hook
 * provides a scenario-level summary + screenshot as a backstop for any
 * failure that isn't already individually diagnosed.
 */
public class Hooks {

    private static final Logger log = LoggerFactory.getLogger(Hooks.class);
    private final TestContext testContext;
    private final ChatbotHelper chatbotHelper;

    public Hooks(TestContext testContext) {
        this.testContext = testContext;
        this.chatbotHelper = new ChatbotHelper();
    }

    @Before
    public void setUp(Scenario scenario) {
        log.info("===== Starting scenario: {} =====", scenario.getName());

        // @api scenarios (PaymentApiSteps) hit the sandbox over plain HTTP and never touch
        // testContext.getDriver() - skipping the browser launch for them saves a real Chrome +
        // chromedriver process per scenario for no benefit, which matters on a memory-tight machine.
        if (scenario.getSourceTagNames().contains("@api")) {
            log.info("'@api' scenario - skipping browser launch (no Selenium needed for API-level tests).");
            return;
        }

        WebDriver driver = createDriver();
        driver.manage().window().maximize();
        testContext.setDriver(driver);
    }

    @AfterStep
    public void afterStep(Scenario scenario) {
        if (scenario.isFailed()) {
            attachScreenshot(scenario);
        }
    }

    @After
    public void tearDown(Scenario scenario) {
        if (scenario.isFailed()) {
            log.error("Scenario FAILED: {}", scenario.getName());
            String diagnosis = chatbotHelper.diagnose(
                    scenario.getName(),
                    "(see attached screenshot / step logs for exact failing step)",
                    new RuntimeException("Scenario marked failed by Cucumber; status=" + scenario.getStatus()));
            log.error("Chatbot diagnostic summary for '{}':\n{}", scenario.getName(), diagnosis);
            scenario.log("Chatbot diagnosis:\n" + diagnosis);
        } else {
            log.info("Scenario PASSED: {}", scenario.getName());
        }

        WebDriver driver = testContext.getDriver();
        if (driver != null) {
            driver.quit();
        }
        log.info("===== Finished scenario: {} =====", scenario.getName());
    }

    private void attachScreenshot(Scenario scenario) {
        WebDriver driver = testContext.getDriver();
        if (driver == null) {
            return;
        }
        try {
            byte[] screenshot = ((TakesScreenshot) driver).getScreenshotAs(OutputType.BYTES);
            scenario.attach(screenshot, "image/png", scenario.getName());
        } catch (RuntimeException e) {
            log.warn("Could not capture failure screenshot: {}", e.getMessage());
        }
    }

    private WebDriver createDriver() {
        String browser = ConfigReader.get("browser", "chrome").toLowerCase();
        boolean headless = ConfigReader.getBoolean("browser.headless");

        if (!"chrome".equals(browser)) {
            throw new IllegalArgumentException("Unsupported browser in config.properties: " + browser);
        }

        WebDriverManager.chromedriver().setup();
        ChromeOptions options = new ChromeOptions();
        if (headless) {
            options.addArguments("--headless=new");
        }
        options.addArguments("--disable-notifications", "--remote-allow-origins=*");

        // GmailTabOtpReader needs Gmail already signed in in this profile - a fresh,
        // blank profile has no saved Google session. See README "Gmail tab OTP setup".
        String userDataDir = ConfigReader.get("chrome.user.data.dir", "");
        if (!userDataDir.isBlank()) {
            options.addArguments("--user-data-dir=" + userDataDir);
            String profileDirectory = ConfigReader.get("chrome.profile.directory", "");
            if (!profileDirectory.isBlank()) {
                options.addArguments("--profile-directory=" + profileDirectory);
            }
        } else {
            log.warn("chrome.user.data.dir is not set - Chrome will launch with a fresh, blank profile. " +
                    "GmailTabOtpReader will fail unless Gmail is already signed in there.");
        }

        WebDriver driver = new ChromeDriver(options);
        driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(ConfigReader.getInt("implicit.wait.seconds")));
        return driver;
    }
}
