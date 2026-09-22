package com.flipkart.automation.pages;

import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.exceptions.CheckoutException;
import com.flipkart.automation.exceptions.ProductUnavailableException;
import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.TimeoutException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Real Flipkart search results + product detail page. Locators below were
 * captured by live-inspecting the actual DOM (see README "Adjusting
 * locators"). Confirmed by driving a real browser through it:
 * <ul>
 *   <li>A product search result card renders THREE stacked {@code <a href="/p/...">}
 *       anchors (image / title / price) that all point at the same product
 *       URL - clicking the first match is enough, no need to disambiguate.</li>
 *   <li>"Add to cart" / "Buy now" are NOT native {@code <button>} elements -
 *       they are plain {@code <div>} elements with exact visible text
 *       ("Add to cart", "Buy now"; note lowercase, not the classic
 *       all-caps Flipkart styling).</li>
 *   <li>Adding to cart works whether logged in or not, but the two sessions behave
 *       differently afterward: logged OUT, the SAME "Add to cart" div updates in
 *       place to read "Go to cart" (no navigation needed); logged IN, the cart
 *       badge count increments but the button stays "Add to cart" - there is no
 *       in-place link to click. {@link #goToCart()} navigates to app.cart.url
 *       directly instead of relying on either button state, so it works in both
 *       sessions without needing to know which one is active.</li>
 * </ul>
 */
public class ProductPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(ProductPage.class);

    private final By searchBox = By.name("q");
    private final By firstSearchResult = By.cssSelector("a[href*='/p/']");
    private final By productTitle = By.tagName("h1");
    private final By productPrice = By.cssSelector("div.v1zwn21n.v1zwn20");
    private final By outOfStockBanner = By.xpath(
            "//*[contains(translate(text(),'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'sold out')" +
            " or contains(translate(text(),'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'out of stock')" +
            " or contains(translate(text(),'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'currently unavailable')]");
    // Case-insensitive: matched exact-case ("Add to cart", "Go to cart", "Buy now") the
    // first time each was seen, but Flipkart has been observed A/B-testing button label
    // casing elsewhere ("Place Order" vs "Place order") - exact-case text() would be a
    // latent flakiness risk here too.
    private final By addToCartButton = By.xpath(caseInsensitiveDivText("add to cart"));
    private final By buyNowButton = By.xpath(caseInsensitiveDivText("buy now"));

    private static String caseInsensitiveDivText(String lowerCaseText) {
        return "//div[contains(translate(text(),'ABCDEFGHIJKLMNOPQRSTUVWXYZ','abcdefghijklmnopqrstuvwxyz'),'"
                + lowerCaseText + "')]";
    }

    public ProductPage(WebDriver driver) {
        super(driver);
    }

    /**
     * Searches, then tries each distinct result link in turn (not just the first) until
     * one lands on an actual product detail page (a visible h1 within a short wait) - the
     * first result can occasionally be a sponsored/listing-style page with no normal
     * product layout, which would otherwise surface as an opaque timeout much later, in
     * captureProductName()/captureProductPrice() rather than here where the real cause
     * (this specific link, not a general page problem) is still known.
     */
    public void searchAndOpenProduct(String searchTerm) {
        WebElement box = visible(searchBox);
        box.clear();
        box.sendKeys(searchTerm);
        box.submit();

        // Wait for the results page itself to render before reading result links -
        // without this, findElements() below can run against the pre-navigation DOM
        // and hand back references that go stale mid-read.
        com.flipkart.automation.utils.WaitUtils.waiter(driver)
                .until(ExpectedConditions.visibilityOfElementLocated(firstSearchResult));
        List<WebElement> results = driver.findElements(firstSearchResult);
        Set<String> triedHrefs = new LinkedHashSet<>();
        for (WebElement result : results) {
            String href = result.getAttribute("href");
            if (href == null || !triedHrefs.add(href)) {
                continue; // same product card's stacked duplicate anchor, or no href
            }

            driver.get(href);
            if (isRealProductPage()) {
                log.info("Opened product detail page for search term '{}'", searchTerm);
                assertInStock();
                return;
            }
            log.warn("Search result did not land on a normal product page, trying the next result: {}", href);
        }

        throw new CheckoutException(
                "None of the search results for '" + searchTerm + "' landed on a normal product detail page.");
    }

    private boolean isRealProductPage() {
        try {
            new WebDriverWait(driver, Duration.ofSeconds(8))
                    .until(ExpectedConditions.visibilityOfElementLocated(productTitle));
            return true;
        } catch (TimeoutException e) {
            return false;
        }
    }

    private void assertInStock() {
        if (isDisplayed(outOfStockBanner)) {
            String msg = "Product is out of stock: " + safeTitle();
            log.error(msg);
            throw new ProductUnavailableException(msg);
        }
    }

    private String safeTitle() {
        try {
            return textOf(productTitle);
        } catch (RuntimeException e) {
            return "(title unavailable)";
        }
    }

    public String captureProductName() {
        String name = textOf(productTitle);
        log.info("Captured product name: {}", name);
        return name;
    }

    public double captureProductPrice() {
        String rawPrice = textOf(productPrice);
        double price = ValidationUtils.parsePrice(rawPrice);
        log.info("Captured product price: {}", price);
        return price;
    }

    /** Flipkart's real product URLs carry the item id as a "pid" query parameter. */
    public String captureProductIdFromUrl() {
        String url = driver.getCurrentUrl();
        String marker = "pid=";
        int idx = url.indexOf(marker);
        if (idx == -1) {
            log.warn("Could not find pid= in URL '{}', falling back to full URL as id.", url);
            return url;
        }
        int end = url.indexOf('&', idx);
        return end == -1 ? url.substring(idx + marker.length()) : url.substring(idx + marker.length(), end);
    }

    public void addToCart() {
        assertInStock();
        click(addToCartButton);
        log.info("Clicked Add to cart.");
    }

    /**
     * Navigates to app.cart.url directly, rather than clicking an in-place "Go to
     * cart" link - that link only appears in a logged-OUT session; logged in, the
     * cart badge count increments but the button stays "Add to cart" with no
     * follow-up link to click at all. Direct navigation works either way.
     */
    public void goToCart() {
        driver.get(ConfigReader.get("app.cart.url"));
        log.info("Navigated directly to the cart page.");
    }

    /**
     * "Buy now" skips the cart entirely and goes straight to checkout for just this one
     * item/quantity - the direct route to a single-product order, as opposed to
     * addToCart() + CartPage.placeOrder() which involves the cart page in between.
     */
    public void buyNow() {
        assertInStock();
        WebElement button = clickable(buyNowButton);
        ((JavascriptExecutor) driver).executeScript("arguments[0].click();", button);
        log.info("Clicked Buy now.");
    }

    /**
     * Tries Buy now first; if it fails for any reason other than the product genuinely being
     * out of stock (a locator drift, a layout Flipkart is A/B-testing, an intermittent click
     * timeout), falls back to Add to cart for the SAME product rather than failing the whole
     * attempt outright - confirmed live during a demo run where Buy now intermittently timed
     * out waiting for its button to become clickable on a product that Add to cart, moments
     * later on the same page, handled cleanly. A genuine {@link ProductUnavailableException}
     * is not swallowed here: Add to cart would fail identically, so it is left to propagate to
     * the caller, which already has its own out-of-stock retry (searching another product).
     *
     * @return true if the purchase went through Buy now (flow goes straight to checkout, no
     *         cart page involved); false if it fell back to Add to cart (flow still needs to
     *         visit the cart page).
     */
    public boolean buyNowOrAddToCart() {
        try {
            buyNow();
            return true;
        } catch (ProductUnavailableException e) {
            throw e;
        } catch (RuntimeException buyNowFailure) {
            log.warn("Buy now failed ({}: {}), falling back to Add to cart for the same product.",
                    buyNowFailure.getClass().getSimpleName(), buyNowFailure.getMessage());
            addToCart();
            return false;
        }
    }
}
