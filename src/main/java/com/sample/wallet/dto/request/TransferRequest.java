package com.sample.wallet.dto.request;

import java.util.UUID;

import com.sample.wallet.util.AppConstants;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record TransferRequest(
        @NotNull(message = "fromAccountId is required.") UUID fromAccountId,
        @NotNull(message = "toAccountId is required.") UUID toAccountId,
        @Positive(message = AppConstants.INVALID_AMOUNT) long amountPaise) {
}
