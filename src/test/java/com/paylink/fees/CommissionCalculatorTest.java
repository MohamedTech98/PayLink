package com.paylink.fees;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.paylink.fees.CommissionCalculator;

/**
 * Coded test cases of docs/testing/PayLink_Test_Cases.md.
 * Credits: test case templates and the Arrange-Act-Assert / Given-When-Then mapping come from
 * Lab 6 (Software Testing, Advanced Software Engineering); the oracle is the PayLink project brief.
 */
class CommissionCalculatorTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 15);
    private final CommissionCalculator commission = new CommissionCalculator(new BigDecimal("0.40"));

    private static FeeConfig config(final Promotion promotion) {
        return new FeeConfig(new BigDecimal("2.50"), new BigDecimal("0.015"), new BigDecimal("1.00"),
                new BigDecimal("200.00"), new BigDecimal("2.00"), new BigDecimal("4.00"), promotion);
    }

    @Test
    @DisplayName("TC-82 | BR-07 | boundary: none | mobile 100.00 -> fee 1.50 -> commission 0.60")
    void tc82_commissionIsFortyPercentOfTheFee() {
        // Given a mobile top-up of 100.00 paid by an agent
        final BigDecimal fee = new FeeCalculator(config(null))
                .feeFor(ServiceType.MOBILE, "TOPUPNET", new BigDecimal("100.00"), DAY);
        // When the commission is calculated
        final BigDecimal result = commission.commissionFor(fee);
        // Then the fee is 1.50 and the commission is 0.60
        assertThat(fee).isEqualByComparingTo("1.50");
        assertThat(result).isEqualByComparingTo("0.60");
    }

    @Test
    @DisplayName("TC-83 | BR-07, BR-06 | boundary: fee 0.00 | promotion -> commission 0.00")
    void tc83_noCommissionWhenThePromotionMakesTheFeeZero() {
        final Promotion promotion = new Promotion("TOPUPNET", LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 20));
        final BigDecimal fee = new FeeCalculator(config(promotion))
                .feeFor(ServiceType.MOBILE, "TOPUPNET", new BigDecimal("100.00"), DAY);

        final BigDecimal result = commission.commissionFor(fee);

        assertThat(fee).isEqualByComparingTo("0.00");
        assertThat(result).isEqualByComparingTo("0.00");
    }
}
