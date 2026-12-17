package com.sample.wallet.exception;

import java.util.UUID;

import com.sample.wallet.util.AppConstants;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class AccountNotFoundException extends ResponseStatusException {

    public AccountNotFoundException(UUID id) {
        super(HttpStatus.NOT_FOUND, AppConstants.ACCOUNT_NOT_FOUND.formatted(id));
    }
}
