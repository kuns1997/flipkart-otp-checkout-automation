# Flipkart OTP Checkout Automation

Selenium + Java + Cucumber end-to-end test automation for the Flipkart-style
purchase flow: **OTP-based login (via the Gmail API) -> product search ->
cart -> checkout -> dummy payment -> order confirmation**, with a
ChatGPT-powered diagnostic assistant wired into every failure path.

## Why a local sandbox app instead of production Flipkart

Production Flipkart has no test/sandbox payment gateway - a real order
requires a real payment. That makes a fully green "Payment Done" run
impossible to demonstrate against the live site, and its auto-generated,
frequently-rotated CSS classes make locators brittle regardless. `sandbox-app/`
is a small local Node/Express app (`sandbox-app/server.js`) that mirrors the
same login -> search -> product -> cart -> checkout -> payment ->
confirmation flow with stable element ids and a deterministic dummy-payment
outcome (a fixed test card number always succeeds, any other value fails
cleanly) - so the suite has a real target it can pass against end to end.
The framework is otherwise generic: point `app.base.url` at any site with
matching page structure (including real Flipkart, with updated locators) and
it will run the same way.

## Why OTP login via the Gmail API

Flipkart's login is OTP-only for many accounts, so a UI automation suite
that starts *after* login can't run unattended in CI - a human has to type
in the code every run. `GmailOtpReader` closes that gap: it reads the OTP
straight out of the inbox that receives it, via the Gmail API, so the whole
flow (login through payment confirmation) can run start-to-finish with no
manual step. The Gmail integration is real, not mocked: the sandbox app
sends the OTP email over real Gmail SMTP to the same account
`GmailOtpReader` reads from (a loopback), so this exercises the actual
OAuth + IMAP-search + regex-extraction path end to end.

## Project layout

```
src/test/java/com/flipkart/automation/
  config/           ConfigReader - loads config.properties, env-var overrides/secrets
  gmail/            GmailOtpReader - OAuth + Gmail search/read + waitForOtp polling
  exceptions/       OtpTimeoutException, GmailAuthenticationException, CheckoutException,
                     PaymentException, ProductUnavailableException
  chatbot/          ChatbotHelper - ChatGPT diagnostic escalation for failures
  context/          TestContext - per-scenario shared state (PicoContainer-injected)
  pages/            Page Object Models: LoginPage, ProductPage, CartPage, CheckoutPage,
                     PaymentPage, OrderConfirmationPage
  stepdefinitions/  LoginSteps, ProductAndCartSteps, CheckoutSteps, PaymentSteps
  hooks/            Hooks - WebDriver lifecycle, failure screenshots, chatbot escalation
  runners/          TestRunner - JUnit 5 platform suite entry point
  utils/            ValidationUtils, WaitUtils, RetryUtils
src/test/resources/
  config.properties.example   committed template (placeholders only)
  config.properties           gitignored, per-developer real values
  logback.xml
  features/
    login.feature
    flipkart_end_to_end_purchase.feature
```

## Setup

0. **Start the sandbox app** (needs Node.js 18+):
   ```
   cd sandbox-app
   npm install
   cp .env.example .env   # fill in GMAIL_APP_PASSWORD (see below)
   npm start              # serves http://localhost:4000/login
   ```
   `GMAIL_APP_PASSWORD` is a Google Account **App Password** (Google Account ->
   Security -> 2-Step Verification -> App passwords), separate from the OAuth
   client used by `GmailOtpReader` - it's only used for SMTP auth to send the
   OTP email. Never hardcode it; it's read from `sandbox-app/.env` (gitignored)
   or the environment.
1. **Java 17 + Maven**, then `mvn test` from the project root (with the
   sandbox running).
2. **Gmail OAuth credential**: in Google Cloud Console, create an OAuth
   Client of type "Desktop app", download its JSON, and save it as
   `gmail-oauth-credentials.json` at the project root (gitignored - never
   commit it). `GmailOtpReader` reads the client id/secret out of this file
   at runtime and runs the standard OAuth installed-app flow once; the
   resulting token is cached under `gmail-token-store/` (also gitignored)
   and silently refreshed by Google's own client library on every run after
   that - no manual token handling.
3. **Config**: copy `src/test/resources/config.properties.example` to
   `src/test/resources/config.properties` and fill in real values
   (`gmail.account`, `gmail.otp.sender.filter`, checkout/payment test data,
   etc.). This file is gitignored.
4. **ChatGPT chatbot**: set an `OPENAI_API_KEY` environment variable. The
   key name it reads from is itself just a name stored in config
   (`chatbot.api.key.env.var`) - the secret value never touches config.properties
   or the codebase. If unset, diagnostics are skipped (non-fatal).

Any `config.properties` key can also be overridden by an environment
variable of the same name, upper-cased with dots as underscores
(`gmail.account` -> `GMAIL_ACCOUNT`) - the mechanism `ConfigReader` uses to
resolve secrets without ever hardcoding them.

### Sandbox app reference

`sandbox-app/server.js` has a fixed, in-memory catalog:

| Product | Price | Stock |
|---|---|---|
| boAt Rockerz 255 Pro+ Bluetooth Headset | ₹1499 | in stock |
| Discontinued Test SKU 000000 | ₹999 | out of stock |

Dummy payment: card number `4111111111111111` always succeeds; any other
value fails with a "Payment Failed" banner and no order is created.
Pincode `000000` (or anything not 6 digits) is rejected as an invalid
delivery address. These are exactly the values the feature files and
`config.properties.example` use.

### Adjusting locators

`pages/*.java` currently targets `sandbox-app`'s stable element ids
(`#request-otp-btn`, `#add-to-cart-btn`, etc. - see the views under
`sandbox-app/views/`). To point this suite at real Flipkart instead, set
`app.base.url` accordingly and update these locators: Flipkart ships
auto-generated, frequently-rotated CSS class names, so **verify locators
against the live DOM via browser devtools** rather than assuming any
particular class name is stable.

## Data flow through a scenario

`TestContext` (one instance per scenario, injected via Cucumber-PicoContainer)
carries the WebDriver and every value captured at one stage that a later
stage needs to validate against:

```
ProductPage.captureProductPrice() --> TestContext.productPrice
                                            |
                                            v
CartPage.verifyProductDetails(expectedName, expectedPrice, expectedQty)
                                            |
                                            v
CheckoutPage.verifyOrderSummaryBeforePayment(unitPrice, qty, discount)
                                            |
                                            v
PaymentSteps: confirmed order amount == TestContext.orderSummaryTotal
```

## OTP polling logic

`GmailOtpReader.waitForOtp(senderFilter, timeoutSeconds)` polls every
`gmail.otp.poll.interval.seconds` (default 2s), searching Gmail for an
**unread** message from `senderFilter`, extracting the plain-text body, and
regex-matching a 4-6 digit code (`gmail.otp.regex`). Every attempt is
logged. On success the matched email is marked read so it isn't re-matched
by a later scenario. If no match arrives before `timeoutSeconds`, it throws
`OtpTimeoutException` with a clear message; `LoginSteps` catches this,
routes the failure to `ChatbotHelper.diagnose(...)`, logs the diagnosis, and
re-throws so the scenario fails loudly rather than hanging.

## Error handling

| Failure | Exception | Where caught | Chatbot escalation |
|---|---|---|---|
| OTP never arrives | `OtpTimeoutException` | `LoginSteps` | yes |
| Gmail OAuth/token failure | `GmailAuthenticationException` | `LoginSteps` | yes |
| Product out of stock | `ProductUnavailableException` | `ProductAndCartSteps` | yes |
| Cart/checkout data mismatch or missing element | `CheckoutException` | `CheckoutSteps` | yes |
| Payment not confirmed | `PaymentException` | `PaymentSteps` | yes |
| Any other scenario failure | - | `Hooks.tearDown` (backstop) | yes, + screenshot attached |

Payment submission (`PaymentPage.submitPaymentIdempotently`) guards against
duplicate orders: before each retry it checks whether the success banner is
already showing and skips re-clicking PAY if so, so a slow-but-successful
first attempt is never resubmitted.

## Chatbot integration

`ChatbotHelper.diagnose(scenarioName, failedStep, exception)` sends the
scenario, failing step text, exception type/message to ChatGPT (model
configurable via `chatbot.model`) and returns a short root-cause hypothesis
+ suggested fix, which is logged next to the failure (and, for
unclassified failures, attached to the Cucumber scenario report via
`Hooks`). A chatbot outage never fails the test itself - failures there
degrade to a static fallback message.

## Test scope

Positive and negative scenarios for every stage live in
`src/test/resources/features/`, tagged `@positive` / `@negative`:

- **login.feature**: successful OTP login; invalid-OTP rejection; OTP
  timeout when no matching email arrives.
- **flipkart_end_to_end_purchase.feature**: full successful purchase
  (login -> search -> cart -> checkout -> dummy payment -> confirmation);
  out-of-stock product halts cleanly; invalid delivery pincode is rejected;
  invalid dummy card is rejected with no order created; double-clicking
  PLACE ORDER does not create a duplicate order.

Run everything: `mvn test`. Run just one tag: add
`-Dcucumber.filter.tags="@positive"` (or `@negative`, `@login`, `@e2e`).

Payment uses Flipkart's own dummy/test payment fields only - no real
payment gateway is contacted anywhere in this suite.
