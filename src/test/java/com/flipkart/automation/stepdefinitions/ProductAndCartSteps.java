package com.flipkart.automation.stepdefinitions;

import com.flipkart.automation.chatbot.ChatbotHelper;
import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.context.TestContext;
import com.flipkart.automation.exceptions.ProductUnavailableException;
import com.flipkart.automation.pages.CartPage;
import com.flipkart.automation.pages.ProductPage;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.junit.jupiter.api.Assertions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ProductAndCartSteps {

    private static final Logger log = LoggerFactory.getLogger(ProductAndCartSteps.class);

    private final TestContext testContext;
    private final ChatbotHelper chatbotHelper;
    private ProductPage productPage;
    private CartPage cartPage;
    private int cartCountBeforeAdd;

    public ProductAndCartSteps(TestContext testContext) {
        this.testContext = testContext;
        this.chatbotHelper = new ChatbotHelper();
    }

    private ProductPage productPage() {
        if (productPage == null) {
            productPage = new ProductPage(testContext.getDriver());
        }
        return productPage;
    }

    private CartPage cartPage() {
        if (cartPage == null) {
            cartPage = new CartPage(testContext.getDriver());
        }
        return cartPage;
    }

    /**
     * Clears any stray items already in the cart before the scenario adds its
     * own - real Flipkart cart state persists on the account across runs (a
     * prior interrupted run's item does not disappear on its own), and a
     * leftover item would break the single-product/single-quantity
     * assertions this project scopes itself to.
     */
    @Given("my cart is empty")
    public void my_cart_is_empty() {
        cartPage().open(ConfigReader.get("app.cart.url"));
        cartPage().clearCart();
        log.info("Cart confirmed empty before adding this scenario's product.");
    }

    /**
     * Shuffles product.search.terms (comma-separated in config.properties) and tries
     * each in turn until one is actually in stock, instead of picking one at random
     * and simply failing if that one happens to be out of stock - real Flipkart
     * inventory changes between runs (confirmed live: the same term went from in
     * stock to out of stock within the same testing session), so a single random
     * pick with no fallback is itself a flakiness risk.
     */
    @Given("I search for a randomly selected in-stock product and open the first result")
    public void i_search_for_a_randomly_selected_in_stock_product_and_open_the_first_result() {
        List<String> candidates = new ArrayList<>(Arrays.stream(ConfigReader.get("product.search.terms").split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList());
        Collections.shuffle(candidates);

        ProductUnavailableException lastFailure = null;
        for (String searchTerm : candidates) {
            log.info("Trying search term: '{}'", searchTerm);
            try {
                productPage().searchAndOpenProduct(searchTerm);
                log.info("'{}' is in stock - proceeding with this product.", searchTerm);
                return;
            } catch (ProductUnavailableException e) {
                log.warn("'{}' is out of stock, trying the next candidate: {}", searchTerm, e.getMessage());
                lastFailure = e;
            }
        }

        String message = "All " + candidates.size() + " candidates in product.search.terms are currently out of " +
                "stock: " + String.join(", ", candidates);
        log.error(message);
        log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                "Product selection", "I search for a randomly selected in-stock product and open the first result", lastFailure));
        throw new ProductUnavailableException(message);
    }

    @Given("I search for {string} and open the first product")
    public void i_search_for_and_open_the_first_product(String searchTerm) {
        try {
            productPage().searchAndOpenProduct(searchTerm);
        } catch (ProductUnavailableException e) {
            log.error("Product unavailable during search/open: {}", e.getMessage());
            log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "Product selection", "I search for and open the first product", e));
            throw e;
        }
    }

    @When("I capture the product details and add it to the cart")
    public void i_capture_the_product_details_and_add_it_to_the_cart() {
        testContext.setProductName(productPage().captureProductName());
        testContext.setProductPrice(productPage().captureProductPrice());
        testContext.setProductId(productPage().captureProductIdFromUrl());
        testContext.setProductQuantity(1);

        try {
            productPage().addToCart();
        } catch (ProductUnavailableException e) {
            log.error("Product went out of stock while adding to cart: {}", e.getMessage());
            log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "Add to cart", "I capture the product details and add it to the cart", e));
            throw e;
        }
        log.info("Captured product: id={}, name={}, price={}",
                testContext.getProductId(), testContext.getProductName(), testContext.getProductPrice());
    }

    @And("I go to the cart page")
    public void i_go_to_the_cart_page() {
        productPage().goToCart();
    }

    /**
     * Buy now skips the cart and goes straight to checkout for this one item; if it fails
     * (locator drift, an A/B-tested layout, an intermittent click timeout) this falls back to
     * Add to cart for the SAME product instead of failing the scenario outright. A genuine
     * out-of-stock exception is not swallowed here - it propagates so the existing
     * product-level retry (searching another candidate) can take over.
     */
    @When("I buy the product via Buy Now, falling back to Add to cart if needed")
    public void i_buy_the_product_via_buy_now_falling_back_to_add_to_cart_if_needed() {
        testContext.setProductName(productPage().captureProductName());
        testContext.setProductPrice(productPage().captureProductPrice());
        testContext.setProductId(productPage().captureProductIdFromUrl());
        testContext.setProductQuantity(1);

        try {
            boolean purchasedViaBuyNow = productPage().buyNowOrAddToCart();
            testContext.setPurchasedViaBuyNow(purchasedViaBuyNow);
            log.info("Purchased via {}", purchasedViaBuyNow ? "Buy Now (skips cart)" : "Add to cart");
        } catch (ProductUnavailableException e) {
            log.error("Product unavailable via both Buy Now and Add to cart: {}", e.getMessage());
            log.error("Chatbot diagnosis:\n{}", chatbotHelper.diagnose(
                    "Buy Now / Add to cart", "I buy the product via Buy Now, falling back to Add to cart if needed", e));
            throw e;
        }
    }

    /** No-op when Buy Now already carried the flow straight to checkout, since there is no cart to visit. */
    @And("I go to the cart page if the purchase did not already go through Buy Now")
    public void i_go_to_the_cart_page_if_the_purchase_did_not_already_go_through_buy_now() {
        if (testContext.isPurchasedViaBuyNow()) {
            log.info("Skipping cart page navigation - Buy Now already took the flow straight to checkout.");
            return;
        }
        productPage().goToCart();
    }

    @Then("the cart should show the product with correct price and quantity")
    public void the_cart_should_show_the_product_with_correct_price_and_quantity() {
        cartPage().verifyProductDetails(
                testContext.getProductName(), testContext.getProductPrice(), testContext.getProductQuantity());
    }

    @And("the cart count should reflect {int} item(s)")
    public void the_cart_count_should_reflect_items(int expectedCount) {
        int actualCount = cartPage().readCartCount();
        Assertions.assertEquals(expectedCount, actualCount,
                "Cart count badge did not reflect the expected number of items.");
    }

    @And("I record the cart total before checkout")
    public void i_record_the_cart_total_before_checkout() {
        testContext.setCartTotalBeforeDiscount(cartPage().readOrderTotal());
        log.info("Recorded cart total before checkout: {}", testContext.getCartTotalBeforeDiscount());
    }

    @When("I proceed to place the order from the cart")
    public void i_proceed_to_place_the_order_from_the_cart() {
        cartPage().placeOrder();
    }

    // ---------------------------------------------------------------
    // Negative scenarios
    // ---------------------------------------------------------------

    private boolean productUnavailableDetected;

    @Given("I search for the out-of-stock product {string}")
    public void i_search_for_the_out_of_stock_product(String searchTerm) {
        try {
            productPage().searchAndOpenProduct(searchTerm);
        } catch (ProductUnavailableException e) {
            productUnavailableDetected = true;
            log.info("Correctly detected out-of-stock product on open: {}", e.getMessage());
        }
    }

    @When("I attempt to add the out-of-stock product to the cart")
    public void i_attempt_to_add_the_out_of_stock_product_to_the_cart() {
        if (productUnavailableDetected) {
            // Already halted at open-product stage; nothing further to attempt.
            return;
        }
        try {
            productPage().addToCart();
        } catch (ProductUnavailableException e) {
            productUnavailableDetected = true;
            log.info("Correctly detected out-of-stock product on add-to-cart: {}", e.getMessage());
        }
    }

    @Then("the automation should halt with a clear out-of-stock error")
    public void the_automation_should_halt_with_a_clear_out_of_stock_error() {
        Assertions.assertTrue(productUnavailableDetected,
                "Expected ProductUnavailableException to be raised for an out-of-stock product.");
    }

    @When("I click place order twice in quick succession")
    public void i_click_place_order_twice_in_quick_succession() {
        cartPage().placeOrder();
        try {
            cartPage().placeOrder();
            log.warn("Second PLACE ORDER click did not throw - verify manually that only one order was created.");
        } catch (RuntimeException e) {
            log.info("Second PLACE ORDER click correctly had no effect (page had already navigated on): {}",
                    e.getMessage());
        }
    }
}
