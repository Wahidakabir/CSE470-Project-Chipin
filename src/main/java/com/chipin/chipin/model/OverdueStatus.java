package com.chipin.chipin.model;

/**
 * Overdue evaluation states for an active debt obligation (Feature 14).
 */
public enum OverdueStatus {
    UPCOMING,
    DUE_SOON,
    DUE_TODAY,
    OVERDUE,
    SETTLED
}
