package com.flipkart.automation.context;

import org.openqa.selenium.WebDriver;

/**
 * Shared, per-scenario state passed between step definition classes via
 * Cucumber-PicoContainer dependency injection (one instance per scenario,
 * discarded after). Carries the WebDriver plus data captured at one stage
 * of the flow (e.g. product price on the product page) so a later stage
 * (e.g. cart page) can validate against it.
 */
public class TestContext {

    private WebDriver driver;

    // Login
    private String loginIdentifier;
    private String requestedOtpAt;

    // Product / cart
    private String productName;
    private String productId;
    private double productPrice;
    private int productQuantity = 1;
    private double cartTotalBeforeDiscount;
    private double appliedDiscount;
    private boolean purchasedViaBuyNow;

    // Checkout
    private String selectedDeliveryAddress;
    private double orderSummaryTotal;

    // Payment / confirmation
    private boolean paymentSubmitted;
    private String orderId;
    private String orderStatus;
    private String orderTimestamp;

    public WebDriver getDriver() {
        return driver;
    }

    public void setDriver(WebDriver driver) {
        this.driver = driver;
    }

    public String getLoginIdentifier() {
        return loginIdentifier;
    }

    public void setLoginIdentifier(String loginIdentifier) {
        this.loginIdentifier = loginIdentifier;
    }

    public String getProductName() {
        return productName;
    }

    public void setProductName(String productName) {
        this.productName = productName;
    }

    public String getProductId() {
        return productId;
    }

    public void setProductId(String productId) {
        this.productId = productId;
    }

    public double getProductPrice() {
        return productPrice;
    }

    public void setProductPrice(double productPrice) {
        this.productPrice = productPrice;
    }

    public int getProductQuantity() {
        return productQuantity;
    }

    public void setProductQuantity(int productQuantity) {
        this.productQuantity = productQuantity;
    }

    public double getCartTotalBeforeDiscount() {
        return cartTotalBeforeDiscount;
    }

    public void setCartTotalBeforeDiscount(double cartTotalBeforeDiscount) {
        this.cartTotalBeforeDiscount = cartTotalBeforeDiscount;
    }

    public double getAppliedDiscount() {
        return appliedDiscount;
    }

    public void setAppliedDiscount(double appliedDiscount) {
        this.appliedDiscount = appliedDiscount;
    }

    public boolean isPurchasedViaBuyNow() {
        return purchasedViaBuyNow;
    }

    public void setPurchasedViaBuyNow(boolean purchasedViaBuyNow) {
        this.purchasedViaBuyNow = purchasedViaBuyNow;
    }

    public String getSelectedDeliveryAddress() {
        return selectedDeliveryAddress;
    }

    public void setSelectedDeliveryAddress(String selectedDeliveryAddress) {
        this.selectedDeliveryAddress = selectedDeliveryAddress;
    }

    public double getOrderSummaryTotal() {
        return orderSummaryTotal;
    }

    public void setOrderSummaryTotal(double orderSummaryTotal) {
        this.orderSummaryTotal = orderSummaryTotal;
    }

    public boolean isPaymentSubmitted() {
        return paymentSubmitted;
    }

    public void setPaymentSubmitted(boolean paymentSubmitted) {
        this.paymentSubmitted = paymentSubmitted;
    }

    public String getOrderId() {
        return orderId;
    }

    public void setOrderId(String orderId) {
        this.orderId = orderId;
    }

    public String getOrderStatus() {
        return orderStatus;
    }

    public void setOrderStatus(String orderStatus) {
        this.orderStatus = orderStatus;
    }

    public String getOrderTimestamp() {
        return orderTimestamp;
    }

    public void setOrderTimestamp(String orderTimestamp) {
        this.orderTimestamp = orderTimestamp;
    }
}
