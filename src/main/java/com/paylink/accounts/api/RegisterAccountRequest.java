package com.paylink.accounts.api;

import com.paylink.accounts.AccountService;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record RegisterAccountRequest(
        @NotBlank String fullName,
        @NotBlank
        @Pattern(
                regexp = AccountService.EGYPT_PHONE_REGEX,
                message = AccountService.PHONE_VALIDATION_MESSAGE)
        String phone,
        @Email String email,
        String passwordHash) {
}
