package com.paylink.wallet.api;

import com.paylink.wallet.WalletBalanceSnapshot;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.security.Principal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/wallets")
@Tag(name = "Wallets", description = "Wallet balances, top-ups, and immutable ledger queries")
public class WalletController {

    private final WalletService walletService;

    public WalletController(final WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Get derived available and held balances for a user's wallet")
    public ResponseEntity<WalletBalanceResponse> getBalance(
            @PathVariable final UUID userId,
            final HttpServletRequest httpRequest) {
        enforceReadAccess(httpRequest, userId);
        final WalletBalanceSnapshot snapshot = walletService.getWalletBalance(userId);
        return ResponseEntity.ok(WalletBalanceResponse.from(snapshot));
    }

    @PostMapping("/{userId}/top-up")
    @Operation(summary = "Top up a user's wallet using a registered top-up method strategy")
    public ResponseEntity<WalletBalanceResponse> topUp(
            @PathVariable final UUID userId,
            @Valid @RequestBody final TopUpRequest request,
            final HttpServletRequest httpRequest) {
        final UUID effectiveAgentId = enforceTopUpAccess(httpRequest, userId, request);
        final WalletBalanceSnapshot snapshot = walletService.topUp(
                userId,
                request.amount(),
                request.source(),
                request.externalReference(),
                effectiveAgentId);
        return ResponseEntity.ok(WalletBalanceResponse.from(snapshot));
    }

    @GetMapping("/{userId}/ledger")
    @Operation(summary = "Get chronological immutable ledger entries for a user's wallet")
    public ResponseEntity<List<LedgerEntryResponse>> getLedger(
            @PathVariable final UUID userId,
            final HttpServletRequest httpRequest) {
        enforceReadAccess(httpRequest, userId);
        final List<LedgerEntryEntity> entries = walletService.getLedger(userId);
        final List<LedgerEntryResponse> response = entries.stream()
                .map(LedgerEntryResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }

    private static void enforceReadAccess(final HttpServletRequest request, final UUID targetUserId) {
        if (request == null || request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        if (request.isUserInRole("SUPPORT") || request.isUserInRole("ROLE_SUPPORT")
                || request.isUserInRole("ADMIN") || request.isUserInRole("ROLE_ADMIN")) {
            return;
        }
        final UUID callerId = UUID.fromString(request.getUserPrincipal().getName());
        if (!callerId.equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot access another user's wallet");
        }
    }

    private static UUID enforceTopUpAccess(
            final HttpServletRequest request, final UUID targetUserId, final TopUpRequest body) {
        if (request == null || request.getUserPrincipal() == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication is required");
        }
        final Principal principal = request.getUserPrincipal();
        final UUID callerId = UUID.fromString(principal.getName());
        final String source = body.source().trim().toUpperCase(Locale.ROOT);
        if ("AGENT_CASH".equals(source)) {
            if (!request.isUserInRole("AGENT") && !request.isUserInRole("ROLE_AGENT")
                    && !request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")) {
                throw new ResponseStatusException(
                        HttpStatus.FORBIDDEN, "Only agents may perform AGENT_CASH top-ups");
            }
            return callerId;
        }
        if (!request.isUserInRole("ADMIN") && !request.isUserInRole("ROLE_ADMIN")
                && !callerId.equals(targetUserId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Cannot top up another customer's wallet");
        }
        return body.agentId();
    }
}
