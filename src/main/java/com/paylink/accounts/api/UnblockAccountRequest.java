package com.paylink.accounts.api;

import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

public record UnblockAccountRequest(
        @NotBlank String reason,
        UUID actorId) {
}
