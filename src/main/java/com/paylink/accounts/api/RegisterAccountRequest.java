package com.paylink.accounts.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record RegisterAccountRequest(
        @NotBlank String fullName,
        @NotBlank String phone,
        @Email String email,
        String passwordHash) {
}
