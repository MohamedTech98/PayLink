package com.paylink.payment;

/** Outcome of a TopUpNet webhook; duplicate/conflicting callbacks are logged, not re-applied. */
public enum CallbackHandlingResult {
    PROCESSED,
    DUPLICATE_IGNORED,
    CONFLICT_IGNORED,
    UNKNOWN_REFERENCE,
    INVALID_CALLBACK,
    LATE_CALLBACK_IGNORED
}
