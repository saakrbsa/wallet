package com.sample.wallet.service.implementation;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sample.wallet.dto.request.DepositRequest;
import com.sample.wallet.dto.request.TransferRequest;
import com.sample.wallet.dto.response.AccountResponse;
import com.sample.wallet.dto.response.ErrorResponse;
import com.sample.wallet.dto.response.TransferResponse;
import com.sample.wallet.entity.Account;
import com.sample.wallet.entity.IdempotencyRecord;
import com.sample.wallet.entity.enums.OperationType;
import com.sample.wallet.exception.AccountNotFoundException;
import com.sample.wallet.exception.IdempotencyConflictException;
import com.sample.wallet.exception.InsufficientFundsException;
import com.sample.wallet.exception.InvalidTransferException;
import com.sample.wallet.repository.AccountRepository;
import com.sample.wallet.repository.IdempotencyRecordRepository;
import com.sample.wallet.service.WalletService;
import com.sample.wallet.util.AppConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class WalletServiceImpl implements WalletService {

    private final AccountRepository accounts;
    private final IdempotencyRecordRepository records;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public AccountResponse createAccount() {
        return snapshot(accounts.save(Account.builder().balancePaise(0).build()));
    }

    @Override
    @Transactional(readOnly = true)
    public AccountResponse getAccount(UUID id) {
        return snapshot(accounts.findById(id).orElseThrow(() -> new AccountNotFoundException(id)));
    }

    @Override
    @Transactional
    public ResponseEntity<?> deposit(UUID id, DepositRequest request, String key) {
        long amount = request.amountPaise();
        requirePositive(amount);
        return execute(key, OperationType.DEPOSIT, id, null, amount, AccountResponse.class, () -> {
            Account account = lockAccount(id);
            account.setBalancePaise(checkedCredit(account, amount));
            return snapshot(account);
        });
    }

    @Override
    @Transactional
    public ResponseEntity<?> transfer(TransferRequest request, String key) {
        requirePositive(request.amountPaise());
        return execute(key, OperationType.TRANSFER, request.fromAccountId(), request.toAccountId(),
                request.amountPaise(), TransferResponse.class, () -> moveFunds(request));
    }

    private TransferResponse moveFunds(TransferRequest request) {
        UUID fromId = request.fromAccountId();
        UUID toId = request.toAccountId();
        long amount = request.amountPaise();
        if (fromId.equals(toId)) {
            throw new InvalidTransferException(AppConstants.SAME_ACCOUNT);
        }

        // Opposing transfers must wait on the same first row, regardless of direction.
        boolean fromFirst = fromId.compareTo(toId) < 0;
        Account first = lockAccount(fromFirst ? fromId : toId);
        Account second = lockAccount(fromFirst ? toId : fromId);
        Account from = fromFirst ? first : second;
        Account to = fromFirst ? second : first;

        if (from.getBalancePaise() < amount) {
            throw new InsufficientFundsException();
        }
        // Finish all checks before changing either managed entity.
        long newDestinationBalance = checkedCredit(to, amount);
        from.setBalancePaise(from.getBalancePaise() - amount);
        to.setBalancePaise(newDestinationBalance);
        return new TransferResponse(UUID.randomUUID(), fromId, toId, amount,
                from.getBalancePaise(), to.getBalancePaise());
    }

    private Account lockAccount(UUID id) {
        return accounts.findByIdForUpdate(id).orElseThrow(() -> new AccountNotFoundException(id));
    }

    private AccountResponse snapshot(Account account) {
        return new AccountResponse(account.getId(), account.getBalancePaise());
    }

    private void requirePositive(long amount) {
        if (amount <= 0) {
            throw new InvalidTransferException(AppConstants.INVALID_AMOUNT);
        }
    }

    private long checkedCredit(Account account, long amount) {
        try {
            return Math.addExact(account.getBalancePaise(), amount);
        } catch (ArithmeticException ex) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, AppConstants.BALANCE_OVERFLOW);
        }
    }

    private <T> ResponseEntity<?> execute(String key, OperationType operation, UUID accountId, UUID destinationId,
            long amount, Class<T> responseType, Supplier<T> action) {
        if (key == null) {
            return ResponseEntity.ok(action.get());
        }
        if (key.isBlank() || key.length() > AppConstants.MAX_KEY_LENGTH) {
            throw new InvalidTransferException(AppConstants.INVALID_KEY);
        }

        String hash = AppConstants.requestHash(operation, accountId, destinationId, amount);
        IdempotencyRecord record = records.findById(key).orElseGet(() -> {
            // Reserve before locking accounts. The row and the balance changes commit together.
            records.reserve(key);
            return records.findById(key).orElseThrow();
        });
        if (record.getRequestHash() != null) {
            if (!hash.equals(record.getRequestHash())) {
                throw new IdempotencyConflictException();
            }
            return replay(record, responseType);
        }

        ResponseEntity<?> response;
        try {
            response = ResponseEntity.ok(action.get());
        } catch (ResponseStatusException ex) {
            // Business refusals happen before mutation and must replay even if balances later change.
            if (!ex.getStatusCode().is4xxClientError()) {
                throw ex;
            }
            HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
            response = ResponseEntity.status(status).body(ErrorResponse.of(status, ex.getReason()));
        }

        record.setOperationType(operation);
        record.setRequestHash(hash);
        record.setCreatedAt(Instant.now());
        record.setResponseStatus(response.getStatusCode().value());
        try {
            record.setResponseBody(objectMapper.writeValueAsString(response.getBody()));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not store the wallet response", ex);
        }
        return response;
    }

    private ResponseEntity<?> replay(IdempotencyRecord record, Class<?> successType) {
        HttpStatus status = HttpStatus.valueOf(record.getResponseStatus());
        Class<?> type = status.is2xxSuccessful() ? successType : ErrorResponse.class;
        try {
            return ResponseEntity.status(status).body(objectMapper.readValue(record.getResponseBody(), type));
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not read the stored wallet response", ex);
        }
    }
}
