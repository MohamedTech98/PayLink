package com.paylink.wallet.api;

import com.paylink.wallet.WalletBalanceSnapshot;
import com.paylink.wallet.WalletService;
import com.paylink.wallet.persistence.LedgerEntryEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    public ResponseEntity<WalletBalanceResponse> getBalance(@PathVariable final UUID userId) {
        final WalletBalanceSnapshot snapshot = walletService.getWalletBalance(userId);
        return ResponseEntity.ok(WalletBalanceResponse.from(snapshot));
    }

    @PostMapping("/{userId}/top-up")
    @Operation(summary = "Top up a user's wallet using a registered top-up method strategy")
    public ResponseEntity<WalletBalanceResponse> topUp(
            @PathVariable final UUID userId,
            @Valid @RequestBody final TopUpRequest request) {
        final WalletBalanceSnapshot snapshot = walletService.topUp(
                userId,
                request.amount(),
                request.source(),
                request.externalReference(),
                request.agentId());
        return ResponseEntity.ok(WalletBalanceResponse.from(snapshot));
    }

    @GetMapping("/{userId}/ledger")
    @Operation(summary = "Get chronological immutable ledger entries for a user's wallet")
    public ResponseEntity<List<LedgerEntryResponse>> getLedger(@PathVariable final UUID userId) {
        final List<LedgerEntryEntity> entries = walletService.getLedger(userId);
        final List<LedgerEntryResponse> response = entries.stream()
                .map(LedgerEntryResponse::from)
                .toList();
        return ResponseEntity.ok(response);
    }
}
