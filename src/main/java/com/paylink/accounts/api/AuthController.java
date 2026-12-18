package com.paylink.accounts.api;

import com.paylink.accounts.AccountService;
import com.paylink.accounts.persistence.UserEntity;
import com.paylink.shared.security.JwtTokenService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Customer registration, login, and JWT profile endpoints")
public class AuthController {

    private final AccountService accountService;
    private final JwtTokenService jwtTokenService;

    public AuthController(
            final AccountService accountService,
            final JwtTokenService jwtTokenService) {
        this.accountService = accountService;
        this.jwtTokenService = jwtTokenService;
    }

    @PostMapping("/register")
    @Operation(summary = "Register a new customer with password hashing and receive a JWT access token")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody final RegisterAuthRequest request) {
        final UserEntity user = accountService.registerCustomer(
                request.fullName(),
                request.phone(),
                request.email(),
                request.password());
        final JwtTokenService.IssuedToken issued = jwtTokenService.issueToken(
                user.getUserId(), user.getRole(), user.getPhone(), user.getFullName());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new AuthResponse(issued.token(), "Bearer", issued.expiresAt(), AccountResponse.from(user)));
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with mobile phone and password to obtain a JWT token")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody final LoginRequest request) {
        final UserEntity user = accountService.authenticate(request.phone(), request.password());
        final JwtTokenService.IssuedToken issued = jwtTokenService.issueToken(
                user.getUserId(), user.getRole(), user.getPhone(), user.getFullName());
        return ResponseEntity.ok(
                new AuthResponse(issued.token(), "Bearer", issued.expiresAt(), AccountResponse.from(user)));
    }

    @GetMapping("/me")
    @Operation(summary = "Get the currently authenticated user profile")
    public ResponseEntity<AccountResponse> me(final Principal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        final UUID userId;
        try {
            userId = UUID.fromString(principal.getName());
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid principal", exception);
        }
        return ResponseEntity.ok(AccountResponse.from(accountService.getUser(userId)));
    }

    public record RegisterAuthRequest(
            @NotBlank String fullName,
            @NotBlank
            @Pattern(
                    regexp = AccountService.EGYPT_PHONE_REGEX,
                    message = AccountService.PHONE_VALIDATION_MESSAGE)
            String phone,
            @Email String email,
            @NotBlank @Size(min = 6, max = 100) String password) {
    }

    public record LoginRequest(
            @NotBlank
            @Pattern(
                    regexp = AccountService.EGYPT_PHONE_REGEX,
                    message = AccountService.PHONE_VALIDATION_MESSAGE)
            String phone,
            @NotBlank String password) {
    }

    public record AuthResponse(
            String token,
            String tokenType,
            Instant expiresAt,
            AccountResponse user) {
    }
}
