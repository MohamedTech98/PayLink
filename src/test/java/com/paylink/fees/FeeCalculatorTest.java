package com.paylink.fees;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
class FeeCalculatorTest {

    /** Brief section 2.6. In the application the same numbers come from configuration. */
    private static FeeConfig config(final Promotion promotion) {
        return new FeeConfig(
                new BigDecimal("2.50"),
                new BigDecimal("0.015"),
                new BigDecimal("1.00"),
                new BigDecimal("200.00"),
                new BigDecimal("2.00"),
                new BigDecimal("4.00"),
                promotion);
    }

    private static final LocalDate DAY = LocalDate.of(2026, 12, 1);
    private final FeeCalculator calculator = new FeeCalculator(config(null));

    private BigDecimal fee(final ServiceType type, final String biller, final String amount) {
        return calculator.feeFor(type, biller, new BigDecimal(amount), DAY);
    }

    @Test
    @DisplayName("TC-27 | BR-03 | boundary: none | electricity 350.00 -> fee 2.50")
    void tc27_electricityFeeIsFixed() {
        // Given the fee rules of the brief  When the fee of an electricity bill of 350.00 is calculated
        final BigDecimal fee = fee(ServiceType.ELECTRICITY, "ELECTROCO", "350.00");
        // Then the fee is 2.50
        assertThat(fee).isEqualByComparingTo("2.50");
    }

    @Test
    @DisplayName("TC-28 | BR-03 | boundary: none | water 100.00 -> fee 2.50")
    void tc28_waterFeeIsFixed() {
        final BigDecimal fee = fee(ServiceType.WATER, "AQUACO", "100.00");
        assertThat(fee).isEqualByComparingTo("2.50");
    }

    @Test
    @DisplayName("TC-29 | BR-04 | boundary: percentage band | mobile 100.00 -> 1.5% = 1.50")
    void tc29_mobileFeeIsOnePointFivePercent() {
        final BigDecimal fee = fee(ServiceType.MOBILE, "TOPUPNET", "100.00");
        assertThat(fee).isEqualByComparingTo("1.50");
    }

    @Test
    @DisplayName("TC-30 | BR-04 | boundary: minimum band | mobile 50.00 -> 0.75 raised to 1.00")
    void tc30_mobileMinimumFeeApplies() {
        final BigDecimal fee = fee(ServiceType.MOBILE, "TOPUPNET", "50.00");
        assertThat(fee).isEqualByComparingTo("1.00");
    }

    @Test
    @DisplayName("TC-31 | BR-04 | boundary: just below 66.67 | mobile 66.00 -> 0.99 raised to 1.00")
    void tc31_mobileJustBelowSwitchPointGetsMinimum() {
        final BigDecimal fee = fee(ServiceType.MOBILE, "TOPUPNET", "66.00");
        assertThat(fee).isEqualByComparingTo("1.00");
    }

    @Test
    @DisplayName("TC-32 | BR-04, BR-12 | boundary: first value above the switch point | 67.00 -> 1.005 -> 1.01")
    void tc32_mobileFeeRoundsHalfUp() {
        final BigDecimal fee = fee(ServiceType.MOBILE, "TOPUPNET", "67.00");
        assertThat(fee).isEqualByComparingTo("1.01");
    }

    @Test
    @DisplayName("TC-33 | BR-12 | boundary: none | mobile 123.45 -> 1.85175 -> 1.85")
    void tc33_mobileFeeRoundsToTwoDecimals() {
        final BigDecimal fee = fee(ServiceType.MOBILE, "TOPUPNET", "123.45");
        assertThat(fee).isEqualByComparingTo("1.85");
        assertThat(fee.scale()).isEqualTo(2);
    }

    @ParameterizedTest(name = "TC-34 internet {0} -> fee 2.00")
    @CsvSource({"199.99", "200.00"})
    @DisplayName("TC-34 | BR-05 | boundary: 200.00 on the edge and 199.99 just below | fee 2.00")
    void tc34_internetUpToTwoHundredPaysTwo(final String amount) {
        final BigDecimal fee = fee(ServiceType.INTERNET, "NETCO", amount);
        assertThat(fee).isEqualByComparingTo("2.00");
    }

    @Test
    @DisplayName("TC-35 | BR-05 | boundary: 200.01 just across the edge | fee 4.00")
    void tc35_internetAboveTwoHundredPaysFour() {
        final BigDecimal fee = fee(ServiceType.INTERNET, "NETCO", "200.01");
        assertThat(fee).isEqualByComparingTo("4.00");
    }

    private final FeeCalculator withPromotion = new FeeCalculator(config(
            new Promotion("ELECTROCO", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 20))));

    @ParameterizedTest(name = "TC-36 ElectroCo 350.00 on {0} -> fee 0.00")
    @CsvSource({"2026-12-10", "2026-12-20"})
    @DisplayName("TC-36 | BR-06 | boundary: first day and last day, inclusive | fee 0.00")
    void tc36_promotionFirstAndLastDayAreFree(final LocalDate day) {
        final BigDecimal fee =
                withPromotion.feeFor(ServiceType.ELECTRICITY, "ELECTROCO", new BigDecimal("350.00"), day);
        assertThat(fee).isEqualByComparingTo("0.00");
    }

    @ParameterizedTest(name = "TC-37 ElectroCo 350.00 on {0} -> fee 2.50")
    @CsvSource({"2026-12-09", "2026-12-21"})
    @DisplayName("TC-37 | BR-06 | boundary: one day before and one day after | fee 2.50")
    void tc37_dayBeforeAndAfterPromotionPayNormalFee(final LocalDate day) {
        final BigDecimal fee =
                withPromotion.feeFor(ServiceType.ELECTRICITY, "ELECTROCO", new BigDecimal("350.00"), day);
        assertThat(fee).isEqualByComparingTo("2.50");
    }

    @Test
    @DisplayName("TC-38 | BR-06 | boundary: other biller on a promotion day | AquaCo fee 2.50")
    void tc38_promotionAppliesOnlyToTheChosenBiller() {
        final BigDecimal fee = withPromotion.feeFor(
                ServiceType.WATER, "AQUACO", new BigDecimal("350.00"), LocalDate.of(2026, 12, 15));
        assertThat(fee).isEqualByComparingTo("2.50");
    }

    @Test
    @DisplayName("TC-39 | FR-8, BR-12 | boundary: none | 350.00 + 2.50 = 352.50")
    void tc39_totalIsBillPlusFee() {
        final BigDecimal bill = new BigDecimal("350.00");
        final BigDecimal fee = fee(ServiceType.ELECTRICITY, "ELECTROCO", "350.00");
        assertThat(bill.add(fee)).isEqualByComparingTo("352.50");
    }
}
