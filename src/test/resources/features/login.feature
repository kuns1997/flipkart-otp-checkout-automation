Feature: Flipkart OTP-based login
  As a shopper
  I want to log in to Flipkart using an OTP delivered to my email
  So that I can proceed to shop without a password

  Background:
    Given I am on the Flipkart login page

  @login @positive @smoke
  Scenario: Successful login with a valid OTP fetched from Gmail
    When I request an OTP on the login page
    And I fetch and enter the OTP from Gmail
    Then I should be logged in successfully

  @login @negative
  Scenario: Login is rejected when an invalid OTP is entered
    When I request an OTP on the login page
    And I enter an invalid OTP and attempt to verify
    Then I should see a login error and remain logged out

  @login @negative
  Scenario: OTP retrieval fails cleanly when no matching email arrives in time
    When I attempt to fetch an OTP from a sender that never emails
    Then the OTP retrieval should fail with a timeout error
