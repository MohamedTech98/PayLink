package com.paylink.accounts.api;

import com.paylink.accounts.AccountService;
import com.paylink.accounts.persistence.UserEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "Accounts", description = "Customer account registration, verification, and status management")
public class AccountController {

    private final AccountService accountService;

    public AccountController(final AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new customer account and auto-provision an EGP wallet")
    public ResponseEntity<AccountResponse> register(@Valid @RequestBody final RegisterAccountRequest request) {
        final UserEntity user = accountService.registerCustomer(
                request.fullName(),
                request.phone(),
                request.email(),
                request.passwordHash());
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountResponse.from(user));
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Get user account profile")
    public ResponseEntity<AccountResponse> getUser(@PathVariable final UUID userId) {
        final UserEntity user = accountService.getUser(userId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/verify")
    @Operation(summary = "Upgrade customer verification level from BASIC to VERIFIED")
    public ResponseEntity<AccountResponse> verify(
            @PathVariable final UUID userId,
            @RequestParam(required = false) final UUID actorId) {
        final UserEntity user = accountService.upgradeVerification(userId, actorId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/block")
    @Operation(summary = "Block a user account")
    public ResponseEntity<AccountResponse> block(
            @PathVariable final UUID userId,
            @Valid @RequestBody final BlockAccountRequest request) {
        final UserEntity user = accountService.blockAccount(
                userId,
                request.reason(),
                request.blockedUntil(),
                request.actorId());
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/unblock")
    @Operation(summary = "Unblock a user account")
    public ResponseEntity<AccountResponse> unblock(
            @PathVariable final UUID userId,
            @Valid @RequestBody final UnblockAccountRequest request) {
        final UserEntity user = accountService.unblockAccount(
                userId,
                request.reason(),
                request.actorId());
        return ResponseEntity.ok(AccountResponse.from(user));
    }
}
