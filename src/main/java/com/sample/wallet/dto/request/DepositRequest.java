package com.sample.wallet.dto.request;

import com.sample.wallet.util.AppConstants;
import jakarta.validation.constraints.Positive;

public record DepositRequest(@Positive(message = AppConstants.INVALID_AMOUNT) long amountPaise) {
}
