package com.sample.wallet.controller;

import java.net.URI;
import java.util.UUID;

import com.sample.wallet.dto.request.DepositRequest;
import com.sample.wallet.dto.response.AccountResponse;
import com.sample.wallet.service.WalletService;
import com.sample.wallet.util.AppConstants;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping({"/accounts", "/api/v1/accounts"})
@RequiredArgsConstructor
public class AccountController {

    private final WalletService walletService;

    @PostMapping
    public ResponseEntity<AccountResponse> createAccount() {
        AccountResponse account = walletService.createAccount();
        URI location = ServletUriComponentsBuilder.fromCurrentRequestUri()
                .path("/{id}").buildAndExpand(account.id()).toUri();
        return ResponseEntity.created(location).body(account);
    }

    @GetMapping("/{id}")
    public AccountResponse getAccount(@PathVariable UUID id) {
        return walletService.getAccount(id);
    }

    @PostMapping("/{id}/deposit")
    public ResponseEntity<?> deposit(@PathVariable UUID id, @Valid @RequestBody DepositRequest request,
            @RequestHeader(value = AppConstants.IDEMPOTENCY_KEY_HEADER, required = false) String key) {
        return walletService.deposit(id, request, key);
    }
}
