package com.flipkart.automation.chatbot;

import com.flipkart.automation.config.ConfigReader;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import okhttp3.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * ChatGPT-powered diagnostic assistant. This is the single escalation point
 * every failure path in the framework (OTP timeout, Gmail auth errors,
 * element-not-found, stale element, payment failures, assertion failures)
 * routes through: on failure, the calling code hands ChatbotHelper the
 * error context and it returns a plain-language root-cause hypothesis and
 * suggested fix, which gets logged next to the failure for the engineer
 * reviewing the run.
 *
 * <p>The API key is never hardcoded or stored in config.properties: only
 * the *name* of the environment variable holding it
 * ({@code chatbot.api.key.env.var} -> OPENAI_API_KEY) lives in config.
 * If that env var is unset, diagnosis is skipped (not fatal to the test run).
 */
public class ChatbotHelper {

    private static final Logger log = LoggerFactory.getLogger(ChatbotHelper.class);
    private static final Gson gson = new Gson();

    private final OkHttpClient httpClient;
    private final boolean enabled;

    public ChatbotHelper() {
        this.enabled = ConfigReader.getBoolean("chatbot.enabled");
        int timeoutSeconds = ConfigReader.getInt("chatbot.request.timeout.seconds");
        this.httpClient = new OkHttpClient.Builder()
                .connectTimeout(Duration.ofSeconds(timeoutSeconds))
                .readTimeout(Duration.ofSeconds(timeoutSeconds))
                .build();
    }

    /**
     * Sends a failure's context to ChatGPT and returns its diagnosis, or a
     * static fallback message if the chatbot is disabled, unconfigured, or
     * the API call itself fails - a chatbot outage must never fail the test
     * run, it only degrades the diagnostic message attached to the report.
     */
    public String diagnose(String scenarioName, String failedStep, Throwable error) {
        if (!enabled) {
            return "Chatbot diagnostics disabled (chatbot.enabled=false in config.properties).";
        }

        String apiKey;
        try {
            apiKey = ConfigReader.getSecretFromEnv("chatbot.api.key.env.var");
        } catch (IllegalStateException e) {
            log.warn("Chatbot diagnostics skipped: {}", e.getMessage());
            return "Chatbot diagnostics skipped: OPENAI_API_KEY environment variable is not set.";
        }

        String prompt = buildPrompt(scenarioName, failedStep, error);

        try {
            String diagnosis = callChatGpt(apiKey, prompt);
            log.info("Chatbot diagnosis for '{}' / step '{}':\n{}", scenarioName, failedStep, diagnosis);
            return diagnosis;
        } catch (IOException e) {
            log.warn("Chatbot diagnostic call failed (non-fatal, test result unaffected): {}", e.getMessage());
            return "Chatbot diagnostics unavailable: " + e.getMessage();
        }
    }

    /** Free-form Q&A entry point for ad-hoc troubleshooting questions during test development/debugging. */
    public String ask(String question) {
        if (!enabled) {
            return "Chatbot diagnostics disabled.";
        }
        try {
            String apiKey = ConfigReader.getSecretFromEnv("chatbot.api.key.env.var");
            return callChatGpt(apiKey, question);
        } catch (IllegalStateException | IOException e) {
            log.warn("Chatbot query failed: {}", e.getMessage());
            return "Chatbot unavailable: " + e.getMessage();
        }
    }

    private String buildPrompt(String scenarioName, String failedStep, Throwable error) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are assisting a QA engineer debugging a Selenium + Cucumber test automation failure ")
                .append("for a Flipkart checkout end-to-end test.\n\n")
                .append("Scenario: ").append(scenarioName).append("\n")
                .append("Failed step: ").append(failedStep).append("\n")
                .append("Exception type: ").append(error.getClass().getSimpleName()).append("\n")
                .append("Exception message: ").append(error.getMessage()).append("\n\n")
                .append("Common causes in this framework include: stale element references, ")
                .append("locator/UI changes on the page, OTP email not arriving or Gmail API auth/token ")
                .append("expiry, checkout/payment page timing issues, or out-of-stock products mid-flow.\n\n")
                .append("In 3-5 concise bullet points, give the most likely root cause and a concrete next step ")
                .append("to fix or work around it.");
        return sb.toString();
    }

    private String callChatGpt(String apiKey, String prompt) throws IOException {
        String model = ConfigReader.get("chatbot.model");
        String url = ConfigReader.get("chatbot.api.base.url");

        JsonObject userMessage = new JsonObject();
        userMessage.addProperty("role", "user");
        userMessage.addProperty("content", prompt);

        JsonArray messages = new JsonArray();
        messages.add(userMessage);

        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        body.add("messages", messages);
        body.addProperty("temperature", 0.2);

        RequestBody requestBody = RequestBody.create(gson.toJson(body), MediaType.get("application/json"));
        Request request = new Request.Builder()
                .url(url)
                .addHeader("Authorization", "Bearer " + apiKey)
                .addHeader("Content-Type", "application/json")
                .post(requestBody)
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new IOException("ChatGPT API returned HTTP " + response.code());
            }
            JsonObject json = gson.fromJson(response.body().string(), JsonObject.class);
            return json.getAsJsonArray("choices")
                    .get(0).getAsJsonObject()
                    .getAsJsonObject("message")
                    .get("content").getAsString()
                    .trim();
        }
    }
}
