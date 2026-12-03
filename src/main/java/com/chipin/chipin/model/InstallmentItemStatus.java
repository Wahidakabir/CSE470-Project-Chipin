package com.chipin.chipin.model;

/**
 * Lifecycle states for a single scheduled installment item (Feature 13).
 */
public enum InstallmentItemStatus {
    /**
     * Scheduled and unpaid (no active verification claim, or previous claim was rejected).
     */
    PENDING,

    /**
     * Debtor has submitted a payment verification claim (PENDING or DISPUTED) awaiting confirmation.
     * Does not reduce the plan's outstanding balance until confirmed.
     */
    PENDING_VERIFICATION,

    /**
     * Linked payment verification was confirmed and recorded as a DebtSettlement.
     */
    PAID,

    /**
     * Remaining scheduled installment superseded by early full payoff or plan cancellation.
     */
    CANCELLED
}
