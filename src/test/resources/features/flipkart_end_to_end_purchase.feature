Feature: Flipkart end-to-end purchase - OTP login through payment confirmation
  As a logged-in shopper
  I want to search a product, add it to my cart, checkout, and pay
  So that I receive a confirmed order

  Background:
    Given I am on the Flipkart login page
    When I request an OTP on the login page
    And I fetch and enter the OTP from Gmail
    Then I should be logged in successfully

  @e2e @positive @smoke
  Scenario: Complete a single-item purchase successfully end to end
    Given my cart is empty
    And I search for a randomly selected in-stock product and open the first result
    When I capture the product details and add it to the cart
    And I go to the cart page
    Then the cart should show the product with correct price and quantity
    And the cart count should reflect 1 item(s)
    And I record the cart total before checkout
    When I proceed to place the order from the cart
    And I select a delivery address
    Then the order summary should show the correct total before payment
    And a coupon discount, if applied, should be correctly reflected in the total
    When I proceed to the payment page
    And I enter dummy payment details and submit payment
    Then the order confirmation should display order ID, status, and amount
    And the confirmed amount should match the order summary total
    And the delivery address on the confirmation should match what I selected

  @e2e @negative
  Scenario: Adding an out-of-stock product halts the flow cleanly
    Given I search for the out-of-stock product "Discontinued Test SKU 000000"
    When I attempt to add the out-of-stock product to the cart
    Then the automation should halt with a clear out-of-stock error

  @e2e @negative
  Scenario: Checkout is blocked when an invalid delivery pincode is entered
    Given my cart is empty
    And I search for a randomly selected in-stock product and open the first result
    When I capture the product details and add it to the cart
    And I go to the cart page
    And I proceed to place the order from the cart
    When I attempt to save a delivery address with an invalid pincode
    Then I should see an address validation error and checkout should not proceed

  @e2e @negative
  Scenario: Dummy payment is rejected for an invalid test card and no order is created
    Given my cart is empty
    And I search for a randomly selected in-stock product and open the first result
    When I capture the product details and add it to the cart
    And I go to the cart page
    And I proceed to place the order from the cart
    And I select a delivery address
    When I proceed to the payment page
    And I submit payment with an invalid dummy card
    Then I should see a payment failure message and no order should be created

  @e2e @negative
  Scenario: Double-clicking PLACE ORDER does not create duplicate orders
    Given my cart is empty
    And I search for a randomly selected in-stock product and open the first result
    When I capture the product details and add it to the cart
    And I go to the cart page
    And I click place order twice in quick succession
    And I select a delivery address
    Then the order summary should show the correct total before payment
