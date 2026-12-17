package com.sample.wallet.dto.response;

import java.util.UUID;

public record AccountResponse(UUID id, long balancePaise) {
}
