package com.sample.wallet.dto.response;

import java.util.UUID;

public record TransferResponse(
        UUID transferId,
        UUID fromAccountId,
        UUID toAccountId,
        long amountPaise,
        long fromBalancePaise,
        long toBalancePaise) {
}
