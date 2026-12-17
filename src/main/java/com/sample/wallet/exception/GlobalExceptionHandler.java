package com.sample.wallet.exception;

import com.sample.wallet.dto.response.ErrorResponse;
import com.sample.wallet.util.AppConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler({AccountNotFoundException.class, InsufficientFundsException.class,
            InvalidTransferException.class, IdempotencyConflictException.class, ResponseStatusException.class})
    public ResponseEntity<ErrorResponse> handleWalletError(ResponseStatusException ex) {
        return error(HttpStatus.valueOf(ex.getStatusCode().value()), ex.getReason());
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleLockFailure() {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Account is busy. Retry with the same idempotency key.");
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        HttpStatus httpStatus = HttpStatus.valueOf(status.value());
        String message = switch (ex) {
            case MethodArgumentNotValidException invalid -> invalid.getBindingResult().getFieldErrors().stream()
                    .map(field -> field.getDefaultMessage())
                    .sorted().findFirst().orElse("Request validation failed.");
            case HttpMessageNotReadableException ignored -> AppConstants.INVALID_BODY;
            case MethodArgumentTypeMismatchException ignored -> "Account ID must be a UUID.";
            case ErrorResponseException error -> error.getBody().getDetail();
            default -> httpStatus.getReasonPhrase();
        };
        return new ResponseEntity<>(ErrorResponse.of(httpStatus, message), headers, httpStatus);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedError(Exception ex) {
        log.error("Unexpected wallet error", ex);
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed.");
    }

    private ResponseEntity<ErrorResponse> error(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message));
    }
}
