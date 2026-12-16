package com.chipin.chipin.model;

// Every kind of event that can move a member's trust score (Feature 17).
// defaultPoints is the value from the spec. REVERSAL takes its points from the event it undoes.
public enum TrustEventType {

    ON_TIME_REPAYMENT(5, "On-time repayment"),
    LATE_REPAYMENT(-5, "Late repayment"),
    INSTALLMENT_COMPLETED(5, "Installment plan completed"),
    INSTALLMENT_DEFAULTED(-15, "Installment defaulted"),
    DISPUTE_LOST(-15, "Payment dispute lost"),
    ANOMALY_CONFIRMED(-10, "Confirmed anomaly flag"),
    WEEKLY_TREE_WINNER(5, "Weekly tree-planting winner"),
    REVERSAL(0, "Reversal of an earlier event");

    private final int defaultPoints;
    private final String label;

    TrustEventType(int defaultPoints, String label) {
        this.defaultPoints = defaultPoints;
        this.label = label;
    }

    public int getDefaultPoints() { return defaultPoints; }
    public String getLabel() { return label; }
}