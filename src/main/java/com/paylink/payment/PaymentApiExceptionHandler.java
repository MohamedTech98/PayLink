package com.paylink.payment;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Payment API error mapping; takes precedence over the global fallback handler. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {PaymentController.class, TopUpNetCallbackController.class})
public class PaymentApiExceptionHandler {
    @ExceptionHandler(PaymentRequestException.class)
    public ResponseEntity<PaymentApiError> handlePaymentRequest(final PaymentRequestException exception) {
        return ResponseEntity.status(exception.httpStatus())
                .body(new PaymentApiError(exception.code(), exception.getMessage()));
    }

    @ExceptionHandler({IllegalArgumentException.class, MissingRequestHeaderException.class,
            MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<PaymentApiError> handleValidation(final Exception exception) {
        final String message;
        if (exception instanceof MethodArgumentNotValidException validation
                && validation.getBindingResult().getFieldError() != null) {
            message = validation.getBindingResult().getFieldError().getDefaultMessage();
        } else if (exception instanceof MissingRequestHeaderException missingHeader) {
            message = "Missing required header: " + missingHeader.getHeaderName();
        } else if (exception instanceof HttpMessageNotReadableException) {
            message = "Request body is missing or contains invalid JSON";
        } else {
            message = exception.getMessage();
        }
        return ResponseEntity.unprocessableEntity()
                .body(new PaymentApiError("VALIDATION_ERROR", message));
    }
}
