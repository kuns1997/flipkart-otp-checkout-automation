package com.flipkart.automation.api;

import com.flipkart.automation.exceptions.PaymentException;
import okhttp3.Cookie;
import okhttp3.CookieJar;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Thin HTTP client for the payment sandbox's own routes (sandbox-app/server.js),
 * used to exercise its business rules - valid-card success, invalid-card
 * rejection, the server-side idempotency guard, and session-gated confirmation
 * access - directly over HTTP, independent of the Selenium/UI layer that
 * {@link com.flipkart.automation.pages.PaymentPage} drives.
 *
 * <p>One instance = one browser-like session: express-session issues a cookie
 * on the first response, and the in-memory {@link CookieJar} below replays it
 * on every subsequent call so the server's session-scoped idempotency guard
 * (one order per session) behaves the same way it would for a real browser.
 * A fresh instance per scenario means scenarios never see each other's orders.
 */
public class PaymentApiClient {

    private final String baseHost;
    private final OkHttpClient httpClient;

    public PaymentApiClient(String baseHost) {
        this.baseHost = baseHost.endsWith("/") ? baseHost.substring(0, baseHost.length() - 1) : baseHost;
        Map<String, List<Cookie>> cookieStore = new HashMap<>();
        CookieJar cookieJar = new CookieJar() {
            @Override
            public void saveFromResponse(HttpUrl url, List<Cookie> cookies) {
                cookieStore.put(url.host(), cookies);
            }

            @Override
            public List<Cookie> loadForRequest(HttpUrl url) {
                return cookieStore.getOrDefault(url.host(), new ArrayList<>());
            }
        };
        this.httpClient = new OkHttpClient.Builder()
                .cookieJar(cookieJar)
                .followRedirects(false)
                .build();
    }

    /** GET /payment - also what establishes this instance's session cookie, same as a real browser's first hit. */
    public ApiResponse getPaymentPage(double amount, String productName, String addressSummary) {
        HttpUrl url = HttpUrl.parse(baseHost + "/payment").newBuilder()
                .addQueryParameter("amount", String.valueOf(amount))
                .addQueryParameter("productName", productName)
                .addQueryParameter("addressSummary", addressSummary)
                .build();
        return execute(new Request.Builder().url(url).get().build());
    }

    /** POST /payment/submit - the card-validation + order-creation + idempotency-guard endpoint. */
    public ApiResponse submitPayment(double amount, String productName, String addressSummary, String cardNumber) {
        FormBody form = new FormBody.Builder()
                .add("amount", String.valueOf(amount))
                .add("productName", productName)
                .add("addressSummary", addressSummary)
                .add("nameOnCard", "Test User")
                .add("cardNumber", cardNumber)
                .add("cvv", "123")
                .add("expiry", "12/29")
                .build();
        Request request = new Request.Builder()
                .url(baseHost + "/payment/submit")
                .post(form)
                .build();
        return execute(request);
    }

    /** GET /confirmation - 200 with the order if this session has one, 404 ("No order in this session") if not. */
    public ApiResponse getConfirmation() {
        return execute(new Request.Builder().url(baseHost + "/confirmation").get().build());
    }

    /** POST /payment/submit with the cardNumber field omitted entirely, not just blank - a stricter negative case than a wrong-but-present number. */
    public ApiResponse submitPaymentMissingCardNumber(double amount, String productName, String addressSummary) {
        FormBody form = new FormBody.Builder()
                .add("amount", String.valueOf(amount))
                .add("productName", productName)
                .add("addressSummary", addressSummary)
                .add("nameOnCard", "Test User")
                .add("cvv", "123")
                .add("expiry", "12/29")
                .build();
        return execute(new Request.Builder().url(baseHost + "/payment/submit").post(form).build());
    }

    /** GET / - expected to redirect straight to /payment. */
    public ApiResponse getRoot() {
        return execute(new Request.Builder().url(baseHost + "/").get().build());
    }

    private ApiResponse execute(Request request) {
        try (Response response = httpClient.newCall(request).execute()) {
            String body = response.body() != null ? response.body().string() : "";
            String location = response.header("Location");
            return new ApiResponse(response.code(), location, body);
        } catch (IOException e) {
            throw new PaymentException(
                    "Payment API call failed (is the sandbox app running? see sandbox-app/README): " + e.getMessage(), e);
        }
    }
}
