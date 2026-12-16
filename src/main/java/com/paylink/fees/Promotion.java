package com.paylink.fees;

import java.time.LocalDate;

public record Promotion(String billerCode, LocalDate startDate, LocalDate endDate) {
}
