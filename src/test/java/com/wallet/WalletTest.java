package com.paylink.wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
/**
 * Domain-level version of the wallet cases (no database). The same cases are repeated against the real
 * database in Phase 2; TC-19 also checks there that the wallets table has no balance column.
 */
class WalletTest {

    private static BigDecimal bd(final String value) {
        return new BigDecimal(value);
    }

    private static Wallet walletWith(final String available) {
        final Wallet wallet = new Wallet();
        wallet.topUp(bd(available), "seed");
        return wallet;
    }

    private static long count(final Wallet wallet, final LedgerEntryType type) {
        return wallet.ledger().stream().filter(e -> e.type() == type).count();
    }

    @Test
    @DisplayName("TC-08 | FR-4, FR-5 | boundary: first ledger entry | top-up 500.00 on an empty wallet")
    void tc08_topUpCreatesOneLedgerEntry() {
        final Wallet wallet = new Wallet();

        wallet.topUp(bd("500.00"), "card");

        assertThat(wallet.availableBalance()).isEqualByComparingTo("500.00");
        assertThat(wallet.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(count(wallet, LedgerEntryType.TOP_UP)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-09 | BR-12 | boundary: 0.10 + 0.20 floating-point trap | exactly 0.30")
    void tc09_balancesUseExactDecimals() {
        final Wallet wallet = new Wallet();

        wallet.topUp(bd("0.10"), "card");
        wallet.topUp(bd("0.20"), "card");

        assertThat(wallet.availableBalance()).isEqualByComparingTo("0.30");
    }

    @ParameterizedTest(name = "TC-10 top-up {0} -> rejected")
    @CsvSource({"0.00", "-10.00"})
    @DisplayName("TC-10 | FR-4 | boundary: 0.00 edge of invalid, -10.00 negative | rejected, nothing changes")
    void tc10_zeroAndNegativeTopUpsAreRejected(final String amount) {
        final Wallet wallet = walletWith("100.00");

        assertThatThrownBy(() -> wallet.topUp(bd(amount), "card")).isInstanceOf(IllegalArgumentException.class);

        assertThat(wallet.availableBalance()).isEqualByComparingTo("100.00");
        assertThat(wallet.ledger()).hasSize(1);
    }

    @Test
    @DisplayName("TC-12 | FR-12 | boundary: hold well below the balance | 1,000.00 hold 352.50")
    void tc12_holdMovesMoneyFromAvailableToHeld() {
        final Wallet wallet = walletWith("1000.00");

        wallet.hold("P1", bd("352.50"));

        assertThat(wallet.availableBalance()).isEqualByComparingTo("647.50");
        assertThat(wallet.heldBalance()).isEqualByComparingTo("352.50");
        assertThat(count(wallet, LedgerEntryType.HOLD)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-13 | FR-12 | boundary: hold = available (1,000.00) on the edge | accepted")
    void tc13_holdOfTheWholeAvailableBalanceIsAccepted() {
        final Wallet wallet = walletWith("1000.00");

        wallet.hold("P1", bd("1000.00"));

        assertThat(wallet.availableBalance()).isEqualByComparingTo("0.00");
        assertThat(wallet.heldBalance()).isEqualByComparingTo("1000.00");
    }

    @Test
    @DisplayName("TC-14 | FR-9, FR-12 | boundary: hold = available + 0.01 (1,000.01) | rejected, no ledger entry")
    void tc14_holdAboveTheAvailableBalanceByOneCentIsRejected() {
        final Wallet wallet = walletWith("1000.00");

        assertThatThrownBy(() -> wallet.hold("P1", bd("1000.01"))).isInstanceOf(InsufficientFundsException.class);

        assertThat(wallet.availableBalance()).isEqualByComparingTo("1000.00");
        assertThat(count(wallet, LedgerEntryType.HOLD)).isZero();
    }

    @Test
    @DisplayName("TC-15 | FR-12 | boundary: hold fully captured | held 0.00, available stays 647.50")
    void tc15_captureTurnsTheHoldIntoASpentAmount() {
        final Wallet wallet = walletWith("1000.00");
        wallet.hold("P1", bd("352.50"));

        wallet.capture("P1");

        assertThat(wallet.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(wallet.availableBalance()).isEqualByComparingTo("647.50");
        assertThat(count(wallet, LedgerEntryType.CAPTURE)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-16 | FR-12 | boundary: hold fully released | available back to 1,000.00")
    void tc16_releaseReturnsTheHeldAmountToAvailable() {
        final Wallet wallet = walletWith("1000.00");
        wallet.hold("P1", bd("352.50"));

        wallet.release("P1");

        assertThat(wallet.availableBalance()).isEqualByComparingTo("1000.00");
        assertThat(wallet.heldBalance()).isEqualByComparingTo("0.00");
        assertThat(count(wallet, LedgerEntryType.RELEASE)).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-17 | FR-12, SM-9 | boundary: the second identical release | changes nothing")
    void tc17_releasingTheSameHoldTwiceChangesNothing() {
        final Wallet wallet = walletWith("1000.00");
        wallet.hold("P1", bd("352.50"));
        wallet.release("P1");
        final int entriesAfterFirstRelease = wallet.ledger().size();

        wallet.release("P1");

        assertThat(wallet.ledger()).hasSize(entriesAfterFirstRelease);
        assertThat(wallet.availableBalance()).isEqualByComparingTo("1000.00");
        assertThat(wallet.heldBalance()).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("TC-18 | FR-12, SM-9 | boundary: release after capture is an illegal order | rejected")
    void tc18_releasingACapturedHoldIsRejected() {
        final Wallet wallet = walletWith("1000.00");
        wallet.hold("P1", bd("352.50"));
        wallet.capture("P1");

        assertThatThrownBy(() -> wallet.release("P1")).isInstanceOf(IllegalStateException.class);

        assertThat(wallet.availableBalance()).isEqualByComparingTo("647.50");
        assertThat(count(wallet, LedgerEntryType.RELEASE)).isZero();
    }

    @Test
    @DisplayName("TC-19 | FR-5 | boundary: 6 mixed operations | balances equal the sums of the ledger entries")
    void tc19_balancesAreTheSumsOfTheLedgerEntries() {
        final Wallet wallet = new Wallet();
        wallet.topUp(bd("1000.00"), "card");
        wallet.hold("P1", bd("300.00"));
        wallet.hold("P2", bd("200.00"));
        wallet.capture("P1");
        wallet.release("P2");
        wallet.topUp(bd("50.00"), "card");

        final List<LedgerEntry> ledger = wallet.ledger();
        BigDecimal availableSum = BigDecimal.ZERO;
        BigDecimal heldSum = BigDecimal.ZERO;
        for (final LedgerEntry entry : ledger) {
            switch (entry.type()) {
                case TOP_UP -> availableSum = availableSum.add(entry.amount());
                case HOLD -> {
                    availableSum = availableSum.subtract(entry.amount());
                    heldSum = heldSum.add(entry.amount());
                }
                case CAPTURE -> heldSum = heldSum.subtract(entry.amount());
                case RELEASE -> {
                    availableSum = availableSum.add(entry.amount());
                    heldSum = heldSum.subtract(entry.amount());
                }
                default -> { }
            }
        }
        assertThat(wallet.availableBalance()).isEqualByComparingTo(availableSum).isEqualByComparingTo("750.00");
        assertThat(wallet.heldBalance()).isEqualByComparingTo(heldSum).isEqualByComparingTo("0.00");
    }

    @Test
    @DisplayName("TC-20 | HC-4, FR-12 | boundary: 400.00 covers one hold of 352.50, not two | exactly one succeeds")
    void tc20_twoSimultaneousHoldsOnlyOneSucceeds() throws Exception {
        for (int round = 0; round < 200; round++) {
            final Wallet wallet = walletWith("400.00");
            final ExecutorService pool = Executors.newFixedThreadPool(2);
            final CountDownLatch ready = new CountDownLatch(2);
            final CountDownLatch go = new CountDownLatch(1);
            final Future<Boolean> first = pool.submit(holdTask(wallet, "P1", ready, go));
            final Future<Boolean> second = pool.submit(holdTask(wallet, "P2", ready, go));
            ready.await();
            go.countDown();

            final int successes = (first.get() ? 1 : 0) + (second.get() ? 1 : 0);
            pool.shutdown();

            assertThat(successes).as("round %d", round).isEqualTo(1);
            assertThat(wallet.availableBalance()).isEqualByComparingTo("47.50");
            assertThat(wallet.heldBalance()).isEqualByComparingTo("352.50");
        }
    }

    private static Callable<Boolean> holdTask(
            final Wallet wallet, final String paymentId, final CountDownLatch ready, final CountDownLatch go) {
        return () -> {
            ready.countDown();
            go.await();
            try {
                wallet.hold(paymentId, new BigDecimal("352.50"));
                return true;
            } catch (InsufficientFundsException e) {
                return false;
            }
        };
    }
}
