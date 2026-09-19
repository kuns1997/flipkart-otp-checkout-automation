Feature: Payment sandbox API - positive and negative integration tests
  As the automation suite
  I want to exercise the local dummy payment gateway's own HTTP endpoints directly
  So that its business rules (valid payment, card rejection, session idempotency,
  session isolation, confirmation gated on a prior payment) are verified
  independently of the browser UI

  @api @positive
  Scenario Outline: A valid test card creates a confirmed order for different amounts and products
    Given a fresh payment API session for amount <amount>, product "<product>" and address "<address>"
    When I submit payment via the API with a valid test card
    Then the API payment response should redirect to the confirmation page
    And the API confirmation response should show a confirmed order with amount <amount>

    Examples:
      | amount   | product             | address                                     |
      | 1499.0   | Test Product        | 123 Test Street, Mumbai, Maharashtra 400001 |
      | 0.01     | Minimum Priced Item | 45 Lake View Road, Pune, Maharashtra 411001 |
      | 99999.99 | High Value Gadget   | 7 MG Road, Bengaluru, Karnataka 560001      |

  @api @negative
  Scenario: An invalid card number is rejected and creates no order
    Given a fresh payment API session for amount 1499.0, product "Test Product" and address "123 Test Street, Mumbai, Maharashtra 400001"
    When I submit payment via the API with an invalid card number
    Then the API payment response should be rejected with a card-declined error
    And the API confirmation endpoint should report no order in this session

  @api @negative
  Scenario: A payment submitted with no card number at all is rejected the same way
    Given a fresh payment API session for amount 1499.0, product "Test Product" and address "123 Test Street, Mumbai, Maharashtra 400001"
    When I submit payment via the API with no card number
    Then the API payment response should be rejected with a card-declined error
    And the API confirmation endpoint should report no order in this session

  @api @positive
  Scenario: Resubmitting payment after success does not create a duplicate order
    Given a fresh payment API session for amount 1499.0, product "Test Product" and address "123 Test Street, Mumbai, Maharashtra 400001"
    And I have already submitted a successful payment via the API
    When I submit payment via the API with a valid test card again
    Then the API payment response should redirect to the confirmation page
    And the order ID returned should be the same as the first successful payment

  @api @positive
  Scenario: Two independent payment sessions never share or overwrite each other's order
    Given a fresh payment API session for amount 1499.0, product "Test Product" and address "123 Test Street, Mumbai, Maharashtra 400001"
    And I have already submitted a successful payment via the API
    When a second, independent payment API session pays for amount 799.0, product "Other Product" and address "9 Park Street, Kolkata, West Bengal 700001"
    Then the second session's order ID should be different from the first session's order ID

  @api @negative
  Scenario: Requesting confirmation with no prior payment reports no order
    Given a fresh payment API session for amount 1499.0, product "Test Product" and address "123 Test Street, Mumbai, Maharashtra 400001"
    Then the API confirmation endpoint should report no order in this session

  @api @positive
  Scenario: The sandbox root path redirects to the payment page
    Then GET on the sandbox root should redirect to the payment page
