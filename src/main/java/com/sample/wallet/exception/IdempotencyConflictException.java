package com.sample.wallet.exception;

import com.sample.wallet.util.AppConstants;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class IdempotencyConflictException extends ResponseStatusException {

    public IdempotencyConflictException() {
        super(HttpStatus.CONFLICT, AppConstants.KEY_CONFLICT);
    }
}
