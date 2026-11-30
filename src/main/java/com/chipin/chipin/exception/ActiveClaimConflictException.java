package com.chipin.chipin.exception;

/**
 * Exception thrown when an active payment verification claim or dispute already exists
 * for a specific debtor/creditor pair in a group.
 */
public class ActiveClaimConflictException extends RuntimeException {

    public ActiveClaimConflictException(String message) {
        super(message);
    }
}
