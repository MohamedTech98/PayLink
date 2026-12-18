package com.paylink.shared.api;

import com.paylink.payment.IllegalPaymentTransitionException;
import com.paylink.wallet.InsufficientFundsException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Order(Ordered.LOWEST_PRECEDENCE)
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            final MethodArgumentNotValidException ex,
            final HttpServletRequest request) {
        final List<String> details = new ArrayList<>();
        for (final FieldError error : ex.getBindingResult().getFieldErrors()) {
            details.add(error.getField() + ": " + error.getDefaultMessage());
        }
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Request validation failed",
                request.getRequestURI(),
                details);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(
            final IllegalArgumentException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.BAD_REQUEST,
                "INVALID_ARGUMENT",
                safeMessage(ex.getMessage(), "Invalid request argument"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(DuplicateAccountException.class)
    public ResponseEntity<ApiErrorResponse> handleDuplicateAccount(
            final DuplicateAccountException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.CONFLICT,
                "DUPLICATE_ACCOUNT",
                safeMessage(ex.getMessage(), "Account already exists"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            final ResourceNotFoundException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                safeMessage(ex.getMessage(), "Requested resource was not found"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(IllegalPaymentTransitionException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalPaymentTransition(
            final IllegalPaymentTransitionException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.CONFLICT,
                "ILLEGAL_PAYMENT_TRANSITION",
                safeMessage(ex.getMessage(), "Payment state transition is not allowed"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(InsufficientFundsException.class)
    public ResponseEntity<ApiErrorResponse> handleInsufficientFunds(
            final InsufficientFundsException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "INSUFFICIENT_FUNDS",
                safeMessage(ex.getMessage(), "Insufficient available balance"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(
            final ResponseStatusException ex,
            final HttpServletRequest request) {
        final HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        return buildResponse(
                status,
                status.name(),
                safeMessage(ex.getReason(), status.getReasonPhrase()),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleOptimisticLock(
            final OptimisticLockingFailureException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.CONFLICT,
                "CONCURRENT_MODIFICATION",
                "Resource was modified concurrently; please retry",
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNoResourceFound(
            final NoResourceFoundException ex,
            final HttpServletRequest request) {
        return buildResponse(
                HttpStatus.NOT_FOUND,
                "RESOURCE_NOT_FOUND",
                safeMessage(ex.getMessage(), "Endpoint or resource was not found"),
                request.getRequestURI(),
                List.of());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleUnexpected(
            final Exception ex,
            final HttpServletRequest request) {
        LOG.error("Unhandled exception on path {}", request.getRequestURI(), ex);
        return buildResponse(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_SERVER_ERROR",
                "An unexpected error occurred",
                request.getRequestURI(),
                List.of());
    }

    private ResponseEntity<ApiErrorResponse> buildResponse(
            final HttpStatus status,
            final String errorCode,
            final String message,
            final String path,
            final List<String> details) {
        final ApiErrorResponse body = new ApiErrorResponse(
                Instant.now(),
                status.value(),
                errorCode,
                message,
                path,
                details);
        return ResponseEntity.status(status).body(body);
    }

    private String safeMessage(final String message, final String fallback) {
        if (message == null || message.isBlank()) {
            return fallback;
        }
        return message;
    }
}