package com.chipin.chipin.model;

/**
 * Lifecycle states for Feature 12: Payment Verification and Receipt Reconciliation.
 */
public enum VerificationStatus {
    /**
     * Debtor has submitted a payment claim with evidence; awaiting creditor confirmation or rejection.
     */
    PENDING,

    /**
     * Creditor has confirmed receiving the payment; ledger is updated with a DebtSettlement.
     */
    CONFIRMED,

    /**
     * Creditor has denied receiving the payment; debt remains unresolved in the ledger.
     */
    REJECTED,

    /**
     * Debtor has disputed the creditor's rejection; awaiting administrator dispute review.
     */
    DISPUTED,

    /**
     * Group administrator reviewed dispute and confirmed the payment; ledger is updated.
     */
    RESOLVED_CONFIRMED,

    /**
     * Group administrator reviewed dispute and upheld the rejection; ledger remains unchanged.
     */
    RESOLVED_REJECTED
}
