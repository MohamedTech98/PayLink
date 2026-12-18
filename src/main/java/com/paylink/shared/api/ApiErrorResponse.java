package com.paylink.shared.api;

import java.time.Instant;
import java.util.List;

public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String errorCode,
        String message,
        String path,
        List<String> details) {

    public ApiErrorResponse {
        if (details == null) {
            details = List.of();
        } else {
            details = List.copyOf(details);
        }
    }
}
