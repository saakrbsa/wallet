package com.sample.wallet.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

import com.sample.wallet.entity.enums.OperationType;

public final class AppConstants {

    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    public static final int MAX_KEY_LENGTH = 255;
    public static final String INVALID_KEY = "Idempotency-Key must contain 1 to 255 non-blank characters.";
    public static final String KEY_CONFLICT = "This Idempotency-Key was already used for a different request.";
    public static final String INVALID_AMOUNT = "amountPaise must be a positive integer.";
    public static final String INVALID_BODY = "Expected a JSON object with a whole number of paise and valid account IDs.";
    public static final String SAME_ACCOUNT = "Source and destination accounts must be different.";
    public static final String INSUFFICIENT_FUNDS = "The source account has insufficient funds.";
    public static final String BALANCE_OVERFLOW = "The resulting balance would exceed the maximum supported balance.";
    public static final String ACCOUNT_NOT_FOUND = "Account %s was not found.";

    private AppConstants() {
    }

    // Fixed-width UUIDs and a decimal integer make this independent of JSON layout and URL aliases.
    public static String requestHash(OperationType operation, UUID accountId, UUID destinationId, long amountPaise) {
        String canonical = operation + "|" + accountId + "|" + destinationId + "|" + amountPaise;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
    }
}
