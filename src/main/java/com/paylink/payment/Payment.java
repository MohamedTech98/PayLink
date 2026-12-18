package com.paylink.payment;

import com.paylink.fees.ServiceType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Payment aggregate owned by Payment Processing. Persistence adapters must store the aggregate
 * and its state history in the same transaction.
 */
public class Payment {
    private final UUID id;
    private final String paymentReference;
    private final UUID customerId;
    private final UUID agentId;
    private final UUID inquiryId;
    private final String billerCode;
    private final String serviceCode;
    private final ServiceType serviceType;
    private final String billerReference;
    private final String customerReference;
    private final Map<String, String> billerInputs;
    private final BigDecimal billAmount;
    private final BigDecimal feeAmount;
    private final BigDecimal totalAmount;
    private final String idempotencyKey;
    private final Instant createdAt;
    private final List<PaymentStateHistoryEntry> stateHistory = new ArrayList<>();
    private PaymentStatus status;
    private String failureReason;
    private String billerErrorCode;
    private Instant updatedAt;
    private Instant callbackDeadline;
    private Instant unknownAt;
    private boolean waitingForReconciliation;

    public Payment(
            final UUID id,
            final String paymentReference,
            final UUID customerId,
            final UUID agentId,
            final UUID inquiryId,
            final String billerCode,
            final String serviceCode,
            final ServiceType serviceType,
            final String billerReference,
            final String customerReference,
            final Map<String, String> billerInputs,
            final BigDecimal billAmount,
            final BigDecimal feeAmount,
            final BigDecimal totalAmount,
            final String idempotencyKey,
            final Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.paymentReference = requireText(paymentReference, "paymentReference");
        this.customerId = Objects.requireNonNull(customerId, "customerId");
        this.agentId = agentId;
        this.inquiryId = inquiryId;
        this.billerCode = requireText(billerCode, "billerCode").trim().toUpperCase(java.util.Locale.ROOT);
        this.serviceCode = requireText(serviceCode, "serviceCode");
        this.serviceType = Objects.requireNonNull(serviceType, "serviceType");
        this.billerReference = requireText(billerReference, "billerReference");
        this.customerReference = requireText(customerReference, "customerReference");
        this.billerInputs = Map.copyOf(Objects.requireNonNull(billerInputs, "billerInputs"));
        this.billAmount = positiveMoney(billAmount, "billAmount", true);
        this.feeAmount = positiveMoney(feeAmount, "feeAmount", false);
        this.totalAmount = positiveMoney(totalAmount, "totalAmount", true);
        if (this.totalAmount.compareTo(this.billAmount.add(this.feeAmount)) != 0) {
            throw new IllegalArgumentException("totalAmount must equal billAmount + feeAmount");
        }
        this.idempotencyKey = requireText(idempotencyKey, "idempotencyKey");
        if (idempotencyKey.length() > 64) {
            throw new IllegalArgumentException("idempotencyKey must be at most 64 characters");
        }
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = createdAt;
        this.status = PaymentStatus.INITIATED;
        this.stateHistory.add(new PaymentStateHistoryEntry(
                null, PaymentStatus.INITIATED, "PAYMENT_CREATED", createdAt));
    }

    /**
     * Rehydrates an aggregate from the persisted payment row and complete state history.
     * Persistence adapters should use this factory rather than manufacturing transitions on load.
     */
    public static Payment restore(
            final UUID id,
            final String paymentReference,
            final UUID customerId,
            final UUID agentId,
            final UUID inquiryId,
            final String billerCode,
            final String serviceCode,
            final ServiceType serviceType,
            final String billerReference,
            final String customerReference,
            final Map<String, String> billerInputs,
            final BigDecimal billAmount,
            final BigDecimal feeAmount,
            final BigDecimal totalAmount,
            final String idempotencyKey,
            final Instant createdAt,
            final PaymentStatus status,
            final String failureReason,
            final String billerErrorCode,
            final Instant updatedAt,
            final Instant callbackDeadline,
            final boolean waitingForReconciliation,
            final List<PaymentStateHistoryEntry> persistedHistory) {
        final Payment payment = new Payment(id, paymentReference, customerId, agentId, inquiryId,
                billerCode, serviceCode, serviceType, billerReference, customerReference, billerInputs,
                billAmount, feeAmount, totalAmount, idempotencyKey, createdAt);
        final List<PaymentStateHistoryEntry> history = List.copyOf(
                Objects.requireNonNull(persistedHistory, "persistedHistory"));
        if (history.isEmpty()) {
            throw new IllegalArgumentException("A persisted payment must have an initial state-history entry");
        }
        if (history.get(0).fromStatus() != null
                || history.get(0).toStatus() != PaymentStatus.INITIATED) {
            throw new IllegalArgumentException("The first payment history entry must initialize INITIATED");
        }
        if (history.get(history.size() - 1).toStatus() != status) {
            throw new IllegalArgumentException("Payment status does not match the final history entry");
        }
        payment.stateHistory.clear();
        payment.stateHistory.addAll(history);
        payment.status = Objects.requireNonNull(status, "status");
        payment.failureReason = failureReason;
        payment.billerErrorCode = billerErrorCode;
        payment.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        payment.callbackDeadline = callbackDeadline;
        payment.unknownAt = history.stream()
                .filter(entry -> entry.toStatus() == PaymentStatus.UNKNOWN)
                .map(PaymentStateHistoryEntry::occurredAt)
                .reduce((first, second) -> second)
                .orElse(null);
        payment.waitingForReconciliation = waitingForReconciliation;
        if (waitingForReconciliation && status != PaymentStatus.UNKNOWN) {
            throw new IllegalArgumentException("Only UNKNOWN payments can wait for reconciliation");
        }
        return payment;
    }

    public void transition(final PaymentStatus nextStatus, final String reason, final Instant at) {
        Objects.requireNonNull(nextStatus, "nextStatus");
        Objects.requireNonNull(at, "at");
        PaymentStateMachine.requireAllowed(status, nextStatus);
        stateHistory.add(new PaymentStateHistoryEntry(status, nextStatus, reason, at));
        status = nextStatus;
        updatedAt = at;
        if (nextStatus == PaymentStatus.UNKNOWN) {
            unknownAt = at;
            waitingForReconciliation = false;
        }
    }

    public void markFailureDetails(final String reason, final String providerErrorCode) {
        failureReason = requireText(reason, "failureReason");
        billerErrorCode = providerErrorCode;
    }

    public void setCallbackDeadline(final Instant deadline, final Instant at) {
        callbackDeadline = Objects.requireNonNull(deadline, "deadline");
        updatedAt = Objects.requireNonNull(at, "at");
    }

    public void markWaitingForReconciliation(final Instant at) {
        if (status != PaymentStatus.UNKNOWN) {
            throw new IllegalStateException("Only Unknown payments can wait for reconciliation");
        }
        waitingForReconciliation = true;
        updatedAt = Objects.requireNonNull(at, "at");
    }

    public UUID id() { return id; }
    public String paymentReference() { return paymentReference; }
    public UUID customerId() { return customerId; }
    public UUID agentId() { return agentId; }
    public UUID inquiryId() { return inquiryId; }
    public String billerCode() { return billerCode; }
    public String serviceCode() { return serviceCode; }
    public ServiceType serviceType() { return serviceType; }
    public String billerReference() { return billerReference; }
    public String customerReference() { return customerReference; }
    public Map<String, String> billerInputs() { return billerInputs; }
    public BigDecimal billAmount() { return billAmount; }
    public BigDecimal feeAmount() { return feeAmount; }
    public BigDecimal totalAmount() { return totalAmount; }
    public String idempotencyKey() { return idempotencyKey; }
    public PaymentStatus status() { return status; }
    public String failureReason() { return failureReason; }
    public String billerErrorCode() { return billerErrorCode; }
    public Instant createdAt() { return createdAt; }
    public Instant updatedAt() { return updatedAt; }
    public Instant callbackDeadline() { return callbackDeadline; }
    public Instant unknownAt() { return unknownAt; }
    public boolean waitingForReconciliation() { return waitingForReconciliation; }
    public List<PaymentStateHistoryEntry> stateHistory() { return List.copyOf(stateHistory); }

    private static String requireText(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        return value;
    }

    private static BigDecimal positiveMoney(
            final BigDecimal value, final String name, final boolean strictlyPositive) {
        Objects.requireNonNull(value, name);
        if (strictlyPositive && value.signum() <= 0) {
            throw new IllegalArgumentException(name + " has an invalid sign");
        }
        if (!strictlyPositive && value.signum() < 0) {
            throw new IllegalArgumentException(name + " has an invalid sign");
        }
        if (value.scale() > 2) {
            throw new IllegalArgumentException(name + " must have at most two decimal places");
        }
        return value;
    }
}
