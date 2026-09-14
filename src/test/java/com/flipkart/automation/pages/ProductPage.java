package com.flipkart.automation.pages;

import com.flipkart.automation.exceptions.ProductUnavailableException;
import com.flipkart.automation.utils.ValidationUtils;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Search results + product detail pages of the sandbox app: search, open a product, capture id/price, add to cart. */
public class ProductPage extends BasePage {

    private static final Logger log = LoggerFactory.getLogger(ProductPage.class);

    private final By searchBox = By.id("search-box");
    private final By searchSubmit = By.id("search-btn");
    private final By firstSearchResult = By.cssSelector("a.result-link");
    private final By productTitle = By.id("product-title");
    private final By productPrice = By.id("product-price");
    private final By outOfStockBanner = By.id("out-of-stock");
    private final By addToCartButton = By.id("add-to-cart-btn");
    private final By goToCartAfterAdd = By.id("go-to-cart-btn");

    public ProductPage(WebDriver driver) {
        super(driver);
    }

    public void searchAndOpenProduct(String searchTerm) {
        type(searchBox, searchTerm);
        click(searchSubmit);
        click(firstSearchResult);
        log.info("Opened product detail page for search term '{}'", searchTerm);
        assertInStock();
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

    /** The sandbox exposes the product id directly in the URL path (/product/{id}). */
    public String captureProductIdFromUrl() {
        String url = driver.getCurrentUrl();
        String marker = "/product/";
        int idx = url.indexOf(marker);
        if (idx == -1) {
            log.warn("Could not find /product/ in URL '{}', falling back to full URL as id.", url);
            return url;
        }
        String rest = url.substring(idx + marker.length());
        int end = rest.indexOf('?');
        return end == -1 ? rest : rest.substring(0, end);
    }

    public void addToCart() {
        assertInStock();
        click(addToCartButton);
        log.info("Clicked ADD TO CART.");
    }

    public void goToCart() {
        click(goToCartAfterAdd);
    }
}
