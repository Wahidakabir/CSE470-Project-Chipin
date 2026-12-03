package com.chipin.chipin.model;

/**
 * Lifecycle states for an Installment Repayment Plan (Feature 13).
 */
public enum InstallmentPlanStatus {
    /**
     * Debtor requested an installment plan; awaiting creditor approval or rejection.
     */
    PENDING_APPROVAL,

    /**
     * Creditor approved the plan and the repayment schedule has been generated.
     */
    ACTIVE,

    /**
     * Creditor rejected the proposed installment plan; no schedule is active.
     */
    REJECTED,

    /**
     * Authoritative outstanding debt in the ledger has reached zero.
     */
    COMPLETED,

    /**
     * Plan was cancelled before completion.
     */
    CANCELLED
}
