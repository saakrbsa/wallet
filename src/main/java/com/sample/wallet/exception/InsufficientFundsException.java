package com.sample.wallet.exception;

import com.sample.wallet.util.AppConstants;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class InsufficientFundsException extends ResponseStatusException {

    public InsufficientFundsException() {
        super(HttpStatus.UNPROCESSABLE_ENTITY, AppConstants.INSUFFICIENT_FUNDS);
    }
}
