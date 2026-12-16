package com.paylink.wallet;

import java.math.BigDecimal;

public record LedgerEntry(LedgerEntryType type, BigDecimal amount) {
}
