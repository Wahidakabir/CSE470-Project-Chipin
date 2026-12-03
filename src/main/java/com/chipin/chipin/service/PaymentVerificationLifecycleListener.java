package com.chipin.chipin.service;

import com.chipin.chipin.model.PaymentVerification;

/**
 * Callback hook notified within PaymentVerificationService's active database transaction
 * whenever a verification claim transitions state (confirmed, rejected, or disputed).
 */
public interface PaymentVerificationLifecycleListener {

    default void onVerificationConfirmed(PaymentVerification verification) {}

    default void onVerificationRejected(PaymentVerification verification) {}

    default void onVerificationDisputed(PaymentVerification verification) {}
}
