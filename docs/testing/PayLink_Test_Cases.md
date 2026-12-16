# PayLink - Test Case Specification (v1.1)

Each test case is written in the two templates of Lab 6: **Template A** (the rule template: ID, Rule, Boundary, Examples, extended with Precondition, Input, Expected) and **Template B** (Given / When / Then). The tests themselves are code: the field `Code` names the JUnit method that implements each case. Approved: pending (team + instructor), v1.0, for all cases.

Priority: 1 money correctness or hard case, 2 normal, 3 Could. In the code, Given / When / Then are the Arrange / Act / Assert steps.

## 1. Rules (the oracle)

The BR IDs follow the rows of the business-rules table in section 2.6 of the brief, in order. The SM IDs follow the rows of the life-cycle table in section 2.5, in order. HC IDs are the hard cases in section 2.7, and FR IDs are the requirements in section 3.2. Values are the fixed numbers from the brief.

| ID           | Rule                                                                                                                                                                                                                                                          | Source         |
| ------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------- |
| BR-01        | Daily payment limit: 5,000.00 EGP basic, 30,000.00 EGP verified                                                                                                                                                                                               | 2.6            |
| BR-02        | Single payment: minimum 5.00, maximum 10,000.00 EGP                                                                                                                                                                                                           | 2.6            |
| BR-03        | Fee for electricity and water: fixed 2.50 EGP                                                                                                                                                                                                                 | 2.6            |
| BR-04        | Fee for mobile top-up: 1.5% of the amount, minimum 1.00 EGP                                                                                                                                                                                                   | 2.6            |
| BR-05        | Fee for internet: 2.00 up to 200.00, 4.00 above                                                                                                                                                                                                               | 2.6            |
| BR-06        | Promotion: fee 0 for one chosen biller between configurable start and end dates                                                                                                                                                                               | 2.6            |
| BR-07        | Agent commission: 40% of the service fee, credited when the payment completes                                                                                                                                                                                 | 2.6            |
| BR-08        | More than 5 payments in 60 seconds: account blocked for 10 minutes                                                                                                                                                                                            | 2.6            |
| BR-09        | Biller timeout 10 seconds for live billers, then Unknown                                                                                                                                                                                                      | 2.6            |
| BR-10        | Unknown is re-queried 3 times (after 1, 5 and 15 minutes)                                                                                                                                                                                                     | 2.6            |
| BR-11        | Failed notification retried 3 times, then undelivered                                                                                                                                                                                                         | 2.6            |
| BR-12        | All money uses exact decimals, never floating point                                                                                                                                                                                                           | 2.6            |
| SM-1 to SM-9 | The 9 life-cycle transitions in this order: Initiated to FundsHeld, Initiated to Rejected, FundsHeld to SentToBiller, SentToBiller to Completed, SentToBiller to Failed, SentToBiller to Unknown, Unknown to Completed, Unknown to Failed, Failed to Refunded | 2.5            |
| HC-1 to HC-8 | The 8 hard cases                                                                                                                                                                                                                                              | 2.7            |
| FR-n         | Functional requirements                                                                                                                                                                                                                                       | 3.2            |
| AMB-n, C-n   | Decisions on the ambiguities in the open-questions file (tables B and C). Recorded in section 6                                                                                                                                                               | questions file |

## 2. Boundaries chosen

| Input                 | Groups                                                  | Values chosen (on the edge and just across it)    |
| --------------------- | ------------------------------------------------------- | ------------------------------------------------- |
| Single payment amount | invalid (0 or less), below 5.00, valid, above 10,000.00 | 0.00, 4.99, 5.00, 10,000.00, 10,000.01            |
| Basic daily total     | within 5,000.00, above                                  | already 4,000.00 plus 1,000.00 and plus 1,000.01  |
| Verified daily total  | within 30,000.00, above                                 | already 29,000.00 plus 1,000.00 and plus 1,000.01 |
| Mobile fee            | minimum applies, percentage applies                     | 50.00, 66.00, 67.00, 100.00                       |
| Internet fee          | 200.00 or less, above                                   | 199.99, 200.00, 200.01                            |
| Promotion dates       | before, first day, last day, after                      | four dates, plus another biller                   |
| Velocity              | up to 5 in 60 s, 6th in 60 s, 6th after the window      | 5, 6, and 6th at 61 s                             |
| Block duration        | before 10 minutes, after                                | 9 min 59 s and 10 min 01 s                        |
| Wallet hold           | enough, exactly enough, short by 0.01                   | 1,000.00 and 1,000.01 against 1,000.00            |
| Biller reply time     | within timeout, after timeout                           | 9 s and 12 s                                      |

Note: a Basic customer cannot reach the 10,000.00 maximum (daily limit is 5,000.00), so the maximum is tested with a Verified customer.

## 3. Index

Status: **Coded** = the test runs now; **Skeleton** = disabled test method until the application, database and mock billers exist. `Actual` and `Pass/Fail` stay empty until the test is run on the team's code.

| TC     | Level       | Pri | Title                                             | Code                                                                                                                                              | Status   | Actual | Pass/Fail |
| ------ | ----------- | --- | ------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- | -------- | ------ | --------- |
| TC-01  | Integration | 2   | Register a new customer                           | `AccountsAccessPendingTest#tc01_registerANewCustomer`                                                                                             | Skeleton |        |           |
| TC-02  | Integration | 2   | Register twice with the same phone number         | `AccountsAccessPendingTest#tc02_registerTwiceWithTheSamePhone`                                                                                    | Skeleton |        |           |
| TC-03  | Integration | 2   | Login with the correct password                   | `AccountsAccessPendingTest#tc03_loginWithTheCorrectPassword`                                                                                      | Skeleton |        |           |
| TC-04  | Integration | 2   | Login with a wrong password                       | `AccountsAccessPendingTest#tc04_loginWithAWrongPassword`                                                                                          | Skeleton |        |           |
| TC-05  | Integration | 2   | Protected endpoint without a token                | `AccountsAccessPendingTest#tc05_protectedEndpointWithoutAToken`                                                                                   | Skeleton |        |           |
| TC-06  | Integration | 2   | Customer calls an admin endpoint                  | `AccountsAccessPendingTest#tc06_customerCallsAnAdminEndpoint`                                                                                     | Skeleton |        |           |
| TC-07  | Integration | 2   | Upgrade Basic to Verified raises the daily limit  | `AccountsAccessPendingTest#tc07_upgradeBasicToVerifiedRaisesThe`                                                                                  | Skeleton |        |           |
| TC-08  | Unit        | 1   | Top up an empty wallet                            | `WalletTest#tc08_topUpCreatesOneLedgerEntry`                                                                                                      | Coded    |        |           |
| TC-09  | Unit        | 1   | Top-ups use exact decimals                        | `WalletTest#tc09_balancesUseExactDecimals`                                                                                                        | Coded    |        |           |
| TC-10  | Integration | 2   | Reject a zero or negative top-up                  | `WalletTest#tc10_zeroAndNegativeTopUpsAreRejected`                                                                                                | Coded    |        |           |
| TC-11  | Integration | 2   | Agent cash top-up for a customer                  | `WalletLedgerPendingTest#tc11_agentCashTopUpForA`                                                                                                 | Skeleton |        |           |
| TC-12  | Integration | 1   | Hold funds for a payment                          | `WalletTest#tc12_holdMovesMoneyFromAvailableToHeld`                                                                                               | Coded    |        |           |
| TC-13  | Integration | 1   | Hold exactly the available balance                | `WalletTest#tc13_holdOfTheWholeAvailableBalanceIsAccepted`                                                                                        | Coded    |        |           |
| TC-14  | Integration | 1   | Hold 0.01 more than the available balance         | `WalletTest#tc14_holdAboveTheAvailableBalanceByOneCentIsRejected`                                                                                 | Coded    |        |           |
| TC-15  | Integration | 1   | Capture a held amount                             | `WalletTest#tc15_captureTurnsTheHoldIntoASpentAmount`                                                                                             | Coded    |        |           |
| TC-16  | Integration | 1   | Release a held amount                             | `WalletTest#tc16_releaseReturnsTheHeldAmountToAvailable`                                                                                          | Coded    |        |           |
| TC-17  | Integration | 1   | Release the same hold twice                       | `WalletTest#tc17_releasingTheSameHoldTwiceChangesNothing`                                                                                         | Coded    |        |           |
| TC-18  | Integration | 1   | Release a hold that was already captured          | `WalletTest#tc18_releasingACapturedHoldIsRejected`                                                                                                | Coded    |        |           |
| TC-19  | Integration | 1   | Balances equal the sums of the ledger entries     | `WalletTest#tc19_balancesAreTheSumsOfTheLedgerEntries`                                                                                            | Coded    |        |           |
| TC-20  | Integration | 1   | Two simultaneous holds, balance covers only one   | `WalletTest#tc20_twoSimultaneousHoldsOnlyOneSucceeds`                                                                                             | Coded    |        |           |
| TC-21  | Integration | 2   | List billers with their input fields              | `CatalogInquiryPendingTest#tc21_listBillersWithTheirInputFields`                                                                                  | Skeleton |        |           |
| TC-22  | Integration | 2   | A disabled biller cannot be paid                  | `CatalogInquiryPendingTest#tc22_aDisabledBillerCannotBePaid`                                                                                      | Skeleton |        |           |
| TC-23  | Integration | 2   | Admin adds a service with bounds                  | `CatalogInquiryPendingTest#tc23_adminAddsAServiceWithBounds`                                                                                      | Skeleton |        |           |
| TC-24  | Integration | 1   | Bill inquiry shows amount, fee and total          | `CatalogInquiryPendingTest#tc24_billInquiryShowsAmountFeeAnd`                                                                                     | Skeleton |        |           |
| TC-25  | Integration | 2   | Inquiry for a service that does not exist         | `CatalogInquiryPendingTest#tc25_inquiryForAServiceThatDoes`                                                                                       | Skeleton |        |           |
| TC-26  | Integration | 2   | Biller error on inquiry                           | `CatalogInquiryPendingTest#tc26_billerErrorOnInquiry`                                                                                             | Skeleton |        |           |
| TC-27  | Unit        | 1   | Electricity fee is fixed                          | `FeeCalculatorTest#tc27_electricityFeeIsFixed`                                                                                                    | Coded    |        |           |
| TC-28  | Unit        | 1   | Water fee is fixed                                | `FeeCalculatorTest#tc28_waterFeeIsFixed`                                                                                                          | Coded    |        |           |
| TC-29  | Unit        | 1   | Mobile fee is 1.5%                                | `FeeCalculatorTest#tc29_mobileFeeIsOnePointFivePercent`                                                                                           | Coded    |        |           |
| TC-30  | Unit        | 1   | Mobile minimum fee applies                        | `FeeCalculatorTest#tc30_mobileMinimumFeeApplies`                                                                                                  | Coded    |        |           |
| TC-31  | Unit        | 1   | Mobile just below the switch point                | `FeeCalculatorTest#tc31_mobileJustBelowSwitchPointGetsMinimum`                                                                                    | Coded    |        |           |
| TC-32  | Unit        | 1   | Mobile fee rounds half up                         | `FeeCalculatorTest#tc32_mobileFeeRoundsHalfUp`                                                                                                    | Coded    |        |           |
| TC-33  | Unit        | 1   | Mobile fee rounds to 2 decimals                   | `FeeCalculatorTest#tc33_mobileFeeRoundsToTwoDecimals`                                                                                             | Coded    |        |           |
| TC-34  | Unit        | 1   | Internet up to 200.00 pays 2.00                   | `FeeCalculatorTest#tc34_internetUpToTwoHundredPaysTwo`                                                                                            | Coded    |        |           |
| TC-35  | Unit        | 1   | Internet above 200.00 pays 4.00                   | `FeeCalculatorTest#tc35_internetAboveTwoHundredPaysFour`                                                                                          | Coded    |        |           |
| TC-36  | Unit        | 1   | Promotion: first and last day are free            | `FeeCalculatorTest#tc36_promotionFirstAndLastDayAreFree`                                                                                          | Coded    |        |           |
| TC-37  | Unit        | 1   | Promotion: the days around it pay the normal fee  | `FeeCalculatorTest#tc37_dayBeforeAndAfterPromotionPayNormalFee`                                                                                   | Coded    |        |           |
| TC-38  | Unit        | 1   | Promotion applies only to the chosen biller       | `FeeCalculatorTest#tc38_promotionAppliesOnlyToTheChosenBiller`                                                                                    | Coded    |        |           |
| TC-39  | Unit        | 1   | Total is bill plus fee                            | `FeeCalculatorTest#tc39_totalIsBillPlusFee`                                                                                                       | Coded    |        |           |
| TC-40  | Integration | 1   | Reject a payment below the minimum                | `LimitPolicyTest#tc40_belowMinimumIsRejected`                                                                                                     | Coded    |        |           |
| TC-41  | Integration | 1   | Accept a payment on the minimum                   | `LimitPolicyTest#tc41_exactlyTheMinimumIsAccepted`                                                                                                | Coded    |        |           |
| TC-42  | Integration | 1   | Accept a payment on the maximum                   | `LimitPolicyTest#tc42_exactlyTheMaximumIsAccepted`                                                                                                | Coded    |        |           |
| TC-43  | Integration | 1   | Reject a payment above the maximum                | `LimitPolicyTest#tc43_aboveMaximumIsRejected`                                                                                                     | Coded    |        |           |
| TC-44  | Integration | 2   | Reject zero and negative amounts                  | `LimitPolicyTest#tc44_zeroAndNegativeAmountsAreRejected`                                                                                          | Coded    |        |           |
| TC-45  | Integration | 1   | Basic customer pays exactly the daily limit       | `LimitPolicyTest#tc45_basicCanPayExactlyTheDailyLimitInOnePayment`                                                                                | Coded    |        |           |
| TC-46  | Integration | 1   | Basic daily total exactly 5,000.00                | `LimitPolicyTest#tc46_basicDailyTotalExactlyAtTheLimitIsAccepted`                                                                                 | Coded    |        |           |
| TC-47  | Integration | 1   | Basic daily total 0.01 above the limit            | `LimitPolicyTest#tc47_basicDailyTotalAboveTheLimitIsRejected`                                                                                     | Coded    |        |           |
| TC-48  | Integration | 1   | Verified daily total exactly 30,000.00            | `LimitPolicyTest#tc48_verifiedDailyTotalExactlyAtTheLimitIsAccepted`                                                                              | Coded    |        |           |
| TC-49  | Integration | 1   | Verified daily total 0.01 above the limit         | `LimitPolicyTest#tc49_verifiedDailyTotalAboveTheLimitIsRejected`                                                                                  | Coded    |        |           |
| TC-50  | Integration | 2   | The daily total restarts at midnight Cairo time   | `CairoDayTest#tc50_paymentsBeforeAndAfterCairoMidnightCountInDifferentDays`<br>`CairoDayTest#tc50b_theDayFollowsCairoDaylightSavingTime`          | Coded    |        |           |
| TC-51  | Integration | 1   | Five payments within 60 seconds                   | `VelocityRuleTest#tc51_fiveAttemptsWithinSixtySecondsAreAccepted`                                                                                 | Coded    |        |           |
| TC-52  | Integration | 1   | Sixth payment within 60 seconds                   | `VelocityRuleTest#tc52_sixthAttemptIsRejectedAndTheAccountIsBlockedForTenMinutes`                                                                 | Coded    |        |           |
| TC-53  | Integration | 1   | The velocity block lasts 10 minutes               | `VelocityRuleTest#tc53_theBlockEndsAfterTenMinutes`                                                                                               | Coded    |        |           |
| TC-54  | Integration | 2   | The 60-second window slides                       | `VelocityRuleTest#tc54_theWindowSlides`                                                                                                           | Coded    |        |           |
| TC-55  | Integration | 1   | A blocked account cannot pay                      | `FraudPendingTest#tc55_aBlockedAccountCannotPay`                                                                                                  | Skeleton |        |           |
| TC-56  | Integration | 2   | An unblocked account can pay again                | `FraudPendingTest#tc56_anUnblockedAccountCanPayAgain`                                                                                             | Skeleton |        |           |
| TC-57  | Integration | 1   | A fraud rejection leaves no trace on the wallet   | `FraudPendingTest#tc57_aFraudRejectionLeavesNoTrace`                                                                                              | Skeleton |        |           |
| TC-58  | Unit        | 1   | All nine allowed transitions                      | `PaymentStateMachineTest#tc58_everyAllowedTransitionSucceeds`                                                                                     | Coded    |        |           |
| TC-59  | Unit        | 1   | Illegal transitions are refused                   | `PaymentStateMachineTest#tc59_listedIllegalTransitionsAreRefused`<br>`PaymentStateMachineTest#tc59b_onlyTheNineAllowedPairsPassAmongAllSixtyFour` | Coded    |        |           |
| TC-60  | Integration | 2   | State history is recorded                         | `PaymentLifecyclePendingTest#tc60_stateHistoryIsRecorded`                                                                                         | Skeleton |        |           |
| TC-61  | System      | 1   | Happy path with ElectroCo                         | `BillerOutcomesPendingTest#tc61_happyPathWithElectroco`                                                                                           | Skeleton |        |           |
| TC-62  | System      | 1   | AquaCo refuses the payment                        | `BillerOutcomesPendingTest#tc62_aquacoRefusesThePayment`                                                                                          | Skeleton |        |           |
| TC-63  | System      | 1   | ElectroCo answers after 12 seconds                | `BillerOutcomesPendingTest#tc63_electrocoAnswersAfter12Seconds`                                                                                   | Skeleton |        |           |
| TC-64  | Integration | 2   | ElectroCo answers after 9 seconds                 | `BillerOutcomesPendingTest#tc64_electrocoAnswersAfter9Seconds`                                                                                    | Skeleton |        |           |
| TC-65  | Integration | 1   | Unknown payment is re-queried 3 times             | `BillerOutcomesPendingTest#tc65_unknownPaymentIsReQueried3`                                                                                       | Skeleton |        |           |
| TC-66  | Integration | 1   | Re-query at 5 minutes says paid                   | `BillerOutcomesPendingTest#tc66_reQueryAt5MinutesSays`                                                                                            | Skeleton |        |           |
| TC-67  | Integration | 1   | Re-query says refused                             | `BillerOutcomesPendingTest#tc67_reQuerySaysRefused`                                                                                               | Skeleton |        |           |
| TC-68  | Integration | 1   | All three re-queries unanswered                   | `BillerOutcomesPendingTest#tc68_allThreeReQueriesUnanswered`                                                                                      | Skeleton |        |           |
| TC-69  | Integration | 1   | TopUpNet replies 'accepted'                       | `BillerOutcomesPendingTest#tc69_topupnetRepliesAccepted`                                                                                          | Skeleton |        |           |
| TC-70  | Integration | 1   | TopUpNet callback says success                    | `BillerOutcomesPendingTest#tc70_topupnetCallbackSaysSuccess`                                                                                      | Skeleton |        |           |
| TC-71  | System      | 1   | TopUpNet sends the success callback twice         | `BillerOutcomesPendingTest#tc71_topupnetSendsTheSuccessCallbackTwice`                                                                             | Skeleton |        |           |
| TC-72  | Integration | 1   | TopUpNet callback says failed                     | `BillerOutcomesPendingTest#tc72_topupnetCallbackSaysFailed`                                                                                       | Skeleton |        |           |
| TC-73  | Integration | 2   | Callback with an unknown payment reference        | `BillerOutcomesPendingTest#tc73_callbackWithAnUnknownPaymentReference`                                                                            | Skeleton |        |           |
| TC-74  | Integration | 1   | One biller down, another still works              | `BillerOutcomesPendingTest#tc74_oneBillerDownAnotherStillWorks`                                                                                   | Skeleton |        |           |
| TC-75  | System      | 1   | Same payment sent twice with the same key         | `IdempotencyPendingTest#tc75_samePaymentSentTwiceWithThe`                                                                                         | Skeleton |        |           |
| TC-76  | Integration | 1   | Repeat after the payment completed                | `IdempotencyPendingTest#tc76_repeatAfterThePaymentCompleted`                                                                                      | Skeleton |        |           |
| TC-77  | Integration | 1   | Same key with a different amount                  | `IdempotencyPendingTest#tc77_sameKeyWithADifferentAmount`                                                                                         | Skeleton |        |           |
| TC-78  | Integration | 2   | Same key used by two customers                    | `IdempotencyPendingTest#tc78_sameKeyUsedByTwoCustomers`                                                                                           | Skeleton |        |           |
| TC-79  | Integration | 2   | Same data with a new key                          | `IdempotencyPendingTest#tc79_sameDataWithANewKey`                                                                                                 | Skeleton |        |           |
| TC-80  | Integration | 1   | Two simultaneous requests with the same key       | `IdempotencyPendingTest#tc80_twoSimultaneousRequestsWithTheSame`                                                                                  | Skeleton |        |           |
| TC-81  | System      | 1   | Agent pays electricity for a customer             | `AgentCommissionPendingTest#tc81_agentPaysElectricityForACustomer`                                                                                | Skeleton |        |           |
| TC-82  | Unit        | 1   | Agent commission on a mobile top-up               | `CommissionCalculatorTest#tc82_commissionIsFortyPercentOfTheFee`                                                                                  | Coded    |        |           |
| TC-83  | Unit        | 2   | No commission when the fee is zero                | `CommissionCalculatorTest#tc83_noCommissionWhenThePromotionMakesTheFeeZero`                                                                       | Coded    |        |           |
| TC-84  | Integration | 1   | No commission on a Failed payment                 | `AgentCommissionPendingTest#tc84_noCommissionOnAFailedPayment`                                                                                    | Skeleton |        |           |
| TC-85  | Integration | 1   | Commission only after Completed                   | `AgentCommissionPendingTest#tc85_commissionOnlyAfterCompleted`                                                                                    | Skeleton |        |           |
| TC-86  | Integration | 2   | No agent, no commission                           | `AgentCommissionPendingTest#tc86_noAgentNoCommission`                                                                                             | Skeleton |        |           |
| TC-87  | Integration | 2   | Agent token on an admin endpoint                  | `AgentCommissionPendingTest#tc87_agentTokenOnAnAdminEndpoint`                                                                                     | Skeleton |        |           |
| TC-88  | Integration | 2   | Notifications on completion                       | `NotificationsPendingTest#tc88_notificationsOnCompletion`                                                                                         | Skeleton |        |           |
| TC-89  | Integration | 2   | Notification on failure                           | `NotificationsPendingTest#tc89_notificationOnFailure`                                                                                             | Skeleton |        |           |
| TC-90  | System      | 1   | SMS provider down at completion                   | `NotificationsPendingTest#tc90_smsProviderDownAtCompletion`                                                                                       | Skeleton |        |           |
| TC-91  | Integration | 2   | SMS succeeds on the third attempt                 | `NotificationsPendingTest#tc91_smsSucceedsOnTheThirdAttempt`                                                                                      | Skeleton |        |           |
| TC-92  | Integration | 2   | No SMS for a Rejected payment                     | `NotificationsPendingTest#tc92_noSmsForARejectedPayment`                                                                                          | Skeleton |        |           |
| TC-93  | Integration | 1   | Failed payment is released and refunded           | `RefundPendingTest#tc93_failedPaymentIsReleasedAndRefunded`                                                                                       | Skeleton |        |           |
| TC-94  | Integration | 1   | Crash between the Release and the Refunded status | `RefundPendingTest#tc94_crashBetweenTheReleaseAndThe`                                                                                             | Skeleton |        |           |
| TC-95  | Integration | 3   | Customer requests a refund of a Completed payment | `RefundPendingTest#tc95_customerRequestsARefundOfA`                                                                                               | Skeleton |        |           |
| TC-96  | Integration | 3   | Support approves the refund; a customer cannot    | `RefundPendingTest#tc96_supportApprovesTheRefundACustomer`                                                                                        | Skeleton |        |           |
| TC-97  | System      | 1   | Settlement lists a payment PayLink has as Failed  | `ReconciliationPendingTest#tc97_settlementListsAPaymentPaylinkHas`                                                                                | Skeleton |        |           |
| TC-98  | Integration | 2   | Completed payment missing from the file           | `ReconciliationPendingTest#tc98_completedPaymentMissingFromTheFile`                                                                               | Skeleton |        |           |
| TC-99  | Integration | 2   | File and PayLink agree                            | `ReconciliationPendingTest#tc99_fileAndPaylinkAgree`                                                                                              | Skeleton |        |           |
| TC-100 | Integration | 1   | Unknown payments resolved by the file             | `ReconciliationPendingTest#tc100_unknownPaymentsResolvedByTheFile`                                                                                | Skeleton |        |           |
| TC-101 | Integration | 1   | Audit record for every ledger entry               | `AuditAdminPendingTest#tc101_auditRecordForEveryLedgerEntry`                                                                                      | Skeleton |        |           |
| TC-102 | Integration | 2   | Admin changes the mobile fee percentage           | `AuditAdminPendingTest#tc102_adminChangesTheMobileFeePercentage`                                                                                  | Skeleton |        |           |
| TC-103 | Integration | 2   | Support searches a payment by reference           | `AuditAdminPendingTest#tc103_supportSearchesAPaymentByReference`                                                                                  | Skeleton |        |           |
| TC-104 | Integration | 3   | Admin views daily totals                          | `AuditAdminPendingTest#tc104_adminViewsDailyTotals`                                                                                               | Skeleton |        |           |
| TC-105 | Integration | 1   | Add a new biller without changing other modules   | `ExtensibilityPendingTest#tc105_addANewBillerWithoutChanging`                                                                                     | Skeleton |        |           |

## 4. Test cases

### 1. Accounts and access (decision AMB-03: phone and password, token, four roles)

#### TC-01 - Register a new customer

```text
A  ID: TC-01 | Integration | Pri 2 | Rule: FR-1, AMB-03
   Precondition: No account exists for phone 01012345678; the password follows the password rule (AMB-03)
   Input: Register with a new phone number and a valid password
   Boundary: none (normal valid input, no edge)
   Expected: Account created; role Customer; verification level Basic; one wallet with available 0.00 and held 0.00
   Examples: phone 01012345678 -> role Customer, level Basic, wallet 0.00 / 0.00
   Code: AccountsAccessPendingTest#tc01_registerANewCustomer

B  Scenario: Register a new customer
   Given no account exists for phone 01012345678; the password follows the password rule (AMB-03)
   When the visitor registers with phone 01012345678 and a valid password
   Then account created
   And role Customer
   And verification level Basic
   And one wallet with available 0.00 and held 0.00
```

#### TC-02 - Register twice with the same phone number

```text
A  ID: TC-02 | Integration | Pri 2 | Rule: FR-1
   Precondition: An account already exists for phone 01012345678
   Input: Register again with the same phone number
   Boundary: uniqueness edge: the second registration of the same phone
   Expected: Rejected; still exactly one account for that phone
   Examples: 2nd registration, same phone -> rejected; accounts for that phone stay 1
   Code: AccountsAccessPendingTest#tc02_registerTwiceWithTheSamePhone

B  Scenario: Register twice with the same phone number
   Given an account already exists for phone 01012345678
   When the visitor registers again with phone 01012345678
   Then rejected
   And still exactly one account for that phone
```

#### TC-03 - Login with the correct password

```text
A  ID: TC-03 | Integration | Pri 2 | Rule: AMB-03
   Precondition: A customer account exists (phone 01012345678, password P)
   Input: Login with the correct password
   Boundary: none (normal valid input, no edge)
   Expected: Token returned; token accepted on a protected endpoint
   Examples: correct password -> token; token accepted on a protected endpoint
   Code: AccountsAccessPendingTest#tc03_loginWithTheCorrectPassword

B  Scenario: Login with the correct password
   Given A customer account exists (phone 01012345678, password P)
   When the customer logs in with the correct password and calls a protected endpoint with the token
   Then token returned
   And token accepted on a protected endpoint
```

#### TC-04 - Login with a wrong password

```text
A  ID: TC-04 | Integration | Pri 2 | Rule: AMB-03
   Precondition: A customer account exists (phone 01012345678, password P)
   Input: Login with a wrong password
   Boundary: password differs from the stored one (even by one character)
   Expected: Rejected; no token issued
   Examples: wrong password -> rejected, no token
   Code: AccountsAccessPendingTest#tc04_loginWithAWrongPassword

B  Scenario: Login with a wrong password
   Given A customer account exists (phone 01012345678, password P)
   When the customer logs in with a wrong password
   Then rejected
   And no token issued
```

#### TC-05 - Protected endpoint without a token

```text
A  ID: TC-05 | Integration | Pri 2 | Rule: AMB-03
   Precondition: The system is running; the request carries no token
   Input: Call a protected endpoint with no token
   Boundary: token missing (edge of authentication)
   Expected: 401 Unauthorized; nothing changed
   Examples: no token -> 401, nothing changed
   Code: AccountsAccessPendingTest#tc05_protectedEndpointWithoutAToken

B  Scenario: Protected endpoint without a token
   Given the system is running; the request carries no token
   When a caller requests a protected endpoint without a token
   Then 401 Unauthorized
   And nothing changed
```

#### TC-06 - Customer calls an admin endpoint

```text
A  ID: TC-06 | Integration | Pri 2 | Rule: FR-6, AMB-03
   Precondition: Verified customer, logged in; the endpoint 'add biller' requires the Admin role
   Input: Customer token calls an admin endpoint (add biller)
   Boundary: role Customer is one level below the required role Admin
   Expected: 403 Forbidden; no biller created
   Examples: customer token on an admin endpoint -> 403, no biller created
   Code: AccountsAccessPendingTest#tc06_customerCallsAnAdminEndpoint

B  Scenario: Customer calls an admin endpoint
   Given verified customer, logged in; the endpoint 'add biller' requires the Admin role
   When the customer calls the add-biller endpoint with the customer token
   Then 403 Forbidden
   And no biller created
```

#### TC-07 - Upgrade Basic to Verified raises the daily limit

```text
A  ID: TC-07 | Integration | Pri 2 | Rule: FR-2, BR-01
   Precondition: A Basic customer exists (daily limit 5,000.00); admin logged in
   Input: Upgrade a Basic customer to Verified, then check the daily limit
   Boundary: level change Basic -> Verified moves the daily limit from 5,000.00 to 30,000.00
   Expected: Daily limit changes from 5,000.00 to 30,000.00
   Examples: 5,000.00 -> 30,000.00
   Code: AccountsAccessPendingTest#tc07_upgradeBasicToVerifiedRaisesThe

B  Scenario: Upgrade Basic to Verified raises the daily limit
   Given A Basic customer exists (daily limit 5,000.00); admin logged in
   When the admin upgrades the customer to Verified and the daily limit is read
   Then daily limit changes from 5,000.00 to 30,000.00
```

### 2. Wallet, hold and ledger (balances are always derived from ledger entries)

#### TC-08 - Top up an empty wallet

```text
A  ID: TC-08 | Unit | Pri 1 | Rule: FR-4, FR-5
   Precondition: Wallet is empty: available 0.00, held 0.00
   Input: Top up 500.00 on an empty wallet
   Boundary: first ledger entry of a wallet
   Expected: Available 500.00; held 0.00; exactly one TopUp ledger entry
   Examples: 0.00 + 500.00 = 500.00
   Code: WalletTest#tc08_topUpCreatesOneLedgerEntry

B  Scenario: Top up an empty wallet
   Given wallet is empty: available 0.00, held 0.00
   When the customer tops up 500.00
   Then available 500.00
   And held 0.00
   And exactly one TopUp ledger entry
```

#### TC-09 - Top-ups use exact decimals

```text
A  ID: TC-09 | Unit | Pri 1 | Rule: BR-12
   Precondition: Wallet is empty: available 0.00, held 0.00
   Input: Top up 0.10 then 0.20
   Boundary: 0.10 + 0.20 is the classic floating-point trap (0.30000000000000004)
   Expected: Available is exactly 0.30 (decimal, not float)
   Examples: 0.10 + 0.20 = 0.30
   Code: WalletTest#tc09_balancesUseExactDecimals

B  Scenario: Top-ups use exact decimals
   Given wallet is empty: available 0.00, held 0.00
   When the customer tops up 0.10 and then 0.20
   Then available is exactly 0.30 (decimal, not float)
```

#### TC-10 - Reject a zero or negative top-up

```text
A  ID: TC-10 | Integration | Pri 2 | Rule: FR-4
   Precondition: Wallet: available 100.00 EGP, held 0.00 EGP; the wallet has exactly one ledger entry (the earlier top-up of 100.00)
   Input: Top up with 0.00 and with -10.00
   Boundary: 0.00 is the edge of invalid; -10.00 is clearly negative
   Expected: Both rejected; no ledger entry; balance unchanged
   Examples: 100.00 stays 100.00; ledger stays at 1 entry
   Code: WalletTest#tc10_zeroAndNegativeTopUpsAreRejected

B  Scenario: Reject a zero or negative top-up
   Given wallet: available 100.00 EGP, held 0.00 EGP; the wallet has exactly one ledger entry (the earlier top-up of 100.00)
   When the customer tops up 0.00 and then -10.00
   Then both rejected
   And no ledger entry
   And balance unchanged
```

#### TC-11 - Agent cash top-up for a customer

```text
A  ID: TC-11 | Integration | Pri 2 | Rule: FR-4, FR-25
   Precondition: An agent is logged in; the customer wallet is empty: available 0.00, held 0.00
   Input: Agent cash top-up of 200.00 for a customer
   Boundary: none (normal valid input, no edge)
   Expected: Customer available +200.00; ledger entry and audit record name the agent
   Examples: 0.00 + 200.00 = 200.00
   Code: WalletLedgerPendingTest#tc11_agentCashTopUpForA

B  Scenario: Agent cash top-up for a customer
   Given an agent is logged in; the customer wallet is empty: available 0.00, held 0.00
   When the agent tops up 200.00 in cash for the customer
   Then customer available +200.00
   And ledger entry and audit record name the agent
```

#### TC-12 - Hold funds for a payment

```text
A  ID: TC-12 | Integration | Pri 1 | Rule: FR-12
   Precondition: Wallet 1,000.00 available, 0.00 held; A payment of 350.00 with fee 2.50 needs a hold of 352.50
   Input: Wallet has 1,000.00; hold 352.50
   Boundary: hold is well below the available balance
   Expected: Available 647.50; held 352.50; one Hold ledger entry
   Examples: 1,000.00 - 352.50 = 647.50 available; held 352.50
   Code: WalletTest#tc12_holdMovesMoneyFromAvailableToHeld

B  Scenario: Hold funds for a payment
   Given wallet 1,000.00 available, 0.00 held; A payment of 350.00 with fee 2.50 needs a hold of 352.50
   When 352.50 is held for the payment
   Then available 647.50
   And held 352.50
   And one Hold ledger entry
```

#### TC-13 - Hold exactly the available balance

```text
A  ID: TC-13 | Integration | Pri 1 | Rule: FR-12
   Precondition: Wallet 1,000.00 available, 0.00 held
   Input: Hold exactly 1,000.00 on a wallet with 1,000.00 available (boundary)
   Boundary: on the edge: hold = available (1,000.00)
   Expected: Accepted; available 0.00; held 1,000.00
   Examples: 1,000.00 - 1,000.00 = 0.00 available; held 1,000.00
   Code: WalletTest#tc13_holdOfTheWholeAvailableBalanceIsAccepted

B  Scenario: Hold exactly the available balance
   Given wallet 1,000.00 available, 0.00 held
   When 1,000.00 is held
   Then accepted
   And available 0.00
   And held 1,000.00
```

#### TC-14 - Hold 0.01 more than the available balance

```text
A  ID: TC-14 | Integration | Pri 1 | Rule: FR-9, FR-12
   Precondition: Wallet 1,000.00 available, 0.00 held
   Input: Hold 1,000.01 on a wallet with 1,000.00 available (boundary)
   Boundary: just across the edge: hold = available + 0.01 (1,000.01)
   Expected: Rejected; no ledger entry; available stays 1,000.00
   Examples: 1,000.01 > 1,000.00 -> rejected
   Code: WalletTest#tc14_holdAboveTheAvailableBalanceByOneCentIsRejected

B  Scenario: Hold 0.01 more than the available balance
   Given wallet 1,000.00 available, 0.00 held
   When 1,000.01 is held
   Then rejected
   And no ledger entry
   And available stays 1,000.00
```

#### TC-15 - Capture a held amount

```text
A  ID: TC-15 | Integration | Pri 1 | Rule: FR-12
   Precondition: Wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   Input: Capture the 352.50 hold
   Boundary: the hold is captured in full, so held reaches 0.00
   Expected: Held 0.00; available stays 647.50; one Capture ledger entry
   Examples: held 352.50 - 352.50 = 0.00; available stays 647.50
   Code: WalletTest#tc15_captureTurnsTheHoldIntoASpentAmount

B  Scenario: Capture a held amount
   Given wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   When the 352.50 hold of P1 is captured
   Then held 0.00
   And available stays 647.50
   And one Capture ledger entry
```

#### TC-16 - Release a held amount

```text
A  ID: TC-16 | Integration | Pri 1 | Rule: FR-12
   Precondition: Wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   Input: Release the 352.50 hold
   Boundary: the hold is released in full, so held reaches 0.00
   Expected: Available 1,000.00; held 0.00; one Release ledger entry
   Examples: 647.50 + 352.50 = 1,000.00 available
   Code: WalletTest#tc16_releaseReturnsTheHeldAmountToAvailable

B  Scenario: Release a held amount
   Given wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   When the 352.50 hold of P1 is released
   Then available 1,000.00
   And held 0.00
   And one Release ledger entry
```

#### TC-17 - Release the same hold twice

```text
A  ID: TC-17 | Integration | Pri 1 | Rule: FR-12, SM-9
   Precondition: Wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   Input: Release the same hold twice
   Boundary: the second identical release (idempotence edge)
   Expected: Second call changes nothing; ledger entry count unchanged
   Examples: after call 1: 1,000.00 / 0.00; after call 2: still 1,000.00 / 0.00
   Code: WalletTest#tc17_releasingTheSameHoldTwiceChangesNothing

B  Scenario: Release the same hold twice
   Given wallet: available 647.50 EGP, held 352.50 EGP (hold of payment P1)
   When the hold of P1 is released twice in a row
   Then second call changes nothing
   And ledger entry count unchanged
```

#### TC-18 - Release a hold that was already captured

```text
A  ID: TC-18 | Integration | Pri 1 | Rule: FR-12, SM-9
   Precondition: The 352.50 hold of P1 was captured: available 647.50, held 0.00
   Input: Release a hold that was already captured
   Boundary: illegal order: capture first, release second
   Expected: Rejected; payment is not marked Refunded
   Examples: release after capture -> rejected; wallet unchanged
   Code: WalletTest#tc18_releasingACapturedHoldIsRejected

B  Scenario: Release a hold that was already captured
   Given the 352.50 hold of P1 was captured: available 647.50, held 0.00
   When a release is requested for P1
   Then rejected
   And payment is not marked Refunded
```

#### TC-19 - Balances equal the sums of the ledger entries

```text
A  ID: TC-19 | Integration | Pri 1 | Rule: FR-5
   Precondition: Wallet is empty; six operations run in order: top-up 1,000.00; hold 300.00 (P1); hold 200.00 (P2); capture P1; release P2; top-up 50.00
   Input: After 5 mixed operations (top-up, hold, capture, release, top-up) compare balances with the ledger
   Boundary: all ledger types in one run; available and held are never stored
   Expected: available and held equal the sums of ledger entries; wallets table has no balance column
   Examples: available 1,000 - 300 - 200 + 200 + 50 = 750.00; held 300 + 200 - 300 - 200 = 0.00
   Code: WalletTest#tc19_balancesAreTheSumsOfTheLedgerEntries

B  Scenario: Balances equal the sums of the ledger entries
   Given wallet is empty; six operations run in order: top-up 1,000.00; hold 300.00 (P1); hold 200.00 (P2); capture P1; release P2; top-up 50.00
   When the six operations have run and the balances are read
   Then available and held equal the sums of ledger entries
   And wallets table has no balance column
```

#### TC-20 - Two simultaneous holds, balance covers only one

```text
A  ID: TC-20 | Integration | Pri 1 | Rule: HC-4, FR-12
   Precondition: Wallet: available 400.00 EGP, held 0.00 EGP; two payments of 352.50 each start at the same moment
   Input: Two threads each pay 352.50 from a wallet holding 400.00 at the same moment
   Boundary: 400.00 covers one hold of 352.50 but not two (705.00)
   Expected: Exactly one payment FundsHeld, the other Rejected; available never below 0.00; held 352.50
   Examples: 400.00 - 352.50 = 47.50 available; held 352.50
   Code: WalletTest#tc20_twoSimultaneousHoldsOnlyOneSucceeds

B  Scenario: Two simultaneous holds, balance covers only one
   Given wallet: available 400.00 EGP, held 0.00 EGP; two payments of 352.50 each start at the same moment
   When two payments try to hold 352.50 at the same moment
   Then exactly one payment FundsHeld, the other Rejected
   And available never below 0.00
   And held 352.50
```

### 3. Catalog and bill inquiry

#### TC-21 - List billers with their input fields

```text
A  ID: TC-21 | Integration | Pri 2 | Rule: FR-7
   Precondition: Verified customer, logged in; ElectroCo, AquaCo and TopUpNet are active
   Input: List billers
   Boundary: none (normal valid input, no edge)
   Expected: Each biller shows its services and required input fields (ElectroCo: meter number)
   Examples: ElectroCo shows the field 'meter number'
   Code: CatalogInquiryPendingTest#tc21_listBillersWithTheirInputFields

B  Scenario: List billers with their input fields
   Given verified customer, logged in; ElectroCo, AquaCo and TopUpNet are active
   When the customer lists the billers
   Then each biller shows its services and required input fields (ElectroCo: meter number)
```

#### TC-22 - A disabled biller cannot be paid

```text
A  ID: TC-22 | Integration | Pri 2 | Rule: FR-6
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; admin logged in; ElectroCo is active
   Input: Admin disables a biller, then a customer lists billers and tries to pay it
   Boundary: state change active -> disabled
   Expected: Biller not listed; payment rejected; no hold
   Examples: disabled biller not listed; payment rejected; no hold
   Code: CatalogInquiryPendingTest#tc22_aDisabledBillerCannotBePaid

B  Scenario: A disabled biller cannot be paid
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; admin logged in; ElectroCo is active
   When the admin disables ElectroCo, then the customer lists the billers and tries to pay ElectroCo
   Then biller not listed
   And payment rejected
   And no hold
```

#### TC-23 - Admin adds a service with bounds

```text
A  ID: TC-23 | Integration | Pri 2 | Rule: FR-6
   Precondition: Admin logged in; biller ElectroCo exists
   Input: Admin adds a service with min 5.00 and max 10,000.00
   Boundary: service bounds 5.00 and 10,000.00 equal the system minimum and maximum
   Expected: Service appears in the catalog with those bounds
   Examples: min 5.00, max 10,000.00 shown in the catalog
   Code: CatalogInquiryPendingTest#tc23_adminAddsAServiceWithBounds

B  Scenario: Admin adds a service with bounds
   Given admin logged in; biller ElectroCo exists
   When the admin adds a service with min 5.00 and max 10,000.00
   Then service appears in the catalog with those bounds
```

#### TC-24 - Bill inquiry shows amount, fee and total

```text
A  ID: TC-24 | Integration | Pri 1 | Rule: FR-8, BR-03
   Precondition: Verified customer, logged in; the ElectroCo mock holds meter M1 with a bill of 350.00; biller answers within 10 s
   Input: Inquiry for ElectroCo meter number with bill 350.00
   Boundary: none (normal valid input, no edge)
   Expected: Response shows amount 350.00, fee 2.50, total 352.50
   Examples: 350.00 + 2.50 = 352.50
   Code: CatalogInquiryPendingTest#tc24_billInquiryShowsAmountFeeAnd

B  Scenario: Bill inquiry shows amount, fee and total
   Given verified customer, logged in; the ElectroCo mock holds meter M1 with a bill of 350.00; biller answers within 10 s
   When the customer asks for the bill of meter M1
   Then response shows amount 350.00, fee 2.50, total 352.50
```

#### TC-25 - Inquiry for a service that does not exist

```text
A  ID: TC-25 | Integration | Pri 2 | Rule: FR-8
   Precondition: Verified customer, logged in
   Input: Inquiry for a service that does not exist
   Boundary: a service id that is not in the catalog
   Expected: Rejected; no payment created
   Examples: unknown service -> rejected; no payment
   Code: CatalogInquiryPendingTest#tc25_inquiryForAServiceThatDoes

B  Scenario: Inquiry for a service that does not exist
   Given verified customer, logged in
   When the customer requests an inquiry for a service id that does not exist
   Then rejected
   And no payment created
```

#### TC-26 - Biller error on inquiry

```text
A  ID: TC-26 | Integration | Pri 2 | Rule: FR-8
   Precondition: Verified customer, logged in; the ElectroCo mock is set to return an error on inquiry
   Input: Biller returns an error on inquiry
   Boundary: none (normal valid input, no edge)
   Expected: Inquiry fails with a clear reason; no payment, no hold
   Examples: error -> clear reason; no payment; no hold
   Code: CatalogInquiryPendingTest#tc26_billerErrorOnInquiry

B  Scenario: Biller error on inquiry
   Given verified customer, logged in; the ElectroCo mock is set to return an error on inquiry
   When the customer asks for a bill and the biller returns an error
   Then inquiry fails with a clear reason
   And no payment, no hold
```

### 4. Fees (unit tests; all values computed by hand; rounding to 2 decimals, half up, decision AMB-07)

#### TC-27 - Electricity fee is fixed

```text
A  ID: TC-27 | Unit | Pri 1 | Rule: BR-03
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Electricity, bill 350.00
   Boundary: none (fixed fee for any amount)
   Expected: Fee 2.50
   Examples: 350.00 -> 2.50
   Code: FeeCalculatorTest#tc27_electricityFeeIsFixed

B  Scenario: Electricity fee is fixed
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of an electricity bill of 350.00 is calculated
   Then fee 2.50
```

#### TC-28 - Water fee is fixed

```text
A  ID: TC-28 | Unit | Pri 1 | Rule: BR-03
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Water, bill 100.00
   Boundary: none (fixed fee for any amount)
   Expected: Fee 2.50
   Examples: 100.00 -> 2.50
   Code: FeeCalculatorTest#tc28_waterFeeIsFixed

B  Scenario: Water fee is fixed
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a water bill of 100.00 is calculated
   Then fee 2.50
```

#### TC-29 - Mobile fee is 1.5%

```text
A  ID: TC-29 | Unit | Pri 1 | Rule: BR-04
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Mobile top-up 100.00
   Boundary: percentage band (1.5% is above the 1.00 minimum)
   Expected: Fee 1.50 (1.5%)
   Examples: 100.00 x 1.5% = 1.50
   Code: FeeCalculatorTest#tc29_mobileFeeIsOnePointFivePercent

B  Scenario: Mobile fee is 1.5%
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a mobile top-up of 100.00 is calculated
   Then fee 1.50 (1.5%)
```

#### TC-30 - Mobile minimum fee applies

```text
A  ID: TC-30 | Unit | Pri 1 | Rule: BR-04
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Mobile top-up 50.00
   Boundary: minimum band (1.5% is below 1.00)
   Expected: Fee 1.00 (1.5% is 0.75, minimum applies)
   Examples: 50.00 x 1.5% = 0.75 -> raised to 1.00
   Code: FeeCalculatorTest#tc30_mobileMinimumFeeApplies

B  Scenario: Mobile minimum fee applies
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a mobile top-up of 50.00 is calculated
   Then fee 1.00 (1.5% is 0.75, minimum applies)
```

#### TC-31 - Mobile just below the switch point

```text
A  ID: TC-31 | Unit | Pri 1 | Rule: BR-04
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Mobile top-up 66.00 (just below where 1.5% reaches 1.00)
   Boundary: just below 66.67, where 1.5% reaches 1.00
   Expected: Fee 1.00 (0.99 raised to the minimum)
   Examples: 66.00 x 1.5% = 0.99 -> raised to 1.00
   Code: FeeCalculatorTest#tc31_mobileJustBelowSwitchPointGetsMinimum

B  Scenario: Mobile just below the switch point
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a mobile top-up of 66.00 is calculated
   Then fee 1.00 (0.99 raised to the minimum)
```

#### TC-32 - Mobile fee rounds half up

```text
A  ID: TC-32 | Unit | Pri 1 | Rule: BR-04, BR-12
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Mobile top-up 67.00
   Boundary: first round value above the switch point 66.67; rounding edge 1.005
   Expected: Fee 1.01 (1.005 rounded half up)
   Examples: 67.00 x 1.5% = 1.005 -> 1.01 (half even would give 1.00)
   Code: FeeCalculatorTest#tc32_mobileFeeRoundsHalfUp

B  Scenario: Mobile fee rounds half up
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a mobile top-up of 67.00 is calculated
   Then fee 1.01 (1.005 rounded half up)
```

#### TC-33 - Mobile fee rounds to 2 decimals

```text
A  ID: TC-33 | Unit | Pri 1 | Rule: BR-12
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Mobile top-up 123.45
   Boundary: none (rounding of a long decimal)
   Expected: Fee 1.85 (1.85175 rounded)
   Examples: 123.45 x 1.5% = 1.85175 -> 1.85
   Code: FeeCalculatorTest#tc33_mobileFeeRoundsToTwoDecimals

B  Scenario: Mobile fee rounds to 2 decimals
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of a mobile top-up of 123.45 is calculated
   Then fee 1.85 (1.85175 rounded)
```

#### TC-34 - Internet up to 200.00 pays 2.00

```text
A  ID: TC-34 | Unit | Pri 1 | Rule: BR-05
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Internet 199.99 and 200.00
   Boundary: on the edge (200.00) and just below it (199.99)
   Expected: Fee 2.00 for both
   Examples: 199.99 -> 2.00; 200.00 -> 2.00
   Code: FeeCalculatorTest#tc34_internetUpToTwoHundredPaysTwo

B  Scenario: Internet up to 200.00 pays 2.00
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of an internet bill is calculated for 199.99 and for 200.00
   Then fee 2.00 for both
```

#### TC-35 - Internet above 200.00 pays 4.00

```text
A  ID: TC-35 | Unit | Pri 1 | Rule: BR-05
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Internet 200.01 (boundary)
   Boundary: just across the edge (200.01)
   Expected: Fee 4.00
   Examples: 200.01 -> 4.00
   Code: FeeCalculatorTest#tc35_internetAboveTwoHundredPaysFour

B  Scenario: Internet above 200.00 pays 4.00
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the fee of an internet bill of 200.01 is calculated
   Then fee 4.00
```

#### TC-36 - Promotion: first and last day are free

```text
A  ID: TC-36 | Unit | Pri 1 | Rule: BR-06
   Precondition: Fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   Input: Promotion on ElectroCo; payment on the first day and on the last day
   Boundary: first day (2026-12-10) and last day (2026-12-20), both inclusive
   Expected: Fee 0.00 on both days (dates inclusive, AMB-08)
   Examples: 350.00 on 12-10 -> 0.00; on 12-20 -> 0.00
   Code: FeeCalculatorTest#tc36_promotionFirstAndLastDayAreFree

B  Scenario: Promotion: first and last day are free
   Given fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   When an ElectroCo bill of 350.00 is paid on 2026-12-10 and on 2026-12-20
   Then fee 0.00 on both days (dates inclusive, AMB-08)
```

#### TC-37 - Promotion: the days around it pay the normal fee

```text
A  ID: TC-37 | Unit | Pri 1 | Rule: BR-06
   Precondition: Fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   Input: Same promotion; payment the day before and the day after
   Boundary: one day before (2026-12-09) and one day after (2026-12-21)
   Expected: Fee 2.50 on both days
   Examples: 350.00 on 12-09 -> 2.50; on 12-21 -> 2.50
   Code: FeeCalculatorTest#tc37_dayBeforeAndAfterPromotionPayNormalFee

B  Scenario: Promotion: the days around it pay the normal fee
   Given fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   When an ElectroCo bill of 350.00 is paid on 2026-12-09 and on 2026-12-21
   Then fee 2.50 on both days
```

#### TC-38 - Promotion applies only to the chosen biller

```text
A  ID: TC-38 | Unit | Pri 1 | Rule: BR-06
   Precondition: Fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   Input: Promotion on ElectroCo; payment to AquaCo during the period
   Boundary: another biller (AquaCo) on a promotion day
   Expected: Fee 2.50 (only the chosen biller gets fee 0)
   Examples: water 350.00 to AquaCo on 12-15 -> 2.50
   Code: FeeCalculatorTest#tc38_promotionAppliesOnlyToTheChosenBiller

B  Scenario: Promotion applies only to the chosen biller
   Given fee rules of the brief (section 2.6), half up; promotion on ElectroCo 2026-12-10 to 2026-12-20, inclusive
   When a water bill of 350.00 is paid to AquaCo on 2026-12-15
   Then fee 2.50 (only the chosen biller gets fee 0)
```

#### TC-39 - Total is bill plus fee

```text
A  ID: TC-39 | Unit | Pri 1 | Rule: FR-8, BR-12
   Precondition: Fee rules of the brief (section 2.6), half up; no promotion
   Input: Bill 350.00 with fee 2.50
   Boundary: none
   Expected: Total 352.50
   Examples: 350.00 + 2.50 = 352.50
   Code: FeeCalculatorTest#tc39_totalIsBillPlusFee

B  Scenario: Total is bill plus fee
   Given fee rules of the brief (section 2.6), half up; no promotion
   When the total of a 350.00 electricity bill is calculated
   Then total 352.50
```

### 5. Payment limits and fraud checks (decision AMB-02: limits apply to the bill amount, not the fee)

#### TC-40 - Reject a payment below the minimum

```text
A  ID: TC-40 | Integration | Pri 1 | Rule: BR-02, FR-18
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   Input: Pay 4.99 (verified customer)
   Boundary: just below the minimum: 4.99 (minimum 5.00)
   Expected: Rejected, reason: below minimum; no hold
   Examples: 4.99 < 5.00 -> rejected, below minimum
   Code: LimitPolicyTest#tc40_belowMinimumIsRejected

B  Scenario: Reject a payment below the minimum
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   When the customer pays 4.99
   Then rejected, reason: below minimum
   And no hold
```

#### TC-41 - Accept a payment on the minimum

```text
A  ID: TC-41 | Integration | Pri 1 | Rule: BR-02
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   Input: Pay 5.00 (verified customer)
   Boundary: on the minimum: 5.00
   Expected: Accepted
   Examples: 5.00 >= 5.00 -> accepted
   Code: LimitPolicyTest#tc41_exactlyTheMinimumIsAccepted

B  Scenario: Accept a payment on the minimum
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   When the customer pays 5.00
   Then accepted
```

#### TC-42 - Accept a payment on the maximum

```text
A  ID: TC-42 | Integration | Pri 1 | Rule: BR-02
   Precondition: Verified customer, logged in; wallet: available 20,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   Input: Pay 10,000.00 (verified customer)
   Boundary: on the maximum: 10,000.00
   Expected: Accepted
   Examples: 10,000.00 <= 10,000.00 -> accepted
   Code: LimitPolicyTest#tc42_exactlyTheMaximumIsAccepted

B  Scenario: Accept a payment on the maximum
   Given verified customer, logged in; wallet: available 20,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   When the customer pays 10,000.00
   Then accepted
```

#### TC-43 - Reject a payment above the maximum

```text
A  ID: TC-43 | Integration | Pri 1 | Rule: BR-02, FR-18
   Precondition: Verified customer, logged in; wallet: available 20,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   Input: Pay 10,000.01 (verified customer)
   Boundary: just above the maximum: 10,000.01
   Expected: Rejected, reason: above maximum; no hold
   Examples: 10,000.01 > 10,000.00 -> rejected, above maximum
   Code: LimitPolicyTest#tc43_aboveMaximumIsRejected

B  Scenario: Reject a payment above the maximum
   Given verified customer, logged in; wallet: available 20,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   When the customer pays 10,000.01
   Then rejected, reason: above maximum
   And no hold
```

#### TC-44 - Reject zero and negative amounts

```text
A  ID: TC-44 | Integration | Pri 2 | Rule: BR-02, FR-18
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   Input: Pay 0.00 and -5.00
   Boundary: 0.00 is the edge of invalid; -5.00 is negative
   Expected: Rejected; no payment advances
   Examples: 0.00 and -5.00 -> rejected
   Code: LimitPolicyTest#tc44_zeroAndNegativeAmountsAreRejected

B  Scenario: Reject zero and negative amounts
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   When the customer pays 0.00 and then -5.00
   Then rejected
   And no payment advances
```

#### TC-45 - Basic customer pays exactly the daily limit

```text
A  ID: TC-45 | Integration | Pri 1 | Rule: BR-01, AMB-02
   Precondition: Customer is Basic and logged in (daily limit 5,000.00); wallet: available 6,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   Input: Basic customer pays 5,000.00 with nothing paid earlier that day
   Boundary: on the Basic daily limit (5,000.00); the 2.50 fee is not counted (AMB-02)
   Expected: Accepted (the 2.50 fee is not counted, AMB-02)
   Examples: 0.00 + 5,000.00 = 5,000.00 <= 5,000.00 -> accepted
   Code: LimitPolicyTest#tc45_basicCanPayExactlyTheDailyLimitInOnePayment

B  Scenario: Basic customer pays exactly the daily limit
   Given customer is Basic and logged in (daily limit 5,000.00); wallet: available 6,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s
   When the customer pays 5,000.00
   Then accepted (the 2.50 fee is not counted, AMB-02)
```

#### TC-46 - Basic daily total exactly 5,000.00

```text
A  ID: TC-46 | Integration | Pri 1 | Rule: BR-01
   Precondition: Customer is Basic and logged in (daily limit 5,000.00); wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 4,000.00; biller answers within 10 s
   Input: Basic customer already paid 4,000.00 today; pays 1,000.00
   Boundary: daily total on the edge: 5,000.00
   Expected: Accepted (daily total 5,000.00)
   Examples: 4,000.00 + 1,000.00 = 5,000.00 -> accepted
   Code: LimitPolicyTest#tc46_basicDailyTotalExactlyAtTheLimitIsAccepted

B  Scenario: Basic daily total exactly 5,000.00
   Given customer is Basic and logged in (daily limit 5,000.00); wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 4,000.00; biller answers within 10 s
   When the customer pays 1,000.00
   Then accepted (daily total 5,000.00)
```

#### TC-47 - Basic daily total 0.01 above the limit

```text
A  ID: TC-47 | Integration | Pri 1 | Rule: BR-01, FR-18
   Precondition: Customer is Basic and logged in (daily limit 5,000.00); wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 4,000.00; biller answers within 10 s
   Input: Basic customer already paid 4,000.00 today; pays 1,000.01
   Boundary: daily total just across the edge: 5,000.01
   Expected: Rejected, reason: daily limit; no hold
   Examples: 4,000.00 + 1,000.01 = 5,000.01 > 5,000.00 -> rejected, daily limit
   Code: LimitPolicyTest#tc47_basicDailyTotalAboveTheLimitIsRejected

B  Scenario: Basic daily total 0.01 above the limit
   Given customer is Basic and logged in (daily limit 5,000.00); wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 4,000.00; biller answers within 10 s
   When the customer pays 1,000.01
   Then rejected, reason: daily limit
   And no hold
```

#### TC-48 - Verified daily total exactly 30,000.00

```text
A  ID: TC-48 | Integration | Pri 1 | Rule: BR-01
   Precondition: Verified customer, logged in; wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 29,000.00 (daily limit 30,000.00); biller answers within 10 s
   Input: Verified customer already paid 29,000.00 today; pays 1,000.00
   Boundary: daily total on the edge: 30,000.00
   Expected: Accepted (daily total 30,000.00)
   Examples: 29,000.00 + 1,000.00 = 30,000.00 -> accepted
   Code: LimitPolicyTest#tc48_verifiedDailyTotalExactlyAtTheLimitIsAccepted

B  Scenario: Verified daily total exactly 30,000.00
   Given verified customer, logged in; wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 29,000.00 (daily limit 30,000.00); biller answers within 10 s
   When the customer pays 1,000.00
   Then accepted (daily total 30,000.00)
```

#### TC-49 - Verified daily total 0.01 above the limit

```text
A  ID: TC-49 | Integration | Pri 1 | Rule: BR-01, FR-18
   Precondition: Verified customer, logged in; wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 29,000.00 (daily limit 30,000.00); biller answers within 10 s
   Input: Verified customer already paid 29,000.00 today; pays 1,000.01
   Boundary: daily total just across the edge: 30,000.01
   Expected: Rejected, reason: daily limit; no hold
   Examples: 29,000.00 + 1,000.01 = 30,000.01 > 30,000.00 -> rejected, daily limit
   Code: LimitPolicyTest#tc49_verifiedDailyTotalAboveTheLimitIsRejected

B  Scenario: Verified daily total 0.01 above the limit
   Given verified customer, logged in; wallet: available 2,000.00 EGP, held 0.00 EGP; already paid today: 29,000.00 (daily limit 30,000.00); biller answers within 10 s
   When the customer pays 1,000.01
   Then rejected, reason: daily limit
   And no hold
```

#### TC-50 - The daily total restarts at midnight Cairo time

```text
A  ID: TC-50 | Integration | Pri 2 | Rule: BR-01, AMB-01
   Precondition: Customer is Basic and logged in (daily limit 5,000.00); wallet: available 12,000.00 EGP, held 0.00 EGP; payment 1 of 5,000.00 is made at 23:59 Cairo time (daily total 5,000.00); biller answers within 10 s
   Input: Payment at 23:59 and another at 00:01 Cairo time
   Boundary: midnight Cairo (00:00): 23:59 belongs to day D, 00:01 to day D+1
   Expected: The second payment counts in a new day (AMB-01)
   Examples: 00:01: new day, total 0.00 + 5,000.00 = 5,000.00 -> counted in the new day
   Code: CairoDayTest#tc50_paymentsBeforeAndAfterCairoMidnightCountInDifferentDays, CairoDayTest#tc50b_theDayFollowsCairoDaylightSavingTime

B  Scenario: The daily total restarts at midnight Cairo time
   Given customer is Basic and logged in (daily limit 5,000.00); wallet: available 12,000.00 EGP, held 0.00 EGP; payment 1 of 5,000.00 is made at 23:59 Cairo time (daily total 5,000.00); biller answers within 10 s
   When the customer pays 5,000.00 again at 00:01 Cairo time
   Then the second payment counts in a new day (AMB-01)
```

#### TC-51 - Five payments within 60 seconds

```text
A  ID: TC-51 | Integration | Pri 1 | Rule: BR-08
   Precondition: Verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s; fake clock; attempts at 0, 10, 20, 30, 40 s
   Input: Five payments within 60 seconds
   Boundary: the 5th attempt is the last one allowed (the rule is 'more than 5')
   Expected: All five accepted
   Examples: attempts 1 to 5 -> accepted
   Code: VelocityRuleTest#tc51_fiveAttemptsWithinSixtySecondsAreAccepted

B  Scenario: Five payments within 60 seconds
   Given verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; no payment earlier today; biller answers within 10 s; fake clock; attempts at 0, 10, 20, 30, 40 s
   When the customer makes five payments within 60 seconds
   Then all five accepted
```

#### TC-52 - Sixth payment within 60 seconds

```text
A  ID: TC-52 | Integration | Pri 1 | Rule: BR-08, FR-19
   Precondition: Verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; five payments were accepted at 0, 10, 20, 30, 40 s; biller answers within 10 s
   Input: Sixth payment within the same 60 seconds
   Boundary: the 6th attempt (at 50 s)
   Expected: Rejected; account blocked for 10 minutes
   Examples: 6th at 50 s -> rejected; blocked until 50 s + 10 min
   Code: VelocityRuleTest#tc52_sixthAttemptIsRejectedAndTheAccountIsBlockedForTenMinutes

B  Scenario: Sixth payment within 60 seconds
   Given verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; five payments were accepted at 0, 10, 20, 30, 40 s; biller answers within 10 s
   When the customer makes a sixth payment at 50 s
   Then rejected
   And account blocked for 10 minutes
```

#### TC-53 - The velocity block lasts 10 minutes

```text
A  ID: TC-53 | Integration | Pri 1 | Rule: BR-08, FR-19
   Precondition: Verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; the account was blocked by the velocity rule at time T (the 6th attempt); biller answers within 10 s
   Input: Account blocked by velocity; try at +9 min 59 s and +10 min 01 s
   Boundary: 9 min 59 s after T (inside) and 10 min 01 s after T (outside); exactly 10:00 is not tested
   Expected: Rejected at 9:59; accepted at 10:01
   Examples: T + 9:59 -> rejected; T + 10:01 -> accepted
   Code: VelocityRuleTest#tc53_theBlockEndsAfterTenMinutes

B  Scenario: The velocity block lasts 10 minutes
   Given verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; the account was blocked by the velocity rule at time T (the 6th attempt); biller answers within 10 s
   When the customer tries to pay at T + 9 min 59 s and at T + 10 min 01 s
   Then rejected at 9:59
   And accepted at 10:01
```

#### TC-54 - The 60-second window slides

```text
A  ID: TC-54 | Integration | Pri 2 | Rule: BR-08, AMB-06
   Precondition: Verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; five payments were accepted at 0, 10, 20, 30, 40 s; biller answers within 10 s
   Input: Payments at 0, 10, 20, 30, 40 s; sixth at 61 s
   Boundary: the 6th attempt at 61 s: the first attempt (0 s) has left the 60 s window
   Expected: Sixth accepted (sliding window, AMB-06)
   Examples: window at 61 s holds 10, 20, 30, 40 = 4 attempts -> the 6th is accepted
   Code: VelocityRuleTest#tc54_theWindowSlides

B  Scenario: The 60-second window slides
   Given verified customer, logged in; wallet: available 5,000.00 EGP, held 0.00 EGP; five payments were accepted at 0, 10, 20, 30, 40 s; biller answers within 10 s
   When the customer makes a sixth payment at 61 s
   Then sixth accepted (sliding window, AMB-06)
```

#### TC-55 - A blocked account cannot pay

```text
A  ID: TC-55 | Integration | Pri 1 | Rule: FR-21
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; support employee logged in
   Input: Support blocks an account, then the customer pays
   Boundary: state change active -> blocked
   Expected: Rejected; no hold; wallet still viewable
   Examples: blocked: payment rejected, wallet still viewable
   Code: FraudPendingTest#tc55_aBlockedAccountCannotPay

B  Scenario: A blocked account cannot pay
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; support employee logged in
   When support blocks the account, then the customer tries to pay and to view the wallet
   Then rejected
   And no hold
   And wallet still viewable
```

#### TC-56 - An unblocked account can pay again

```text
A  ID: TC-56 | Integration | Pri 2 | Rule: FR-21
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; support employee logged in; the account is blocked
   Input: Support unblocks the account, then the customer pays
   Boundary: state change blocked -> active
   Expected: Accepted
   Examples: after unblock: payment accepted
   Code: FraudPendingTest#tc56_anUnblockedAccountCanPayAgain

B  Scenario: An unblocked account can pay again
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; support employee logged in; the account is blocked
   When support unblocks the account, then the customer pays
   Then accepted
```

#### TC-57 - A fraud rejection leaves no trace on the wallet

```text
A  ID: TC-57 | Integration | Pri 1 | Rule: SM-2
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; A payment of 4.99 will be rejected by the amount rule
   Input: Any fraud rejection
   Boundary: the rejection happens before the hold
   Expected: Status Rejected; no ledger entry; available unchanged
   Examples: available stays 1,000.00; ledger entry count unchanged
   Code: FraudPendingTest#tc57_aFraudRejectionLeavesNoTrace

B  Scenario: A fraud rejection leaves no trace on the wallet
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; A payment of 4.99 will be rejected by the amount rule
   When a payment is rejected by a fraud rule
   Then status Rejected
   And no ledger entry
   And available unchanged
```

### 6. Payment life cycle (state machine)

#### TC-58 - All nine allowed transitions

```text
A  ID: TC-58 | Unit | Pri 1 | Rule: SM-1 to SM-9, FR-11
   Precondition: Payment objects exist in each source state of the table in section 2.5
   Input: Apply each of the 9 allowed transitions
   Boundary: exactly the 9 transitions SM-1 to SM-9, no more
   Expected: All succeed: Initiated to FundsHeld or Rejected; FundsHeld to SentToBiller; SentToBiller to Completed, Failed or Unknown; Unknown to Completed or Failed; Failed to Refunded
   Examples: Initiated -> FundsHeld | Initiated -> Rejected | FundsHeld -> SentToBiller | SentToBiller -> Completed | Failed | Unknown | Unknown -> Completed | Failed | Failed -> Refunded
   Code: PaymentStateMachineTest#tc58_everyAllowedTransitionSucceeds

B  Scenario: All nine allowed transitions
   Given payment objects exist in each source state of the table in section 2.5
   When each of the 9 allowed transitions is applied
   Then all succeed: Initiated to FundsHeld or Rejected
   And FundsHeld to SentToBiller
   And SentToBiller to Completed, Failed or Unknown
   And unknown to Completed or Failed
   And failed to Refunded
```

#### TC-59 - Illegal transitions are refused

```text
A  ID: TC-59 | Unit | Pri 1 | Rule: FR-11
   Precondition: Payment objects exist in the source states of the pairs below
   Input: Try Initiated to Completed, FundsHeld to Completed, SentToBiller to Refunded, Completed to Failed, Completed to Refunded, Unknown to Refunded, Rejected to FundsHeld, Refunded to Completed
   Boundary: 8 illegal pairs, including Unknown -> Refunded and every move out of a final state; the code also checks all 55 illegal pairs of the 64
   Expected: Each is refused; state and ledger unchanged
   Examples: Initiated -> Completed | FundsHeld -> Completed | SentToBiller -> Refunded | Completed -> Failed | Completed -> Refunded | Unknown -> Refunded | Rejected -> FundsHeld | Refunded -> Completed
   Code: PaymentStateMachineTest#tc59_listedIllegalTransitionsAreRefused, PaymentStateMachineTest#tc59b_onlyTheNineAllowedPairsPassAmongAllSixtyFour

B  Scenario: Illegal transitions are refused
   Given payment objects exist in the source states of the pairs below
   When each of the 8 illegal transitions is attempted
   Then each is refused
   And state and ledger unchanged
```

#### TC-60 - State history is recorded

```text
A  ID: TC-60 | Integration | Pri 2 | Rule: FR-20, FR-25
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   Input: Run one payment through Initiated, FundsHeld, SentToBiller, Completed
   Boundary: 3 transitions give 3 history rows
   Expected: payment_state_history has 3 rows with from, to, reason and time
   Examples: Initiated -> FundsHeld -> SentToBiller -> Completed = 3 rows
   Code: PaymentLifecyclePendingTest#tc60_stateHistoryIsRecorded

B  Scenario: State history is recorded
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s
   When one payment runs through Initiated, FundsHeld, SentToBiller and Completed
   Then payment_state_history has 3 rows with from, to, reason and time
```

### 7. Payment outcomes with billers

#### TC-61 - Happy path with ElectroCo

```text
A  ID: TC-61 | System | Pri 1 | Rule: FR-9, FR-22, SM-1, SM-3, SM-4
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers 'paid' in under 1 s; bill 350.00, fee 2.50
   Input: Customer pays ElectroCo 350.00 from 1,000.00 (happy path)
   Boundary: none (normal valid input, no edge)
   Expected: Completed; available 647.50; held 0.00; PayLink fee income 2.50; ledger has Hold and Capture; SMS and push sent
   Examples: 1,000.00 - 352.50 = 647.50 available; fee income 2.50
   Code: BillerOutcomesPendingTest#tc61_happyPathWithElectroco

B  Scenario: Happy path with ElectroCo
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers 'paid' in under 1 s; bill 350.00, fee 2.50
   When the customer pays an ElectroCo bill of 350.00
   Then completed
   And available 647.50
   And held 0.00
   And PayLink fee income 2.50
   And ledger has Hold and Capture
   And SMS and push sent
```

#### TC-62 - AquaCo refuses the payment

```text
A  ID: TC-62 | System | Pri 1 | Rule: HC-3, SM-5, FR-12
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the AquaCo mock is set to refuse with an error code
   Input: AquaCo refuses with an error code
   Boundary: none (normal valid input, no edge)
   Expected: Failed; hold released; available back to 1,000.00; SMS contains a clear reason mapped from the code
   Examples: 1,000.00 available again after the release
   Code: BillerOutcomesPendingTest#tc62_aquacoRefusesThePayment

B  Scenario: AquaCo refuses the payment
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the AquaCo mock is set to refuse with an error code
   When the customer pays an AquaCo bill and AquaCo refuses with an error code
   Then failed
   And hold released
   And available back to 1,000.00
   And SMS contains a clear reason mapped from the code
```

#### TC-63 - ElectroCo answers after 12 seconds

```text
A  ID: TC-63 | System | Pri 1 | Rule: HC-2, BR-09, SM-6
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers after 12 s (timeout is 10 s)
   Input: ElectroCo answers after 12 seconds
   Boundary: 12 s is 2 s over the 10 s timeout
   Expected: Unknown; funds stay held; customer told it is being processed
   Examples: 12 s > 10 s -> Unknown; hold stays
   Code: BillerOutcomesPendingTest#tc63_electrocoAnswersAfter12Seconds

B  Scenario: ElectroCo answers after 12 seconds
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers after 12 s (timeout is 10 s)
   When the customer pays ElectroCo and the answer arrives after 12 seconds
   Then unknown
   And funds stay held
   And customer told it is being processed
```

#### TC-64 - ElectroCo answers after 9 seconds

```text
A  ID: TC-64 | Integration | Pri 2 | Rule: BR-09
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers 'paid' after 9 s (timeout is 10 s)
   Input: ElectroCo answers after 9 seconds (timeout 10 s)
   Boundary: 9 s is 1 s under the timeout; exactly 10.0 s is not tested (C-1)
   Expected: Completed (not Unknown)
   Examples: 9 s < 10 s -> Completed
   Code: BillerOutcomesPendingTest#tc64_electrocoAnswersAfter9Seconds

B  Scenario: ElectroCo answers after 9 seconds
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock answers 'paid' after 9 s (timeout is 10 s)
   When the customer pays ElectroCo and the answer arrives after 9 seconds
   Then completed (not Unknown)
```

#### TC-65 - Unknown payment is re-queried 3 times

```text
A  ID: TC-65 | Integration | Pri 1 | Rule: BR-10, FR-13
   Precondition: A payment became Unknown at time T (funds held); fake clock; the mock biller never answers the status queries
   Input: Unknown payment; fake clock advances 1, 5 and 15 minutes with no answer
   Boundary: queries at T + 60 s, T + 300 s, T + 900 s; no 4th query (AMB-10)
   Expected: Exactly 3 status queries (at 60 s, 300 s, 900 s); no fourth; status stays Unknown
   Examples: 3 queries, then stop; status stays Unknown
   Code: BillerOutcomesPendingTest#tc65_unknownPaymentIsReQueried3

B  Scenario: Unknown payment is re-queried 3 times
   Given A payment became Unknown at time T (funds held); fake clock; the mock biller never answers the status queries
   When the fake clock advances 1, 5 and 15 minutes and then further
   Then exactly 3 status queries (at 60 s, 300 s, 900 s)
   And no fourth
   And status stays Unknown
```

#### TC-66 - Re-query at 5 minutes says paid

```text
A  ID: TC-66 | Integration | Pri 1 | Rule: SM-7, BR-10
   Precondition: A payment became Unknown at time T (funds held); fake clock; the mock biller answers 'paid' to the query at T + 5 min
   Input: Unknown payment; the re-query at 5 minutes says paid
   Boundary: success on the 2nd of the 3 queries
   Expected: Completed; funds captured once; commission recorded once
   Examples: Unknown -> Completed; one Capture; one commission
   Code: BillerOutcomesPendingTest#tc66_reQueryAt5MinutesSays

B  Scenario: Re-query at 5 minutes says paid
   Given A payment became Unknown at time T (funds held); fake clock; the mock biller answers 'paid' to the query at T + 5 min
   When the re-query at 5 minutes returns 'paid'
   Then completed
   And funds captured once
   And commission recorded once
```

#### TC-67 - Re-query says refused

```text
A  ID: TC-67 | Integration | Pri 1 | Rule: SM-8, SM-9
   Precondition: A payment became Unknown at time T (funds held); the mock biller answers 'refused' to a status query
   Input: Unknown payment; the re-query says refused
   Boundary: refusal found by a re-query
   Expected: Failed, then hold released, then Refunded
   Examples: Unknown -> Failed -> Release -> Refunded
   Code: BillerOutcomesPendingTest#tc67_reQuerySaysRefused

B  Scenario: Re-query says refused
   Given A payment became Unknown at time T (funds held); the mock biller answers 'refused' to a status query
   When a re-query returns 'refused'
   Then failed, then hold released, then Refunded
```

#### TC-68 - All three re-queries unanswered

```text
A  ID: TC-68 | Integration | Pri 1 | Rule: Section 2.5, BR-10
   Precondition: A payment became Unknown at time T (funds held); fake clock; the mock biller never answers the status queries
   Input: Unknown payment after all 3 re-queries are unanswered
   Boundary: after the 3rd query (15 min) nothing more happens
   Expected: Still Unknown; hold still Active; no Release entry; no Refunded
   Examples: still Unknown; hold Active; no Release; no Refunded
   Code: BillerOutcomesPendingTest#tc68_allThreeReQueriesUnanswered

B  Scenario: All three re-queries unanswered
   Given A payment became Unknown at time T (funds held); fake clock; the mock biller never answers the status queries
   When the fake clock passes the 3rd re-query and one more hour
   Then still Unknown
   And hold still Active
   And no Release entry
   And no Refunded
```

#### TC-69 - TopUpNet replies 'accepted'

```text
A  ID: TC-69 | Integration | Pri 1 | Rule: FR-14, AMB-09
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the TopUpNet mock replies 'accepted' and has not yet called back
   Input: TopUpNet replies accepted
   Boundary: the time between 'accepted' and the callback
   Expected: Status stays SentToBiller; funds held; no Capture
   Examples: SentToBiller; funds held; no Capture
   Code: BillerOutcomesPendingTest#tc69_topupnetRepliesAccepted

B  Scenario: TopUpNet replies 'accepted'
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the TopUpNet mock replies 'accepted' and has not yet called back
   When the customer pays a TopUpNet top-up and TopUpNet replies accepted
   Then status stays SentToBiller
   And funds held
   And no Capture
```

#### TC-70 - TopUpNet callback says success

```text
A  ID: TC-70 | Integration | Pri 1 | Rule: FR-14, SM-4
   Precondition: A TopUpNet payment is SentToBiller (funds held)
   Input: TopUpNet callback success arrives later
   Boundary: none (normal valid input, no edge)
   Expected: Completed; funds captured
   Examples: success callback -> Completed; funds captured
   Code: BillerOutcomesPendingTest#tc70_topupnetCallbackSaysSuccess

B  Scenario: TopUpNet callback says success
   Given A TopUpNet payment is SentToBiller (funds held)
   When the TopUpNet callback 'success' arrives later
   Then completed
   And funds captured
```

#### TC-71 - TopUpNet sends the success callback twice

```text
A  ID: TC-71 | System | Pri 1 | Rule: HC-6, FR-14
   Precondition: A TopUpNet payment is SentToBiller (funds held)
   Input: TopUpNet sends the success callback twice
   Boundary: the second identical callback
   Expected: Completed once; one Capture entry; second callback ignored and logged
   Examples: 1st -> Completed; 2nd -> ignored and logged; one Capture
   Code: BillerOutcomesPendingTest#tc71_topupnetSendsTheSuccessCallbackTwice

B  Scenario: TopUpNet sends the success callback twice
   Given A TopUpNet payment is SentToBiller (funds held)
   When TopUpNet sends the 'success' callback twice
   Then completed once
   And one Capture entry
   And second callback ignored and logged
```

#### TC-72 - TopUpNet callback says failed

```text
A  ID: TC-72 | Integration | Pri 1 | Rule: FR-14, SM-5
   Precondition: A TopUpNet payment is SentToBiller (funds held)
   Input: TopUpNet callback says failed
   Boundary: none (normal valid input, no edge)
   Expected: Failed; hold released
   Examples: failed callback -> Failed; hold released
   Code: BillerOutcomesPendingTest#tc72_topupnetCallbackSaysFailed

B  Scenario: TopUpNet callback says failed
   Given A TopUpNet payment is SentToBiller (funds held)
   When the TopUpNet callback 'failed' arrives
   Then failed
   And hold released
```

#### TC-73 - Callback with an unknown payment reference

```text
A  ID: TC-73 | Integration | Pri 2 | Rule: FR-14
   Precondition: No payment has the reference REF-UNKNOWN
   Input: Callback with an unknown payment reference
   Boundary: reference that matches no payment
   Expected: Rejected and logged; no state change
   Examples: rejected and logged; no state change
   Code: BillerOutcomesPendingTest#tc73_callbackWithAnUnknownPaymentReference

B  Scenario: Callback with an unknown payment reference
   Given no payment has the reference REF-UNKNOWN
   When TopUpNet sends a callback with the reference REF-UNKNOWN
   Then rejected and logged
   And no state change
```

#### TC-74 - One biller down, another still works

```text
A  ID: TC-74 | Integration | Pri 1 | Rule: NFR Resilience
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock times out on every call; the AquaCo mock is healthy
   Input: ElectroCo is down (all calls time out); a customer pays AquaCo meanwhile
   Boundary: one biller down while another is up
   Expected: AquaCo payment Completed; ElectroCo payments go Unknown
   Examples: AquaCo Completed; ElectroCo Unknown
   Code: BillerOutcomesPendingTest#tc74_oneBillerDownAnotherStillWorks

B  Scenario: One biller down, another still works
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; the ElectroCo mock times out on every call; the AquaCo mock is healthy
   When a customer pays AquaCo while ElectroCo payments time out
   Then AquaCo payment Completed
   And ElectroCo payments go Unknown
```

### 8. Idempotency and duplicates (decision AMB-05: per customer, kept 24 hours, conflicting reuse rejected)

#### TC-75 - Same payment sent twice with the same key

```text
A  ID: TC-75 | System | Pri 1 | Rule: HC-1, FR-10
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s; idempotency key K1 has not been used
   Input: Send the same payment twice with the same key
   Boundary: the second identical request
   Expected: One payment, one hold, one charge; second response returns the first result
   Examples: 1 payment, 1 hold, 1 charge; 2nd response = 1st result
   Code: IdempotencyPendingTest#tc75_samePaymentSentTwiceWithThe

B  Scenario: Same payment sent twice with the same key
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s; idempotency key K1 has not been used
   When the same payment request with key K1 is sent twice
   Then one payment, one hold, one charge
   And second response returns the first result
```

#### TC-76 - Repeat after the payment completed

```text
A  ID: TC-76 | Integration | Pri 1 | Rule: FR-10
   Precondition: Verified customer, logged in; payment P1 with key K1 is Completed (wallet 647.50); K1 is inside the 24 h retention (AMB-05)
   Input: Repeat the request after the payment completed
   Boundary: repeat inside the 24 h window
   Expected: Original result returned; wallet unchanged; no second Hold
   Examples: original result returned; wallet unchanged; no second Hold
   Code: IdempotencyPendingTest#tc76_repeatAfterThePaymentCompleted

B  Scenario: Repeat after the payment completed
   Given verified customer, logged in; payment P1 with key K1 is Completed (wallet 647.50); K1 is inside the 24 h retention (AMB-05)
   When the same request with key K1 is sent again
   Then original result returned
   And wallet unchanged
   And no second Hold
```

#### TC-77 - Same key with a different amount

```text
A  ID: TC-77 | Integration | Pri 1 | Rule: AMB-05
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; payment P1 with key K1 and amount 350.00 exists
   Input: Same key, different amount
   Boundary: same key, amount differs (350.00 vs 360.00)
   Expected: Conflict error; no new payment
   Examples: conflict error; no new payment
   Code: IdempotencyPendingTest#tc77_sameKeyWithADifferentAmount

B  Scenario: Same key with a different amount
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; payment P1 with key K1 and amount 350.00 exists
   When key K1 is reused with the amount 360.00
   Then conflict error
   And no new payment
```

#### TC-78 - Same key used by two customers

```text
A  ID: TC-78 | Integration | Pri 2 | Rule: AMB-05
   Precondition: Two customers A and B are logged in (each with enough funds)
   Input: Same key used by two different customers
   Boundary: key uniqueness is per customer (AMB-05)
   Expected: Two separate payments
   Examples: two separate payments
   Code: IdempotencyPendingTest#tc78_sameKeyUsedByTwoCustomers

B  Scenario: Same key used by two customers
   Given two customers A and B are logged in (each with enough funds)
   When customers A and B both send a payment with key K1
   Then two separate payments
```

#### TC-79 - Same data with a new key

```text
A  ID: TC-79 | Integration | Pri 2 | Rule: FR-10
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; payment P1 with key K1 exists
   Input: Same data with a new key
   Boundary: a different key means a different payment
   Expected: A second, separate payment is created
   Examples: a second, separate payment
   Code: IdempotencyPendingTest#tc79_sameDataWithANewKey

B  Scenario: Same data with a new key
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; payment P1 with key K1 exists
   When the same data is sent with the new key K2
   Then A second, separate payment is created
```

#### TC-80 - Two simultaneous requests with the same key

```text
A  ID: TC-80 | Integration | Pri 1 | Rule: HC-1, FR-10
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s; key K1 has not been used
   Input: Two simultaneous requests with the same key
   Boundary: race: both requests arrive at the same moment
   Expected: Exactly one payment row exists (database UNIQUE decides); both callers get the same result
   Examples: 1 payment row (UNIQUE key decides); same result for both callers
   Code: IdempotencyPendingTest#tc80_twoSimultaneousRequestsWithTheSame

B  Scenario: Two simultaneous requests with the same key
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; no payment earlier today; biller answers within 10 s; key K1 has not been used
   When two requests with key K1 arrive at the same moment
   Then exactly one payment row exists (database UNIQUE decides)
   And both callers get the same result
```

### 9. Agent payments and commission (decision AMB-04: the customer wallet is charged)

#### TC-81 - Agent pays electricity for a customer

```text
A  ID: TC-81 | System | Pri 1 | Rule: FR-17, BR-07, AMB-04
   Precondition: An agent is logged in; agent wallet 0.00; customer wallet: available 1,000.00 EGP; ElectroCo bill 350.00, fee 2.50 (AMB-04); biller answers within 10 s
   Input: Agent pays electricity 350.00 for a customer
   Boundary: none (normal valid input, no edge)
   Expected: Customer wallet charged 352.50; payment shows the agent; on Completed the agent wallet gets +1.00 (40% of 2.50)
   Examples: customer 1,000.00 - 352.50 = 647.50; agent 0.00 + 1.00 (40% x 2.50)
   Code: AgentCommissionPendingTest#tc81_agentPaysElectricityForACustomer

B  Scenario: Agent pays electricity for a customer
   Given an agent is logged in; agent wallet 0.00; customer wallet: available 1,000.00 EGP; ElectroCo bill 350.00, fee 2.50 (AMB-04); biller answers within 10 s
   When the agent pays the electricity bill of 350.00 for the customer
   Then customer wallet charged 352.50
   And payment shows the agent
   And on Completed the agent wallet gets +1.00 (40% of 2.50)
```

#### TC-82 - Agent commission on a mobile top-up

```text
A  ID: TC-82 | Unit | Pri 1 | Rule: BR-07
   Precondition: Fee rules as in the brief; no promotion; commission rate 40% (BR-07)
   Input: Agent pays mobile top-up 100.00
   Boundary: none (normal valid input, no edge)
   Expected: Fee 1.50; commission 0.60
   Examples: fee 100.00 x 1.5% = 1.50; commission 1.50 x 40% = 0.60
   Code: CommissionCalculatorTest#tc82_commissionIsFortyPercentOfTheFee

B  Scenario: Agent commission on a mobile top-up
   Given fee rules as in the brief; no promotion; commission rate 40% (BR-07)
   When the agent pays a mobile top-up of 100.00
   Then fee 1.50
   And commission 0.60
```

#### TC-83 - No commission when the fee is zero

```text
A  ID: TC-83 | Unit | Pri 2 | Rule: BR-07, BR-06
   Precondition: A promotion makes the fee 0.00 (AMB-08); commission rate 40% (BR-07)
   Input: Agent payment during a promotion (fee 0.00)
   Boundary: fee 0.00 is the lowest possible commission base
   Expected: Commission 0.00 (AMB-08)
   Examples: 40% x 0.00 = 0.00
   Code: CommissionCalculatorTest#tc83_noCommissionWhenThePromotionMakesTheFeeZero

B  Scenario: No commission when the fee is zero
   Given A promotion makes the fee 0.00 (AMB-08); commission rate 40% (BR-07)
   When the agent pays during the promotion
   Then commission 0.00 (AMB-08)
```

#### TC-84 - No commission on a Failed payment

```text
A  ID: TC-84 | Integration | Pri 1 | Rule: BR-07
   Precondition: An agent payment is SentToBiller (funds held); the biller refuses the payment
   Input: Agent payment ends Failed
   Boundary: none (normal valid input, no edge)
   Expected: No commission entry
   Examples: Failed -> no commission entry
   Code: AgentCommissionPendingTest#tc84_noCommissionOnAFailedPayment

B  Scenario: No commission on a Failed payment
   Given an agent payment is SentToBiller (funds held); the biller refuses the payment
   When the agent payment ends Failed
   Then no commission entry
```

#### TC-85 - Commission only after Completed

```text
A  ID: TC-85 | Integration | Pri 1 | Rule: BR-07, SM-7
   Precondition: An agent payment is Unknown (funds held); later the biller confirms the payment
   Input: Agent payment goes Unknown, later Completed
   Boundary: the moment of commission: only at Completed
   Expected: No commission while Unknown; exactly one commission after Completed
   Examples: while Unknown: 0 commission entries; after Completed: exactly 1
   Code: AgentCommissionPendingTest#tc85_commissionOnlyAfterCompleted

B  Scenario: Commission only after Completed
   Given an agent payment is Unknown (funds held); later the biller confirms the payment
   When the agent payment goes Unknown and later Completed
   Then no commission while Unknown
   And exactly one commission after Completed
```

#### TC-86 - No agent, no commission

```text
A  ID: TC-86 | Integration | Pri 2 | Rule: BR-07
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s
   Input: Customer pays without an agent
   Boundary: none (normal valid input, no edge)
   Expected: No commission entry
   Examples: 0 commission entries
   Code: AgentCommissionPendingTest#tc86_noAgentNoCommission

B  Scenario: No agent, no commission
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s
   When the customer pays without an agent
   Then no commission entry
```

#### TC-87 - Agent token on an admin endpoint

```text
A  ID: TC-87 | Integration | Pri 2 | Rule: FR-17, AMB-03
   Precondition: An agent is logged in
   Input: Agent token calls an admin endpoint
   Boundary: role Agent is below the required role Admin
   Expected: 403 Forbidden
   Examples: 403 Forbidden
   Code: AgentCommissionPendingTest#tc87_agentTokenOnAnAdminEndpoint

B  Scenario: Agent token on an admin endpoint
   Given an agent is logged in
   When the agent calls an admin endpoint with the agent token
   Then 403 Forbidden
```

### 10. Notifications (decision C-4: first attempt plus 3 retries)

#### TC-88 - Notifications on completion

```text
A  ID: TC-88 | Integration | Pri 2 | Rule: FR-22
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; SMS and push providers are up
   Input: Payment completes
   Boundary: none (normal valid input, no edge)
   Expected: SMS and push queued for the customer
   Examples: SMS and push queued
   Code: NotificationsPendingTest#tc88_notificationsOnCompletion

B  Scenario: Notifications on completion
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; SMS and push providers are up
   When a payment completes
   Then SMS and push queued for the customer
```

#### TC-89 - Notification on failure

```text
A  ID: TC-89 | Integration | Pri 2 | Rule: FR-22, HC-3
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; the AquaCo mock refuses the payment (error code E); SMS provider is up
   Input: Payment fails
   Boundary: none (normal valid input, no edge)
   Expected: SMS with the failure reason
   Examples: SMS text shows the reason mapped from E
   Code: NotificationsPendingTest#tc89_notificationOnFailure

B  Scenario: Notification on failure
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; the AquaCo mock refuses the payment (error code E); SMS provider is up
   When a payment fails
   Then SMS with the failure reason
```

#### TC-90 - SMS provider down at completion

```text
A  ID: TC-90 | System | Pri 1 | Rule: HC-5, FR-23, BR-11
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; the SMS provider mock fails on every call
   Input: SMS provider is down when the payment completes
   Boundary: 3 retries after the first attempt (4 attempts in total, C-4)
   Expected: Payment stays Completed; SMS retried 3 times; notification marked Undelivered
   Examples: 1 first attempt + 3 retries = 4 calls; then Undelivered
   Code: NotificationsPendingTest#tc90_smsProviderDownAtCompletion

B  Scenario: SMS provider down at completion
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; the SMS provider mock fails on every call
   When a payment completes while the SMS provider is down
   Then payment stays Completed
   And SMS retried 3 times
   And notification marked Undelivered
```

#### TC-91 - SMS succeeds on the third attempt

```text
A  ID: TC-91 | Integration | Pri 2 | Rule: FR-23, BR-11
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; the SMS provider mock fails twice and then succeeds
   Input: SMS fails twice, third attempt succeeds
   Boundary: success on the 3rd attempt, before the retry limit
   Expected: Notification Sent; retry_count 2; no further calls
   Examples: attempt 1 fails, attempt 2 fails, attempt 3 succeeds -> retry_count 2 (retries = attempts - 1); no 4th call
   Code: NotificationsPendingTest#tc91_smsSucceedsOnTheThirdAttempt

B  Scenario: SMS succeeds on the third attempt
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; biller answers within 10 s; the SMS provider mock fails twice and then succeeds
   When a payment completes and the SMS needs three attempts
   Then notification Sent
   And retry_count 2
   And no further calls
```

#### TC-92 - No SMS for a Rejected payment

```text
A  ID: TC-92 | Integration | Pri 2 | Rule: C-3
   Precondition: Verified customer, logged in; wallet 1,000.00 available, 0.00 held; A payment of 4.99 will be rejected
   Input: Payment is Rejected
   Boundary: rejected is not Completed or Failed (C-3)
   Expected: No SMS; the reason is in the immediate response
   Examples: no SMS; the reason is in the response
   Code: NotificationsPendingTest#tc92_noSmsForARejectedPayment

B  Scenario: No SMS for a Rejected payment
   Given verified customer, logged in; wallet 1,000.00 available, 0.00 held; A payment of 4.99 will be rejected
   When a payment is Rejected
   Then no SMS
   And the reason is in the immediate response
```

### 11. Failed-payment release and customer refund

#### TC-93 - Failed payment is released and refunded

```text
A  ID: TC-93 | Integration | Pri 1 | Rule: SM-9, FR-12
   Precondition: Payment P1 is Failed with a hold of 352.50 (wallet 647.50 / 352.50)
   Input: Failed payment is released
   Boundary: order of steps: Failed, Release, Refunded, notification
   Expected: Order is Failed, Release ledger entry, Refunded, then notification
   Examples: Failed -> Release entry -> Refunded -> SMS
   Code: RefundPendingTest#tc93_failedPaymentIsReleasedAndRefunded

B  Scenario: Failed payment is released and refunded
   Given payment P1 is Failed with a hold of 352.50 (wallet 647.50 / 352.50)
   When the failed payment P1 is released
   Then order is Failed, Release ledger entry, Refunded, then notification
```

#### TC-94 - Crash between the Release and the Refunded status

```text
A  ID: TC-94 | Integration | Pri 1 | Rule: SM-9, FR-12
   Precondition: Payment P1 is Failed with a hold of 352.50; A crash is injected between the Release entry and the status change
   Input: Simulate a crash between the Release entry and the Refunded status
   Boundary: the crash point between the two writes
   Expected: Both happen or neither; funds are never released without the state change
   Examples: both happen or neither
   Code: RefundPendingTest#tc94_crashBetweenTheReleaseAndThe

B  Scenario: Crash between the Release and the Refunded status
   Given payment P1 is Failed with a hold of 352.50; A crash is injected between the Release entry and the status change
   When the system crashes between the Release entry and the Refunded status
   Then both happen or neither
   And funds are never released without the state change
```

#### TC-95 - Customer requests a refund of a Completed payment

```text
A  ID: TC-95 | Integration | Pri 3 | Rule: FR-27, AMB-12
   Precondition: Verified customer, logged in; payment P1 of 352.50 is Completed
   Input: Customer requests a refund of a Completed payment (FR-27, Could)
   Boundary: none (normal valid input, no edge)
   Expected: Refund record Requested; payment stays Completed (AMB-12)
   Examples: refund record Requested; payment stays Completed (AMB-12)
   Code: RefundPendingTest#tc95_customerRequestsARefundOfA

B  Scenario: Customer requests a refund of a Completed payment
   Given verified customer, logged in; payment P1 of 352.50 is Completed
   When the customer requests a refund of P1
   Then refund record Requested
   And payment stays Completed (AMB-12)
```

#### TC-96 - Support approves the refund; a customer cannot

```text
A  ID: TC-96 | Integration | Pri 3 | Rule: FR-27
   Precondition: Support employee logged in; A Requested refund R1 of 352.50 exists; A customer token exists
   Input: Support approves that refund; a customer token tries to approve another
   Boundary: role Support allowed, role Customer refused
   Expected: Support approval adds a Refund ledger entry; customer attempt gets 403
   Examples: support approval -> Refund ledger entry; customer attempt -> 403
   Code: RefundPendingTest#tc96_supportApprovesTheRefundACustomer

B  Scenario: Support approves the refund; a customer cannot
   Given support employee logged in; A Requested refund R1 of 352.50 exists; A customer token exists
   When support approves R1 and a customer tries to approve another refund
   Then support approval adds a Refund ledger entry
   And customer attempt gets 403
```

### 12. Reconciliation

#### TC-97 - Settlement lists a payment PayLink has as Failed

```text
A  ID: TC-97 | System | Pri 1 | Rule: HC-7, FR-26
   Precondition: Payment P1 is Failed in PayLink; the biller's settlement CSV lists P1 as paid
   Input: Settlement file lists a payment that PayLink has as Failed
   Boundary: status mismatch: Failed in PayLink, paid at the biller
   Expected: Difference flagged in the report for support; payment state unchanged
   Examples: difference flagged; P1 stays Failed
   Code: ReconciliationPendingTest#tc97_settlementListsAPaymentPaylinkHas

B  Scenario: Settlement lists a payment PayLink has as Failed
   Given payment P1 is Failed in PayLink; the biller's settlement CSV lists P1 as paid
   When the nightly reconciliation reads the settlement file
   Then difference flagged in the report for support
   And payment state unchanged
```

#### TC-98 - Completed payment missing from the file

```text
A  ID: TC-98 | Integration | Pri 2 | Rule: FR-26
   Precondition: Payment P1 is Completed in PayLink; the settlement CSV does not list P1
   Input: PayLink has a Completed payment that the file does not list
   Boundary: payment missing at the biller
   Expected: Difference flagged
   Examples: difference flagged
   Code: ReconciliationPendingTest#tc98_completedPaymentMissingFromTheFile

B  Scenario: Completed payment missing from the file
   Given payment P1 is Completed in PayLink; the settlement CSV does not list P1
   When the nightly reconciliation reads the settlement file
   Then difference flagged
```

#### TC-99 - File and PayLink agree

```text
A  ID: TC-99 | Integration | Pri 2 | Rule: FR-26
   Precondition: PayLink and the settlement CSV agree on every payment
   Input: File and PayLink agree on all payments
   Boundary: zero differences
   Expected: Report has no differences
   Examples: report has 0 differences
   Code: ReconciliationPendingTest#tc99_fileAndPaylinkAgree

B  Scenario: File and PayLink agree
   Given PayLink and the settlement CSV agree on every payment
   When the nightly reconciliation reads the settlement file
   Then report has no differences
```

#### TC-100 - Unknown payments resolved by the file

```text
A  ID: TC-100 | Integration | Pri 1 | Rule: SM-7, SM-8, FR-26
   Precondition: Unknown payment U1 is listed in the settlement file; unknown payment U2 is not listed
   Input: Unknown payment is listed in the file; another Unknown is not listed
   Boundary: the two reconciliation rules of the life cycle (SM-7 and SM-8)
   Expected: First becomes Completed; second becomes Failed
   Examples: U1 -> Completed; U2 -> Failed
   Code: ReconciliationPendingTest#tc100_unknownPaymentsResolvedByTheFile

B  Scenario: Unknown payments resolved by the file
   Given unknown payment U1 is listed in the settlement file; unknown payment U2 is not listed
   When the nightly reconciliation reads the settlement file
   Then first becomes Completed
   And second becomes Failed
```

### 13. Audit, admin and support

#### TC-101 - Audit record for every ledger entry

```text
A  ID: TC-101 | Integration | Pri 1 | Rule: FR-25
   Precondition: A wallet with one entry of each type: TopUp, Hold, Capture, Release, Commission
   Input: After each ledger entry type (TopUp, Hold, Capture, Release, Commission)
   Boundary: all 5 entry types
   Expected: Each entry has exactly one audit record with who, when and why
   Examples: 5 entries -> 5 audit records, each with who, when, why
   Code: AuditAdminPendingTest#tc101_auditRecordForEveryLedgerEntry

B  Scenario: Audit record for every ledger entry
   Given A wallet with one entry of each type: TopUp, Hold, Capture, Release, Commission
   When the audit log is read for each ledger entry
   Then each entry has exactly one audit record with who, when and why
```

#### TC-102 - Admin changes the mobile fee percentage

```text
A  ID: TC-102 | Integration | Pri 2 | Rule: FR-24, FR-25
   Precondition: Admin logged in; mobile fee is 1.5% (example change: to 2.0%)
   Input: Admin changes the mobile fee percentage
   Boundary: change takes effect without a restart
   Expected: Audit record with actor and reason; the next payment uses the new fee with no restart
   Examples: before: 100.00 -> 1.50; after the change to 2.0%: 100.00 -> 2.00
   Code: AuditAdminPendingTest#tc102_adminChangesTheMobileFeePercentage

B  Scenario: Admin changes the mobile fee percentage
   Given admin logged in; mobile fee is 1.5% (example change: to 2.0%)
   When the admin changes the mobile fee percentage and the next payment is made
   Then audit record with actor and reason
   And the next payment uses the new fee with no restart
```

#### TC-103 - Support searches a payment by reference

```text
A  ID: TC-103 | Integration | Pri 2 | Rule: FR-20
   Precondition: Support employee logged in; payment P1 with reference REF-1 exists and has a state history
   Input: Support searches a payment by reference
   Boundary: none (normal valid input, no edge)
   Expected: Payment and its full state history returned
   Examples: REF-1 -> payment P1 and all its history rows
   Code: AuditAdminPendingTest#tc103_supportSearchesAPaymentByReference

B  Scenario: Support searches a payment by reference
   Given support employee logged in; payment P1 with reference REF-1 exists and has a state history
   When support searches by the reference REF-1
   Then payment and its full state history returned
```

#### TC-104 - Admin views daily totals

```text
A  ID: TC-104 | Integration | Pri 3 | Rule: FR-28
   Precondition: Admin logged in; two Completed payments today: electricity 350.00 and mobile 100.00 (no agent)
   Input: Admin views daily totals after 2 Completed payments (350.00 electricity, 100.00 mobile)
   Boundary: none (normal valid input, no edge)
   Expected: payments 2; fees 4.00; commissions 0.00; failures 0 per biller
   Examples: payments 2; fees 2.50 + 1.50 = 4.00; commissions 0.00; failures 0
   Code: AuditAdminPendingTest#tc104_adminViewsDailyTotals

B  Scenario: Admin views daily totals
   Given admin logged in; two Completed payments today: electricity 350.00 and mobile 100.00 (no agent)
   When the admin opens the daily totals
   Then payments 2
   And fees 4.00
   And commissions 0.00
   And failures 0 per biller
```

### 14. Extensibility

#### TC-105 - Add a new biller without changing other modules

```text
A  ID: TC-105 | Integration | Pri 1 | Rule: HC-8, NFR Modifiability
   Precondition: A new biller 'NewCo' with a mock server is available; only one new adapter and one configuration entry are added
   Input: Add a new biller through a new adapter and one configuration entry
   Boundary: files outside the Biller Integration module are unchanged
   Expected: A payment to the new biller completes; no file in other modules changed (checked by diff in CI)
   Examples: payment to NewCo Completed; diff shows only new adapter and config
   Code: ExtensibilityPendingTest#tc105_addANewBillerWithoutChanging

B  Scenario: Add a new biller without changing other modules
   Given A new biller 'NewCo' with a mock server is available; only one new adapter and one configuration entry are added
   When a payment is made to the new biller
   Then A payment to the new biller completes
   And no file in other modules changed (checked by diff in CI)
```

## 5. Hard-case coverage

| Hard case                              | Test cases   |
| -------------------------------------- | ------------ |
| HC-1 Same payment sent twice           | TC-75, TC-80 |
| HC-2 ElectroCo takes 12 s              | TC-63        |
| HC-3 AquaCo refuses                    | TC-62, TC-89 |
| HC-4 Two payments, one balance         | TC-20        |
| HC-5 SMS provider down                 | TC-90        |
| HC-6 Duplicate TopUpNet callback       | TC-71        |
| HC-7 Settlement lists a Failed payment | TC-97        |
| HC-8 New biller added                  | TC-105       |

## 6. Decisions applied

These are the decisions used in the cases above. They follow the recommended options from the open-questions file.

| ID     | Decision                                                                                                      | Reason                                                           |
| ------ | ------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------- |
| AMB-01 | "Per day" means the calendar day in Cairo time                                                                | Simplest to test; matches the wording of the brief               |
| AMB-02 | Limits apply to the bill amount, not to the fee                                                               | The fee is PayLink's charge, not part of the bill                |
| AMB-03 | Phone and password login with a token and four roles                                                          | Needed for admin, support and agent permissions                  |
| AMB-04 | When an agent pays, the customer's wallet and limits apply                                                    | The agent only receives the commission                           |
| AMB-05 | Idempotency key per customer, kept 24 hours; same key with different data is rejected                         | One customer cannot block another; late duplicates are caught    |
| AMB-06 | Velocity uses a sliding 60-second window; every attempt counts; the sixth is rejected and the block starts    | Stops bursts even when attempts fail                             |
| AMB-07 | Fees and commission: 2 decimals, round half up                                                                | Common rule; exact decimals                                      |
| AMB-08 | Promotion dates are inclusive; one promotion at a time; commission is 0.00 when the fee is 0                  | Commission is 40% of the service fee                             |
| AMB-09 | TopUpNet stays SentToBiller after "accepted", then Unknown after a configurable time                          | "Minutes later" is normal for TopUpNet                           |
| AMB-10 | Re-queries are counted from the moment the payment became Unknown                                             | Easier to test and explain                                       |
| AMB-11 | Settlement file is a daily CSV; only the two rules in the brief change a state; other differences are flagged | The life cycle has no other transitions                          |
| AMB-12 | A customer refund of a Completed payment is a separate record; the payment stays Completed                    | Keeps FR-11 (no other transitions)                               |
| C-1    | A reply at exactly 10.0 seconds is not tested; the cases use 9 s and 12 s                                     | The brief does not define the exact edge                         |
| C-2    | The daily total counts payments that are not Rejected and not Failed                                          | Money still held or spent counts toward the limit                |
| C-3    | Rejected payments get no SMS; the reason is in the immediate response                                         | SMS and push are for Completed and Failed                        |
| C-4    | "Retried 3 times" means the first attempt plus 3 retries                                                      | The usual reading of retry                                       |
| C-5    | A blocked account can still view its wallet; new payments are rejected                                        | A block stops payments, not access to the customer's own balance |

AMB-12 should be confirmed with the instructor.

## 7. Status and how to run

- 105 cases: **44 coded**, **61 skeletons**. Coded cases test the domain classes without a database; cases listed here as Integration or System are coded at domain level first, and the full-stack version is added in Phase 2.
- Run `mvn test`. Before the production code exists the coded tests must be RED (failing test first, then code, then clean-up: the TDD evidence of Phase 2).
- Reading a red test: find the rule behind the expected value. Test agrees with the rule: fix the code. No rule, or it contradicts a rule: fix or delete the test. Rule unclear: ask. Never change code only to turn a test green.
- Do not write Pass until the test was really run.
