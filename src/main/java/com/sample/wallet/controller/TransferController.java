package com.sample.wallet.controller;

import com.sample.wallet.dto.request.TransferRequest;
import com.sample.wallet.service.WalletService;
import com.sample.wallet.util.AppConstants;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping({"/transfers", "/api/v1/transfers"})
@RequiredArgsConstructor
public class TransferController {

    private final WalletService walletService;

    @PostMapping
    public ResponseEntity<?> transfer(@Valid @RequestBody TransferRequest request,
            @RequestHeader(value = AppConstants.IDEMPOTENCY_KEY_HEADER, required = false) String key) {
        return walletService.transfer(request, key);
    }
}
