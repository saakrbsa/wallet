package com.sample.wallet.service;

import java.util.UUID;

import com.sample.wallet.dto.request.DepositRequest;
import com.sample.wallet.dto.request.TransferRequest;
import com.sample.wallet.dto.response.AccountResponse;
import org.springframework.http.ResponseEntity;

public interface WalletService {

    AccountResponse createAccount();

    AccountResponse getAccount(UUID id);

    ResponseEntity<?> deposit(UUID id, DepositRequest request, String key);

    ResponseEntity<?> transfer(TransferRequest request, String key);
}
