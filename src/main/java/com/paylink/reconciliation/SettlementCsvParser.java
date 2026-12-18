package com.paylink.reconciliation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class SettlementCsvParser {

    public List<SettlementCsvRow> parse(final String csvContent) {
        if (csvContent == null || csvContent.isBlank()) {
            return List.of();
        }
        final List<SettlementCsvRow> rows = new ArrayList<>();
        final String[] lines = csvContent.split("\\r?\\n");
        for (int index = 0; index < lines.length; index++) {
            final String line = lines[index].trim();
            if (line.isEmpty()) {
                continue;
            }
            if (index == 0 && line.toLowerCase(Locale.ROOT).startsWith("payment_reference")) {
                continue;
            }
            final String[] parts = line.split(",", -1);
            if (parts.length < 5) {
                throw new IllegalArgumentException(
                        "Invalid CSV row at line " + (index + 1) + ": expected 5 columns");
            }
            final String paymentReference = parts[0].trim();
            final String billerReference = parts[1].trim();
            final BigDecimal amount = new BigDecimal(parts[2].trim()).setScale(2, RoundingMode.HALF_UP);
            final String timestamp = parts[3].trim();
            final String status = parts[4].trim().toUpperCase(Locale.ROOT);
            if (paymentReference.isBlank()) {
                throw new IllegalArgumentException("Blank payment_reference at line " + (index + 1));
            }
            rows.add(new SettlementCsvRow(paymentReference, billerReference, amount, timestamp, status));
        }
        return rows;
    }

    public record SettlementCsvRow(
            String paymentReference,
            String billerReference,
            BigDecimal amount,
            String timestamp,
            String status) {

        public boolean isPaid() {
            return "PAID".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status);
        }
    }
}
