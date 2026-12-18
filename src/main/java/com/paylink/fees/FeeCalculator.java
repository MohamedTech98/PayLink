package com.paylink.fees;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;

public class FeeCalculator {

    private static final BigDecimal ZERO_FEE = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private final FeeConfig config;
    private final Map<ServiceType, FeeStrategy> strategies;

    public FeeCalculator(final FeeConfig config) {
        this(config, defaultStrategies());
    }

    public FeeCalculator(final FeeConfig config, final Map<ServiceType, FeeStrategy> strategies) {
        if (config == null) {
            throw new IllegalArgumentException("config must not be null");
        }
        if (strategies == null) {
            throw new IllegalArgumentException("strategies must not be null");
        }
        this.config = config;
        this.strategies = new EnumMap<>(ServiceType.class);
        this.strategies.putAll(strategies);
    }

    public BigDecimal feeFor(
            final ServiceType serviceType,
            final String billerCode,
            final BigDecimal amount,
            final LocalDate date) {
        if (serviceType == null) {
            throw new IllegalArgumentException("serviceType must not be null");
        }
        if (amount == null) {
            throw new IllegalArgumentException("amount must not be null");
        }
        if (date == null) {
            throw new IllegalArgumentException("date must not be null");
        }
        if (isPromotionApplicable(billerCode, date)) {
            return ZERO_FEE;
        }
        final FeeStrategy strategy = strategies.get(serviceType);
        if (strategy == null) {
            throw new IllegalArgumentException("No fee strategy registered for service type: " + serviceType);
        }
        return strategy.calculate(amount, config);
    }

    private boolean isPromotionApplicable(final String billerCode, final LocalDate date) {
        final Promotion promotion = config.promotion();
        if (promotion == null || billerCode == null) {
            return false;
        }
        if (!promotion.billerCode().equals(billerCode)) {
            return false;
        }
        return !date.isBefore(promotion.startDate()) && !date.isAfter(promotion.endDate());
    }

    private static Map<ServiceType, FeeStrategy> defaultStrategies() {
        final Map<ServiceType, FeeStrategy> map = new EnumMap<>(ServiceType.class);
        final FeeStrategy fixedStrategy = new FixedFeeStrategy();
        map.put(ServiceType.ELECTRICITY, fixedStrategy);
        map.put(ServiceType.WATER, fixedStrategy);
        map.put(ServiceType.MOBILE, new PercentageFeeStrategy());
        map.put(ServiceType.INTERNET, new TieredFeeStrategy());
        return map;
    }
}
