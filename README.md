# Flipkart OTP Checkout Automation

Selenium + Java + Cucumber end-to-end test automation for the Flipkart
purchase flow: **OTP-based login on real Flipkart -> product search ->
cart -> checkout -> dummy payment -> order confirmation**, with a
ChatGPT-powered diagnostic assistant wired into every failure path.

## Why real Flipkart for login/search/cart/checkout, but a local sandbox for payment

Production Flipkart has no test/sandbox payment gateway - a real order
requires a real card charge. So this suite runs login, product search,
cart, and checkout/address against the **real** `flipkart.com` (locators
were captured by live-driving a real browser through each screen - see
"Adjusting locators" below), and only at the payment step deliberately
navigates away to a small local dummy-payment simulator
(`sandbox-app/`, Node/Express) instead of submitting a card to Flipkart's
actual payment processor. The sandbox's card number `4111111111111111`
always succeeds; anything else fails cleanly with no order created -
giving the suite a deterministic "Payment Done" outcome to assert against,
which is otherwise impossible to demonstrate against a real e-commerce
site.

## OTP retrieval: two independent mechanisms

Flipkart's login is OTP-only for accounts using its "Use Email-ID" login
path, so a UI suite that starts *after* login can't run unattended - a
human has to type in the code every run. Two independent ways to close
that gap are provided; `otp.retrieval.method` in config.properties picks
one:

- **`api`** (default) - `GmailOtpReader`: headless, uses the Gmail API
  with its own one-time OAuth consent (a Google Cloud "Desktop app"
  credential - see Setup below). No browser tab, no interactive Gmail
  session needed at run time. CI-friendly.
- **`tab`** - `GmailTabOtpReader`: opens Gmail's web UI in a second tab
  of the *same* browser Selenium is already driving, searches for the
  OTP email, opens it, and reads the code straight off the rendered
  page - then closes that tab and switches back. This needs Chrome
  launched against a profile directory (`chrome.user.data.dir`) that has
  already been **manually signed into Gmail once** - see "Gmail tab OTP
  setup" below.

Both read from a real inbox, not a mock - whichever Flipkart account you
configure (`gmail.account`) needs an actual OTP-by-email login to work
against.

## Project layout

```
src/test/java/com/flipkart/automation/
  config/           ConfigReader - loads config.properties, env-var overrides/secrets
  gmail/            GmailOtpReader (Gmail API + OAuth) and
                     GmailTabOtpReader (drives Gmail's web UI in a second tab)
  exceptions/       OtpTimeoutException, GmailAuthenticationException, CheckoutException,
                     PaymentException, ProductUnavailableException
  chatbot/          ChatbotHelper - ChatGPT diagnostic escalation for failures
  context/          TestContext - per-scenario shared state (PicoContainer-injected)
  pages/            Page Object Models: LoginPage, ProductPage, CartPage (real Flipkart),
                     CheckoutPage (WIP, see below), PaymentPage, OrderConfirmationPage (sandbox)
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
sandbox-app/        local dummy payment gateway simulator (Node/Express) - payment step only
```

## Current status / known gaps

`LoginPage`, `ProductPage`, and `CartPage` locators were captured by
live-driving a real browser through real Flipkart (search, product detail,
add-to-cart, cart, and triggering the login modal from "Place Order" all
confirmed working). `CheckoutPage` still has placeholder locators from an
earlier design and has **not yet** been updated against real Flipkart's
post-login address/order-summary screen - completing a real login was
blocked mid-session on manually relaying OTP codes (see "OTP retrieval"
above). Treat `CheckoutPage` as the next thing to live-verify before
trusting the full `@positive @smoke` end-to-end scenario.

## Setup

0. **Start the sandbox app** (needs Node.js 18+) - payment step only:
   ```
   cd sandbox-app
   npm install
   cp .env.example .env
   npm start              # serves http://localhost:4000/payment
   ```
1. **Java 17+ and Maven**, then `mvn test` from the project root (with the
   sandbox running).
2. **Config**: copy `src/test/resources/config.properties.example` to
   `src/test/resources/config.properties` and fill in real values. This
   file is gitignored.
3. **Pick an OTP mechanism** (`otp.retrieval.method`):
   - `api`: in Google Cloud Console, create an OAuth Client of type
     "Desktop app", download its JSON, save it as
     `gmail-oauth-credentials.json` at the project root (gitignored -
     never commit it). `GmailOtpReader` reads the client id/secret out of
     this file at runtime and runs the OAuth installed-app flow once; the
     resulting token is cached under `gmail-token-store/` (also
     gitignored) and silently refreshed on every subsequent run.
   - `tab`: see "Gmail tab OTP setup" immediately below.
4. **ChatGPT chatbot**: set an `OPENAI_API_KEY` environment variable. The
   key name it reads from is itself just a name stored in config
   (`chatbot.api.key.env.var`) - the secret value never touches
   config.properties or the codebase. If unset, diagnostics are skipped
   (non-fatal).

Any `config.properties` key can also be overridden by an environment
variable of the same name, upper-cased with dots as underscores
(`gmail.account` -> `GMAIL_ACCOUNT`) - the mechanism `ConfigReader` uses to
resolve secrets without ever hardcoding them.

### Gmail tab OTP setup (only needed for `otp.retrieval.method=tab`)

`GmailTabOtpReader` opens `gmail.tab.inbox.url` in a second browser tab and
expects the inbox to already be loaded - a fresh WebDriver profile has no
saved Google session, so without this setup it just shows a sign-in page
and the suite fails fast with a clear `GmailAuthenticationException`
rather than a confusing timeout.

1. Pick (or create) a dedicated local directory to serve as a Chrome
   profile solely for this automation, e.g. `C:\selenium-chrome-profile`.
   Set `chrome.user.data.dir` in config.properties to that path.
2. Launch Chrome yourself, manually, pointed at that same directory:
   ```
   chrome.exe --user-data-dir="C:\selenium-chrome-profile"
   ```
3. Sign into Gmail as `gmail.account` in that window, then close Chrome
   completely.
4. Adjust `gmail.tab.inbox.url`'s `/u/N/` index if needed - it must match
   which slot that Google account occupies in this profile (`/u/0/` if
   it's the only/first account signed in, `/u/1/` for the second, etc.).

From then on, `Hooks` launches Chrome against this same profile
(`--user-data-dir` / `--profile-directory`), so the Gmail tab opens
already signed in. Never point `chrome.user.data.dir` at your own everyday
Chrome profile - Chrome refuses to run two instances against the same
profile directory at once, so this must be a separate, dedicated profile.

### Adjusting locators

`LoginPage`, `ProductPage`, and `CartPage` target real Flipkart
(`app.base.url`). Flipkart ships auto-generated, frequently-rotated CSS
class names (its price/title/button elements use an atomic CSS-in-JS
system with short generated classes, not semantic component classes), so
locators favor stable attributes and visible text where possible - but
**verify against the live DOM via browser devtools** before relying on
them, especially after any Flipkart UI change. `PaymentPage` and
`OrderConfirmationPage` target the local sandbox (`payment.sandbox.base.url`)
and use its own stable element ids (see `sandbox-app/views/*.ejs`).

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

Both mechanisms share the same shape: poll every
`gmail.otp.poll.interval.seconds` (default 2s) for a message matching
`gmail.otp.sender.filter`, regex-extract a 4-6 digit code
(`gmail.otp.regex`), and throw `OtpTimeoutException` with a clear message
if nothing matches before `gmail.otp.timeout.seconds`. Every attempt is
logged. `LoginSteps` catches both `OtpTimeoutException` and
`GmailAuthenticationException`, routes the failure to
`ChatbotHelper.diagnose(...)`, logs the diagnosis, and re-throws so the
scenario fails loudly rather than hanging.

`GmailOtpReader` (api) additionally marks the matched email read on
success, so a later scenario doesn't re-match the same message.
`GmailTabOtpReader` (tab) re-runs a Gmail search (`from:(...) newer_than:1d`)
each poll and always opens the newest result, so it naturally picks up the
latest OTP without needing to track read/unread state itself.

## Error handling

| Failure | Exception | Where caught | Chatbot escalation |
|---|---|---|---|
| OTP never arrives | `OtpTimeoutException` | `LoginSteps` | yes |
| Gmail OAuth failure, or Gmail tab not signed in | `GmailAuthenticationException` | `LoginSteps` | yes |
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
- **payment_api.feature** (`@api`, no browser): exercises the payment
  sandbox's own HTTP endpoints (`sandbox-app/server.js`) directly via
  `PaymentApiClient` - a valid test card creates a confirmed order across
  several amount/product combinations (Scenario Outline); an invalid or
  missing card number is rejected with no order created; resubmitting after
  a successful payment returns the SAME order instead of creating a
  duplicate (the server-side idempotency guard, verified over HTTP rather
  than by clicking a button twice); two independent sessions never share or
  overwrite each other's order; `/confirmation` correctly 404s with no
  prior payment; `/` redirects to `/payment`. Needs the sandbox app running
  (`npm start` in `sandbox-app/`) but not Chrome or a Flipkart session, so
  it runs in a few seconds and fails fast with a clear message if the
  sandbox isn't up.

Run everything: `mvn test`. Run just one tag: add
`-Dcucumber.filter.tags="@positive"` (or `@negative`, `@login`, `@e2e`,
`@api`).

Payment uses a local dummy/test payment gateway only - no real payment
processor is contacted anywhere in this suite.

## Allure report (pass/fail dashboard)

Every scenario (UI and API) is also captured by the Allure Cucumber
adapter, registered as a Cucumber plugin in `TestRunner` - no per-step code
needed. After a run:

```
mvn test                 # writes results to target/allure-results
mvn allure:report         # builds a static site to target/site/allure-maven-plugin
```

Open `target/site/allure-maven-plugin/index.html` for the dashboard
(pass/fail/broken/skipped counts, per-scenario detail, timings), or run
`mvn allure:serve` to build and open it in one step (requires a local
Allure commandline install to launch the browser - `allure:report` alone
does not).
