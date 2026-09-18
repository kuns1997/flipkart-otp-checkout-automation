package com.flipkart.automation.gmail;

import com.flipkart.automation.config.ConfigReader;
import com.flipkart.automation.exceptions.GmailAuthenticationException;
import com.flipkart.automation.exceptions.OtpTimeoutException;
import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow;
import com.google.api.client.googleapis.auth.oauth2.GoogleClientSecrets;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.util.store.FileDataStoreFactory;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.GmailScopes;
import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the latest OTP delivered by email via the Gmail API. This is the
 * headless, CI-friendly OTP retrieval mechanism - it needs no browser tab
 * and no interactive Gmail session, only a one-time OAuth consent. See
 * {@link GmailTabOtpReader} for the alternative, browser-tab-based
 * mechanism (drives Gmail's web UI in a second tab of the same browser);
 * which one LoginSteps uses is chosen by {@code otp.retrieval.method} in
 * config.properties ("api" or "tab").
 *
 * <p>Authentication is OAuth 2.0 (installed-app flow). The OAuth *client*
 * id/secret come from a Google Cloud "Desktop app" credential downloaded as
 * a JSON file (path configured by {@code gmail.oauth.credentials.file},
 * gitignored - see config.properties.example). On first run this opens a
 * consent screen once; the resulting refresh token is cached on disk under
 * {@code gmail.oauth.tokens.directory} by Google's own
 * {@link FileDataStoreFactory}, which transparently refreshes the access
 * token on every subsequent call - no manual token handling is needed here,
 * and nothing is ever hardcoded in source.
 *
 * <p>Scope is read-only ({@link GmailScopes#GMAIL_READONLY}): this class
 * only ever reads mail, never sends or modifies it.
 */
public class GmailOtpReader {

    private static final Logger log = LoggerFactory.getLogger(GmailOtpReader.class);
    private static final JsonFactoryHolder JSON_FACTORY = new JsonFactoryHolder();
    private static final String APPLICATION_NAME = "Flipkart OTP Checkout Automation";

    private final Gmail gmailService;

    public GmailOtpReader() {
        this.gmailService = buildGmailService();
    }

    /**
     * Polls Gmail every {@code pollIntervalSeconds} for an unread message from
     * {@code senderFilter} containing an OTP, until one is found or
     * {@code timeoutSeconds} elapses.
     *
     * @param senderFilter   sender address/domain to filter on (e.g. "noreply@flipkart.com")
     * @param timeoutSeconds maximum time to keep polling before giving up
     * @return the extracted OTP code
     * @throws OtpTimeoutException if no matching OTP arrives before the timeout
     */
    public String waitForOtp(String senderFilter, int timeoutSeconds) {
        int pollIntervalSeconds = ConfigReader.getInt("gmail.otp.poll.interval.seconds");
        long deadline = System.currentTimeMillis() + (timeoutSeconds * 1000L);
        // Backdated well beyond simple clock skew: LoginPage.requestOtp() itself waits
        // several seconds AFTER the actual email-triggering click (for Flipkart's
        // two-step Continue/verification-type transition) before returning, so the
        // real send can predate this call by that much plus normal delivery latency.
        // Too tight a buffer here rejects a genuinely fresh, correct OTP as "stale".
        long earliestAcceptableMillis = System.currentTimeMillis() - Duration.ofSeconds(60).toMillis();
        int attempt = 0;

        while (System.currentTimeMillis() < deadline) {
            attempt++;
            log.info("Polling Gmail for OTP (attempt {}), sender filter='{}'", attempt, senderFilter);
            try {
                String otp = fetchLatestOtp(senderFilter, earliestAcceptableMillis);
                if (otp != null) {
                    log.info("OTP found on attempt {}: {} digits", attempt, otp.length());
                    return otp;
                }
                log.debug("Attempt {}: no matching OTP email yet.", attempt);
            } catch (IOException e) {
                log.warn("Attempt {}: Gmail API call failed, will retry - {}", attempt, e.getMessage());
            }

            sleep(pollIntervalSeconds);
        }

        String message = String.format(
                "Timed out after %d seconds waiting for an OTP email from '%s' (%d polling attempts).",
                timeoutSeconds, senderFilter, attempt);
        log.error(message);
        throw new OtpTimeoutException(message);
    }

    /**
     * Searches for the latest unread email matching {@code senderFilter}, extracts
     * the body, and regex-matches a 4-6 digit OTP.
     *
     * @param earliestAcceptableMillis messages older than this (epoch millis) are ignored -
     *                                  guards against matching a stale unread OTP email left
     *                                  over from an earlier request in the same inbox, which
     *                                  Gmail's own "newer_than:" search operator (minute
     *                                  granularity only) cannot reliably rule out
     * @return the OTP string, or null if no matching/unread/fresh-enough email or no OTP pattern found
     */
    public String fetchLatestOtp(String senderFilter, long earliestAcceptableMillis) throws IOException {
        String query = buildSearchQuery(senderFilter);
        List<Message> messages = gmailService.users().messages()
                .list("me")
                .setQ(query)
                .setMaxResults(5L)
                .execute()
                .getMessages();

        if (messages == null || messages.isEmpty()) {
            return null;
        }

        // Results are newest-first; take the most recent unread match.
        Message latest = gmailService.users().messages()
                .get("me", messages.get(0).getId())
                .setFormat("full")
                .execute();

        if (latest.getInternalDate() != null && latest.getInternalDate() < earliestAcceptableMillis) {
            log.debug("Newest matching email ({}) predates this request - treating as not-yet-arrived, not a match.",
                    latest.getId());
            return null;
        }

        // The subject line ("532854 is your verification code for secure access") is tried
        // first: it is short, consistently formatted, and has no other numbers to collide
        // with. The body is a fallback only - it can contain unrelated numbers (order refs,
        // validity durations, support numbers, etc.) that the regex could match instead of
        // the real code, silently extracting a wrong (but well-formed) 4-6 digit number.
        String subject = headerValue(latest.getPayload(), "Subject");
        String otp = subject != null ? extractOtp(subject) : null;

        if (otp == null) {
            String body = extractPlainTextBody(latest);
            if (body == null || body.isBlank()) {
                log.debug("Matched email {} had no extractable subject or plain-text body.", latest.getId());
                return null;
            }
            otp = extractOtp(body);
        }

        if (otp != null) {
            // Mark as read so subsequent polls / scenarios don't re-match the same email.
            markAsRead(latest.getId());
        }
        return otp;
    }

    private String buildSearchQuery(String senderFilter) {
        String subjectFilter = ConfigReader.get("gmail.otp.subject.filter", "");
        // "newer_than" guards against matching a stale unread OTP email left over from an
        // earlier request in the same inbox (a real risk in a suite that requests many OTPs
        // across a session) - without it, a leftover unread email can be matched instantly,
        // well before the genuinely fresh one has even arrived.
        StringBuilder q = new StringBuilder("is:unread from:").append(senderFilter)
                .append(" newer_than:").append(ConfigReader.get("gmail.otp.freshness.window", "5m"));
        if (!subjectFilter.isBlank()) {
            q.append(" subject:").append(subjectFilter);
        }
        return q.toString();
    }

    private String extractOtp(String emailBody) {
        String regex = ConfigReader.get("gmail.otp.regex", "\\b(\\d{4,6})\\b");
        Pattern pattern = Pattern.compile(regex);
        Matcher matcher = pattern.matcher(emailBody);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return null;
    }

    private String extractPlainTextBody(Message message) {
        MessagePart payload = message.getPayload();
        if (payload == null) {
            return null;
        }
        String direct = decodeBodyData(payload);
        if (direct != null) {
            return direct;
        }
        if (payload.getParts() != null) {
            for (MessagePart part : payload.getParts()) {
                if ("text/plain".equalsIgnoreCase(part.getMimeType())) {
                    String decoded = decodeBodyData(part);
                    if (decoded != null) {
                        return decoded;
                    }
                }
            }
            // Fall back to any part with body data (e.g. text/html) if no plain-text part exists.
            for (MessagePart part : payload.getParts()) {
                String decoded = decodeBodyData(part);
                if (decoded != null) {
                    return decoded;
                }
            }
        }
        return null;
    }

    private String decodeBodyData(MessagePart part) {
        if (part.getBody() == null || part.getBody().getData() == null) {
            return null;
        }
        byte[] decoded = Base64.getUrlDecoder().decode(part.getBody().getData());
        return new String(decoded, java.nio.charset.StandardCharsets.UTF_8);
    }

    private void markAsRead(String messageId) {
        try {
            gmailService.users().messages()
                    .modify("me", messageId, new com.google.api.services.gmail.model.ModifyMessageRequest()
                            .setRemoveLabelIds(Collections.singletonList("UNREAD")))
                    .execute();
        } catch (IOException e) {
            log.warn("Could not mark message {} as read (non-fatal): {}", messageId, e.getMessage());
        }
    }

    private void sleep(int seconds) {
        try {
            Thread.sleep(seconds * 1000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while polling for OTP", e);
        }
    }

    private Gmail buildGmailService() {
        try {
            final NetHttpTransport httpTransport = GoogleNetHttpTransport.newTrustedTransport();
            Credential credential = authorize(httpTransport);
            return new Gmail.Builder(httpTransport, JSON_FACTORY.get(), credential)
                    .setApplicationName(APPLICATION_NAME)
                    .build();
        } catch (GeneralSecurityException | IOException e) {
            throw new GmailAuthenticationException("Failed to initialize Gmail API client", e);
        }
    }

    /**
     * Runs the OAuth installed-app flow. GoogleAuthorizationCodeFlow + FileDataStoreFactory
     * handle refresh-token persistence and silent access-token refresh automatically on every
     * subsequent call - no manual refresh logic is needed here.
     */
    private Credential authorize(NetHttpTransport httpTransport) {
        try {
            String credentialsPath = ConfigReader.get("gmail.oauth.credentials.file");
            String tokensDirectory = ConfigReader.get("gmail.oauth.tokens.directory");

            try (InputStreamReader reader = new InputStreamReader(new FileInputStream(credentialsPath))) {
                GoogleClientSecrets clientSecrets = GoogleClientSecrets.load(JSON_FACTORY.get(), reader);

                GoogleAuthorizationCodeFlow flow = new GoogleAuthorizationCodeFlow.Builder(
                        httpTransport, JSON_FACTORY.get(), clientSecrets,
                        Collections.singletonList(GmailScopes.GMAIL_READONLY))
                        .setDataStoreFactory(new FileDataStoreFactory(new File(tokensDirectory)))
                        .setAccessType("offline")
                        .build();

                // No fixed port: this credential's redirect_uris is "http://localhost" with no port,
                // which is how Google issues "Desktop app" OAuth clients - LocalServerReceiver picks
                // any free local port at runtime and it is accepted.
                LocalServerReceiver receiver = new LocalServerReceiver.Builder().build();
                String expectedAccount = ConfigReader.get("gmail.account");
                Credential credential = new AuthorizationCodeInstalledApp(flow, receiver)
                        .authorize(expectedAccount);
                log.info("Gmail OAuth authorization successful for account configured in config.properties.");
                return credential;
            }
        } catch (IOException e) {
            throw new GmailAuthenticationException(
                    "Gmail OAuth authentication failed. Verify gmail.oauth.credentials.file in config.properties " +
                            "points at a valid OAuth client JSON downloaded from Google Cloud Console.", e);
        }
    }

    /** Lazily builds the JSON factory once; avoids static-init ordering issues with checked exceptions. */
    private static final class JsonFactoryHolder {
        private final GsonFactory instance = GsonFactory.getDefaultInstance();

        GsonFactory get() {
            return instance;
        }
    }

    /** Reads one header value (e.g. "Subject") off a message payload, without decoding its body. */
    private String headerValue(MessagePart payload, String name) {
        if (payload.getHeaders() == null) {
            return null;
        }
        for (MessagePartHeader header : payload.getHeaders()) {
            if (name.equalsIgnoreCase(header.getName())) {
                return header.getValue();
            }
        }
        return null;
    }
}
