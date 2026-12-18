package com.paylink.messaging;

import java.time.LocalDate;
import java.util.UUID;

public record ReconciliationRequestPayload(
        String billerCode,
        LocalDate fileDate,
        String fileName,
        String csvContent,
        UUID actorId) {
}
