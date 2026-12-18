package com.paylink.accounts.api;

import com.paylink.accounts.AccountService;
import com.paylink.accounts.persistence.UserEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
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
import org.springframework.web.server.ResponseStatusException;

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

    @PostMapping("/staff")
    @Operation(summary = "Provision an AGENT, SUPPORT, or ADMIN account with an EGP wallet (Admin only)")
    public ResponseEntity<AccountResponse> createStaff(
            @Valid @RequestBody final CreateStaffAccountRequest request,
            final HttpServletRequest httpRequest) {
        final UUID actorId = requireRole(httpRequest, "ADMIN");
        final UserEntity user = accountService.createStaffOrAgentAccount(
                request.fullName(),
                request.phone(),
                request.email(),
                request.password(),
                request.role(),
                actorId);
        return ResponseEntity.status(HttpStatus.CREATED).body(AccountResponse.from(user));
    }

    @GetMapping
    @Operation(summary = "List accounts or look up by phone (Agent, Support, or Admin)")
    public ResponseEntity<List<AccountResponse>> listAccounts(
            @RequestParam(required = false) final String role,
            @RequestParam(required = false) final String phone,
            final HttpServletRequest httpRequest) {
        requireRole(httpRequest, "ADMIN", "SUPPORT", "AGENT");
        if (phone != null && !phone.isBlank()) {
            return ResponseEntity.ok(List.of(AccountResponse.from(accountService.getByPhone(phone))));
        }
        final List<AccountResponse> users = accountService.listUsers(role).stream()
                .map(AccountResponse::from)
                .toList();
        return ResponseEntity.ok(users);
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Get user account profile")
    public ResponseEntity<AccountResponse> getUser(
            @PathVariable final UUID userId,
            final HttpServletRequest httpRequest) {
        enforceSelfOrPrivileged(httpRequest, userId);
        final UserEntity user = accountService.getUser(userId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/verify")
    @Operation(summary = "Upgrade customer verification level from BASIC to VERIFIED")
    public ResponseEntity<AccountResponse> verify(
            @PathVariable final UUID userId,
            @RequestParam(required = false) final UUID actorId,
            final HttpServletRequest httpRequest) {
        final UUID effectiveActorId = requireRole(httpRequest, "ADMIN");
        final UserEntity user = accountService.upgradeVerification(userId, effectiveActorId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/block")
    @Operation(summary = "Block a user account")
    public ResponseEntity<AccountResponse> block(
            @PathVariable final UUID userId,
            @Valid @RequestBody final BlockAccountRequest request,
            final HttpServletRequest httpRequest) {
        final UUID effectiveActorId = requireRole(httpRequest, "SUPPORT", "ADMIN");
        final UserEntity user = accountService.blockAccount(
                userId,
                request.reason(),
                request.blockedUntil(),
                effectiveActorId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    @PatchMapping("/{userId}/unblock")
    @Operation(summary = "Unblock a user account")
    public ResponseEntity<AccountResponse> unblock(
            @PathVariable final UUID userId,
            @Valid @RequestBody final UnblockAccountRequest request,
            final HttpServletRequest httpRequest) {
        final UUID effectiveActorId = requireRole(httpRequest, "SUPPORT", "ADMIN");
        final UserEntity user = accountService.unblockAccount(
                userId,
                request.reason(),
                effectiveActorId);
        return ResponseEntity.ok(AccountResponse.from(user));
    }

    private static void enforceSelfOrPrivileged(final HttpServletRequest request, final UUID targetUserId) {
        final UUID callerId = requirePrincipalId(request);
        if (hasAnyRole(request, "ADMIN", "SUPPORT", "AGENT")) {
            return;
        }
        if (!callerId.equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access another user's account");
        }
    }

    private static UUID requireRole(final HttpServletRequest request, final String... allowedRoles) {
        final UUID actorId = requirePrincipalId(request);
        if (!hasAnyRole(request, allowedRoles)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Insufficient permissions");
        }
        return actorId;
    }

    private static boolean hasAnyRole(final HttpServletRequest request, final String... roles) {
        for (final String role : roles) {
            if (request.isUserInRole(role) || request.isUserInRole("ROLE_" + role)) {
                return true;
            }
        }
        return false;
    }

    private static UUID requirePrincipalId(final HttpServletRequest request) {
        if (request == null || request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        try {
            return UUID.fromString(request.getUserPrincipal().getName());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid principal", exception);
        }
    }

    public record CreateStaffAccountRequest(
            @NotBlank String fullName,
            @NotBlank
            @Pattern(
                    regexp = AccountService.EGYPT_PHONE_REGEX,
                    message = AccountService.PHONE_VALIDATION_MESSAGE)
            String phone,
            @Email String email,
            @NotBlank @Size(min = 6, max = 100) String password,
            @NotBlank String role) {
    }
}
