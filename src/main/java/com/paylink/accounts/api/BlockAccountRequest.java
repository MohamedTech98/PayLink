package com.paylink.accounts.api;

import jakarta.validation.constraints.NotBlank;
import java.time.Instant;
import java.util.UUID;

public record BlockAccountRequest(
        @NotBlank String reason,
        Instant blockedUntil,
        UUID actorId) {
}
