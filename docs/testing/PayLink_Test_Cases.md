

## 1. Rules used as the oracle

The BR IDs follow the rows of the business-rules table in section 2.6 of the brief, in order. The SM IDs follow the rows of the life-cycle table in section 2.5, in order. HC IDs are the hard cases in section 2.7, and FR IDs are the requirements in section 3.2. Values are the fixed numbers from the brief.

| ID | Rule | Source |
|---|---|---|
| BR-01 | Daily payment limit: 5,000.00 EGP basic, 30,000.00 EGP verified | 2.6 |
| BR-02 | Single payment: minimum 5.00, maximum 10,000.00 EGP | 2.6 |
| BR-03 | Fee for electricity and water: fixed 2.50 EGP | 2.6 |
| BR-04 | Fee for mobile top-up: 1.5% of the amount, minimum 1.00 EGP | 2.6 |
| BR-05 | Fee for internet: 2.00 up to 200.00, 4.00 above | 2.6 |
| BR-06 | Promotion: fee 0 for one chosen biller between configurable start and end dates | 2.6 |
| BR-07 | Agent commission: 40% of the service fee, credited when the payment completes | 2.6 |
| BR-08 | More than 5 payments in 60 seconds: account blocked for 10 minutes | 2.6 |
| BR-09 | Biller timeout 10 seconds for live billers, then Unknown | 2.6 |
| BR-10 | Unknown is re-queried 3 times (after 1, 5 and 15 minutes) | 2.6 |
| BR-11 | Failed notification retried 3 times, then undelivered | 2.6 |
| BR-12 | All money uses exact decimals, never floating point | 2.6 |
| SM-1 to SM-9 | The 9 life-cycle transitions in this order: Initiated to FundsHeld, Initiated to Rejected, FundsHeld to SentToBiller, SentToBiller to Completed, SentToBiller to Failed, SentToBiller to Unknown, Unknown to Completed, Unknown to Failed, Failed to Refunded | 2.5 |
| HC-1 to HC-8 | The 8 hard cases | 2.7 |
| FR-n | Functional requirements | 3.2 |
| AMB-n, C-n | Decisions on the ambiguities in the open-questions file (tables B and C). Recorded in section 6 | questions file |

## 2. Test design (partitions and boundaries)

| Input | Groups | Values chosen (on the edge and just across it) |
|---|---|---|
| Single payment amount | invalid (0 or less), below 5.00, valid, above 10,000.00 | 0.00, 4.99, 5.00, 10,000.00, 10,000.01 |
| Basic daily total | within 5,000.00, above | already 4,000.00 plus 1,000.00 and plus 1,000.01 |
| Verified daily total | within 30,000.00, above | already 29,000.00 plus 1,000.00 and plus 1,000.01 |
| Mobile fee | minimum applies, percentage applies | 50.00, 66.00, 67.00, 100.00 |
| Internet fee | 200.00 or less, above | 199.99, 200.00, 200.01 |
| Promotion dates | before, first day, last day, after | four dates, plus another biller |
| Velocity | up to 5 in 60 s, 6th in 60 s, 6th after the window | 5, 6, and 6th at 61 s |
| Block duration | before 10 minutes, after | 9 min 59 s and 10 min 01 s |
| Wallet hold | enough, exactly enough, short by 0.01 | 1,000.00 and 1,000.01 against 1,000.00 |
| Biller reply time | within timeout, after timeout | 9 s and 12 s |

Note: a Basic customer cannot reach the 10,000.00 maximum (daily limit is 5,000.00), so the maximum is tested with a Verified customer.

## 3. Test cases

Level: Unit, Integration or System. Pri: 1 money correctness or hard case, 2 normal, 3 Could requirement.

Preconditions for every case unless the case says otherwise: the customer is Verified, the wallet has enough available funds for the bill plus the fee, no payment has been made earlier that day, and the biller answers normally within the timeout. Cases that name a Basic customer override the first item.


### 1. Accounts and access (decision AMB-03: phone and password, token, four roles)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-01 | Integration | Register with a new phone number and a valid password | Account created; role Customer; verification level Basic; one wallet with available 0.00 and held 0.00 | FR-1, AMB-03 | 2 | | |
| TC-02 | Integration | Register again with the same phone number | Rejected; still exactly one account for that phone | FR-1 | 2 | | |
| TC-03 | Integration | Login with the correct password | Token returned; token accepted on a protected endpoint | AMB-03 | 2 | | |
| TC-04 | Integration | Login with a wrong password | Rejected; no token issued | AMB-03 | 2 | | |
| TC-05 | Integration | Call a protected endpoint with no token | 401 Unauthorized; nothing changed | AMB-03 | 2 | | |
| TC-06 | Integration | Customer token calls an admin endpoint (add biller) | 403 Forbidden; no biller created | FR-6, AMB-03 | 2 | | |
| TC-07 | Integration | Upgrade a Basic customer to Verified, then check the daily limit | Daily limit changes from 5,000.00 to 30,000.00 | FR-2, BR-01 | 2 | | |

### 2. Wallet, hold and ledger (balances are always derived from ledger entries)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-08 | Unit | Top up 500.00 on an empty wallet | Available 500.00; held 0.00; exactly one TopUp ledger entry | FR-4, FR-5 | 1 | | |
| TC-09 | Unit | Top up 0.10 then 0.20 | Available is exactly 0.30 (decimal, not float) | BR-12 | 1 | | |
| TC-10 | Integration | Top up with 0.00 and with -10.00 | Both rejected; no ledger entry; balance unchanged | FR-4 | 2 | | |
| TC-11 | Integration | Agent cash top-up of 200.00 for a customer | Customer available +200.00; ledger entry and audit record name the agent | FR-4, FR-25 | 2 | | |
| TC-12 | Integration | Wallet has 1,000.00; hold 352.50 | Available 647.50; held 352.50; one Hold ledger entry | FR-12 | 1 | | |
| TC-13 | Integration | Hold exactly 1,000.00 on a wallet with 1,000.00 available (boundary) | Accepted; available 0.00; held 1,000.00 | FR-12 | 1 | | |
| TC-14 | Integration | Hold 1,000.01 on a wallet with 1,000.00 available (boundary) | Rejected; no ledger entry; available stays 1,000.00 | FR-9, FR-12 | 1 | | |
| TC-15 | Integration | Capture the 352.50 hold | Held 0.00; available stays 647.50; one Capture ledger entry | FR-12 | 1 | | |
| TC-16 | Integration | Release the 352.50 hold | Available 1,000.00; held 0.00; one Release ledger entry | FR-12 | 1 | | |
| TC-17 | Integration | Release the same hold twice | Second call changes nothing; ledger entry count unchanged | FR-12, SM-9 | 1 | | |
| TC-18 | Integration | Release a hold that was already captured | Rejected; payment is not marked Refunded | FR-12, SM-9 | 1 | | |
| TC-19 | Integration | After 5 mixed operations (top-up, hold, capture, release, top-up) compare balances with the ledger | available and held equal the sums of ledger entries; wallets table has no balance column | FR-5 | 1 | | |
| TC-20 | Integration | Two threads each pay 352.50 from a wallet holding 400.00 at the same moment | Exactly one payment FundsHeld, the other Rejected; available never below 0.00; held 352.50 | HC-4, FR-12 | 1 | | |

### 3. Catalog and bill inquiry

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-21 | Integration | List billers | Each biller shows its services and required input fields (ElectroCo: meter number) | FR-7 | 2 | | |
| TC-22 | Integration | Admin disables a biller, then a customer lists billers and tries to pay it | Biller not listed; payment rejected; no hold | FR-6 | 2 | | |
| TC-23 | Integration | Admin adds a service with min 5.00 and max 10,000.00 | Service appears in the catalog with those bounds | FR-6 | 2 | | |
| TC-24 | Integration | Inquiry for ElectroCo meter number with bill 350.00 | Response shows amount 350.00, fee 2.50, total 352.50 | FR-8, BR-03 | 1 | | |
| TC-25 | Integration | Inquiry for a service that does not exist | Rejected; no payment created | FR-8 | 2 | | |
| TC-26 | Integration | Biller returns an error on inquiry | Inquiry fails with a clear reason; no payment, no hold | FR-8 | 2 | | |

### 4. Fees (unit tests; all values computed by hand; rounding to 2 decimals, half up, decision AMB-07)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-27 | Unit | Electricity, bill 350.00 | Fee 2.50 | BR-03 | 1 | | |
| TC-28 | Unit | Water, bill 100.00 | Fee 2.50 | BR-03 | 1 | | |
| TC-29 | Unit | Mobile top-up 100.00 | Fee 1.50 (1.5%) | BR-04 | 1 | | |
| TC-30 | Unit | Mobile top-up 50.00 | Fee 1.00 (1.5% is 0.75, minimum applies) | BR-04 | 1 | | |
| TC-31 | Unit | Mobile top-up 66.00 (just below where 1.5% reaches 1.00) | Fee 1.00 (0.99 raised to the minimum) | BR-04 | 1 | | |
| TC-32 | Unit | Mobile top-up 67.00 | Fee 1.01 (1.005 rounded half up) | BR-04, BR-12 | 1 | | |
| TC-33 | Unit | Mobile top-up 123.45 | Fee 1.85 (1.85175 rounded) | BR-12 | 1 | | |
| TC-34 | Unit | Internet 199.99 and 200.00 | Fee 2.00 for both | BR-05 | 1 | | |
| TC-35 | Unit | Internet 200.01 (boundary) | Fee 4.00 | BR-05 | 1 | | |
| TC-36 | Unit | Promotion on ElectroCo; payment on the first day and on the last day | Fee 0.00 on both days (dates inclusive, AMB-08) | BR-06 | 1 | | |
| TC-37 | Unit | Same promotion; payment the day before and the day after | Fee 2.50 on both days | BR-06 | 1 | | |
| TC-38 | Unit | Promotion on ElectroCo; payment to AquaCo during the period | Fee 2.50 (only the chosen biller gets fee 0) | BR-06 | 1 | | |
| TC-39 | Unit | Bill 350.00 with fee 2.50 | Total 352.50 | FR-8, BR-12 | 1 | | |

### 5. Payment limits and fraud checks (decision AMB-02: limits apply to the bill amount, not the fee)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-40 | Integration | Pay 4.99 (verified customer) | Rejected, reason: below minimum; no hold | BR-02, FR-18 | 1 | | |
| TC-41 | Integration | Pay 5.00 (verified customer) | Accepted | BR-02 | 1 | | |
| TC-42 | Integration | Pay 10,000.00 (verified customer) | Accepted | BR-02 | 1 | | |
| TC-43 | Integration | Pay 10,000.01 (verified customer) | Rejected, reason: above maximum; no hold | BR-02, FR-18 | 1 | | |
| TC-44 | Integration | Pay 0.00 and -5.00 | Rejected; no payment advances | BR-02, FR-18 | 2 | | |
| TC-45 | Integration | Basic customer pays 5,000.00 with nothing paid earlier that day | Accepted (the 2.50 fee is not counted, AMB-02) | BR-01, AMB-02 | 1 | | |
| TC-46 | Integration | Basic customer already paid 4,000.00 today; pays 1,000.00 | Accepted (daily total 5,000.00) | BR-01 | 1 | | |
| TC-47 | Integration | Basic customer already paid 4,000.00 today; pays 1,000.01 | Rejected, reason: daily limit; no hold | BR-01, FR-18 | 1 | | |
| TC-48 | Integration | Verified customer already paid 29,000.00 today; pays 1,000.00 | Accepted (daily total 30,000.00) | BR-01 | 1 | | |
| TC-49 | Integration | Verified customer already paid 29,000.00 today; pays 1,000.01 | Rejected, reason: daily limit; no hold | BR-01, FR-18 | 1 | | |
| TC-50 | Integration | Payment at 23:59 and another at 00:01 Cairo time | The second payment counts in a new day (AMB-01) | BR-01, AMB-01 | 2 | | |
| TC-51 | Integration | Five payments within 60 seconds | All five accepted | BR-08 | 1 | | |
| TC-52 | Integration | Sixth payment within the same 60 seconds | Rejected; account blocked for 10 minutes | BR-08, FR-19 | 1 | | |
| TC-53 | Integration | Account blocked by velocity; try at +9 min 59 s and +10 min 01 s | Rejected at 9:59; accepted at 10:01 | BR-08, FR-19 | 1 | | |
| TC-54 | Integration | Payments at 0, 10, 20, 30, 40 s; sixth at 61 s | Sixth accepted (sliding window, AMB-06) | BR-08, AMB-06 | 2 | | |
| TC-55 | Integration | Support blocks an account, then the customer pays | Rejected; no hold; wallet still viewable | FR-21 | 1 | | |
| TC-56 | Integration | Support unblocks the account, then the customer pays | Accepted | FR-21 | 2 | | |
| TC-57 | Integration | Any fraud rejection | Status Rejected; no ledger entry; available unchanged | SM-2 | 1 | | |

### 6. Payment life cycle (state machine)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-58 | Unit | Apply each of the 9 allowed transitions | All succeed: Initiated to FundsHeld or Rejected; FundsHeld to SentToBiller; SentToBiller to Completed, Failed or Unknown; Unknown to Completed or Failed; Failed to Refunded | SM-1 to SM-9, FR-11 | 1 | | |
| TC-59 | Unit | Try Initiated to Completed, FundsHeld to Completed, SentToBiller to Refunded, Completed to Failed, Completed to Refunded, Unknown to Refunded, Rejected to FundsHeld, Refunded to Completed | Each is refused; state and ledger unchanged | FR-11 | 1 | | |
| TC-60 | Integration | Run one payment through Initiated, FundsHeld, SentToBiller, Completed | payment_state_history has 3 rows with from, to, reason and time | FR-20, FR-25 | 2 | | |

### 7. Payment outcomes with billers

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-61 | System | Customer pays ElectroCo 350.00 from 1,000.00 (happy path) | Completed; available 647.50; held 0.00; PayLink fee income 2.50; ledger has Hold and Capture; SMS and push sent | FR-9, FR-22, SM-1, SM-3, SM-4 | 1 | | |
| TC-62 | System | AquaCo refuses with an error code | Failed; hold released; available back to 1,000.00; SMS contains a clear reason mapped from the code | HC-3, SM-5, FR-12 | 1 | | |
| TC-63 | System | ElectroCo answers after 12 seconds | Unknown; funds stay held; customer told it is being processed | HC-2, BR-09, SM-6 | 1 | | |
| TC-64 | Integration | ElectroCo answers after 9 seconds (timeout 10 s) | Completed (not Unknown) | BR-09 | 2 | | |
| TC-65 | Integration | Unknown payment; fake clock advances 1, 5 and 15 minutes with no answer | Exactly 3 status queries (at 60 s, 300 s, 900 s); no fourth; status stays Unknown | BR-10, FR-13 | 1 | | |
| TC-66 | Integration | Unknown payment; the re-query at 5 minutes says paid | Completed; funds captured once; commission recorded once | SM-7, BR-10 | 1 | | |
| TC-67 | Integration | Unknown payment; the re-query says refused | Failed, then hold released, then Refunded | SM-8, SM-9 | 1 | | |
| TC-68 | Integration | Unknown payment after all 3 re-queries are unanswered | Still Unknown; hold still Active; no Release entry; no Refunded | Section 2.5, BR-10 | 1 | | |
| TC-69 | Integration | TopUpNet replies accepted | Status stays SentToBiller; funds held; no Capture | FR-14, AMB-09 | 1 | | |
| TC-70 | Integration | TopUpNet callback success arrives later | Completed; funds captured | FR-14, SM-4 | 1 | | |
| TC-71 | System | TopUpNet sends the success callback twice | Completed once; one Capture entry; second callback ignored and logged | HC-6, FR-14 | 1 | | |
| TC-72 | Integration | TopUpNet callback says failed | Failed; hold released | FR-14, SM-5 | 1 | | |
| TC-73 | Integration | Callback with an unknown payment reference | Rejected and logged; no state change | FR-14 | 2 | | |
| TC-74 | Integration | ElectroCo is down (all calls time out); a customer pays AquaCo meanwhile | AquaCo payment Completed; ElectroCo payments go Unknown | NFR Resilience | 1 | | |

### 8. Idempotency and duplicates (decision AMB-05: per customer, kept 24 hours, conflicting reuse rejected)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-75 | System | Send the same payment twice with the same key | One payment, one hold, one charge; second response returns the first result | HC-1, FR-10 | 1 | | |
| TC-76 | Integration | Repeat the request after the payment completed | Original result returned; wallet unchanged; no second Hold | FR-10 | 1 | | |
| TC-77 | Integration | Same key, different amount | Conflict error; no new payment | AMB-05 | 1 | | |
| TC-78 | Integration | Same key used by two different customers | Two separate payments | AMB-05 | 2 | | |
| TC-79 | Integration | Same data with a new key | A second, separate payment is created | FR-10 | 2 | | |
| TC-80 | Integration | Two simultaneous requests with the same key | Exactly one payment row exists (database UNIQUE decides); both callers get the same result | HC-1, FR-10 | 1 | | |

### 9. Agent payments and commission (decision AMB-04: the customer wallet is charged)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-81 | System | Agent pays electricity 350.00 for a customer | Customer wallet charged 352.50; payment shows the agent; on Completed the agent wallet gets +1.00 (40% of 2.50) | FR-17, BR-07, AMB-04 | 1 | | |
| TC-82 | Unit | Agent pays mobile top-up 100.00 | Fee 1.50; commission 0.60 | BR-07 | 1 | | |
| TC-83 | Unit | Agent payment during a promotion (fee 0.00) | Commission 0.00 (AMB-08) | BR-07, BR-06 | 2 | | |
| TC-84 | Integration | Agent payment ends Failed | No commission entry | BR-07 | 1 | | |
| TC-85 | Integration | Agent payment goes Unknown, later Completed | No commission while Unknown; exactly one commission after Completed | BR-07, SM-7 | 1 | | |
| TC-86 | Integration | Customer pays without an agent | No commission entry | BR-07 | 2 | | |
| TC-87 | Integration | Agent token calls an admin endpoint | 403 Forbidden | FR-17, AMB-03 | 2 | | |

### 10. Notifications (decision C-4: first attempt plus 3 retries)

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-88 | Integration | Payment completes | SMS and push queued for the customer | FR-22 | 2 | | |
| TC-89 | Integration | Payment fails | SMS with the failure reason | FR-22, HC-3 | 2 | | |
| TC-90 | System | SMS provider is down when the payment completes | Payment stays Completed; SMS retried 3 times; notification marked Undelivered | HC-5, FR-23, BR-11 | 1 | | |
| TC-91 | Integration | SMS fails twice, third attempt succeeds | Notification Sent; retry_count 2; no further calls | FR-23, BR-11 | 2 | | |
| TC-92 | Integration | Payment is Rejected | No SMS; the reason is in the immediate response | C-3 | 2 | | |

### 11. Failed-payment release and customer refund

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-93 | Integration | Failed payment is released | Order is Failed, Release ledger entry, Refunded, then notification | SM-9, FR-12 | 1 | | |
| TC-94 | Integration | Simulate a crash between the Release entry and the Refunded status | Both happen or neither; funds are never released without the state change | SM-9, FR-12 | 1 | | |
| TC-95 | Integration | Customer requests a refund of a Completed payment (FR-27, Could) | Refund record Requested; payment stays Completed (AMB-12) | FR-27, AMB-12 | 3 | | |
| TC-96 | Integration | Support approves that refund; a customer token tries to approve another | Support approval adds a Refund ledger entry; customer attempt gets 403 | FR-27 | 3 | | |

### 12. Reconciliation

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-97 | System | Settlement file lists a payment that PayLink has as Failed | Difference flagged in the report for support; payment state unchanged | HC-7, FR-26 | 1 | | |
| TC-98 | Integration | PayLink has a Completed payment that the file does not list | Difference flagged | FR-26 | 2 | | |
| TC-99 | Integration | File and PayLink agree on all payments | Report has no differences | FR-26 | 2 | | |
| TC-100 | Integration | Unknown payment is listed in the file; another Unknown is not listed | First becomes Completed; second becomes Failed | SM-7, SM-8, FR-26 | 1 | | |

### 13. Audit, admin and support

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-101 | Integration | After each ledger entry type (TopUp, Hold, Capture, Release, Commission) | Each entry has exactly one audit record with who, when and why | FR-25 | 1 | | |
| TC-102 | Integration | Admin changes the mobile fee percentage | Audit record with actor and reason; the next payment uses the new fee with no restart | FR-24, FR-25 | 2 | | |
| TC-103 | Integration | Support searches a payment by reference | Payment and its full state history returned | FR-20 | 2 | | |
| TC-104 | Integration | Admin views daily totals after 2 Completed payments (350.00 electricity, 100.00 mobile) | payments 2; fees 4.00; commissions 0.00; failures 0 per biller | FR-28 | 3 | | |

### 14. Extensibility

| TC | Level | Input / scenario | Expected result | Rule | Pri | Actual | Pass/Fail |
|---|---|---|---|---|---|---|---|
| TC-105 | Integration | Add a new biller through a new adapter and one configuration entry | A payment to the new biller completes; no file in other modules changed (checked by diff in CI) | HC-8, NFR Modifiability | 1 | | |

## 4. Hard-case coverage

| Hard case | Test cases |
|---|---|
| HC-1 Same payment sent twice | TC-75, TC-80 |
| HC-2 ElectroCo takes 12 s | TC-63 |
| HC-3 AquaCo refuses | TC-62, TC-89 |
| HC-4 Two payments, one balance | TC-20 |
| HC-5 SMS provider down | TC-90 |
| HC-6 Duplicate TopUpNet callback | TC-71 |
| HC-7 Settlement lists a Failed payment | TC-97 |
| HC-8 New biller added | TC-105 |

## 5. Reading a red test

1. Read it: which input, expected value, actual value.
2. Find the rule ID behind the expected value.
3. Decide. Test agrees with the rule: fix the code. No rule, or the test contradicts a rule: fix or delete the test. The brief is silent: ask the team or instructor.

Never change code only to make a test green.

## 6. Decisions applied

These are the decisions used in the cases above. They follow the recommended options from the open-questions file.

| ID | Decision | Reason |
|---|---|---|
| AMB-01 | "Per day" means the calendar day in Cairo time | Simplest to test; matches the wording of the brief |
| AMB-02 | Limits apply to the bill amount, not to the fee | The fee is PayLink's charge, not part of the bill |
| AMB-03 | Phone and password login with a token and four roles | Needed for admin, support and agent permissions |
| AMB-04 | When an agent pays, the customer's wallet and limits apply | The agent only receives the commission |
| AMB-05 | Idempotency key per customer, kept 24 hours; same key with different data is rejected | One customer cannot block another; late duplicates are caught |
| AMB-06 | Velocity uses a sliding 60-second window; every attempt counts; the sixth is rejected and the block starts | Stops bursts even when attempts fail |
| AMB-07 | Fees and commission: 2 decimals, round half up | Common rule; exact decimals |
| AMB-08 | Promotion dates are inclusive; one promotion at a time; commission is 0.00 when the fee is 0 | Commission is 40% of the service fee |
| AMB-09 | TopUpNet stays SentToBiller after "accepted", then Unknown after a configurable time | "Minutes later" is normal for TopUpNet |
| AMB-10 | Re-queries are counted from the moment the payment became Unknown | Easier to test and explain |
| AMB-11 | Settlement file is a daily CSV; only the two rules in the brief change a state; other differences are flagged | The life cycle has no other transitions |
| AMB-12 | A customer refund of a Completed payment is a separate record; the payment stays Completed | Keeps FR-11 (no other transitions) |
| C-1 | A reply at exactly 10.0 seconds is not tested; the cases use 9 s and 12 s | The brief does not define the exact edge |
| C-2 | The daily total counts payments that are not Rejected and not Failed | Money still held or spent counts toward the limit |
| C-3 | Rejected payments get no SMS; the reason is in the immediate response | SMS and push are for Completed and Failed |
| C-4 | "Retried 3 times" means the first attempt plus 3 retries | The usual reading of retry |
| C-5 | A blocked account can still view its wallet; new payments are rejected | A block stops payments, not access to the customer's own balance |

AMB-12 should be confirmed with the instructor.

## 7. Limits of this file

These are proposed tests, not evidence that anything passes. Phase 2 needs one automated test for each hard case, and TDD evidence in the commit history (failing test first). Do not write Pass in the table until the test was really run.
