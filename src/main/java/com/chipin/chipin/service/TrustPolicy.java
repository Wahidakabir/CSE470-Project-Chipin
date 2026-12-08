package com.chipin.chipin.service;

import com.chipin.chipin.model.TrustLevel;

/**
 * The trust rules in one place: score range, starting score, clamping and level thresholds.
 * Pure Java, so it is easy to test. No other class copies these numbers.
 */
public final class TrustPolicy {

    public static final int MIN_SCORE = 0;
    public static final int MAX_SCORE = 100;
    // Every new member starts here. 50 is Trusted under the default thresholds.
    public static final int START_SCORE = 50;

    private final int trustedMin;
    private final int highTrustMin;

    public TrustPolicy(int trustedMin, int highTrustMin) {
        if (trustedMin <= MIN_SCORE || highTrustMin <= trustedMin || highTrustMin > MAX_SCORE) {
            throw new IllegalArgumentException("Thresholds must satisfy 0 < trusted < high-trust <= 100.");
        }
        this.trustedMin = trustedMin;
        this.highTrustMin = highTrustMin;
    }

    // The score shown to people is always kept between 0 and 100.
    public int clamp(int rawTotal) {
        return Math.max(MIN_SCORE, Math.min(MAX_SCORE, rawTotal));
    }

    public TrustLevel levelFor(int score) {
        int s = clamp(score);
        if (s >= highTrustMin) {
            return TrustLevel.HIGH_TRUST;
        }
        if (s >= trustedMin) {
            return TrustLevel.TRUSTED;
        }
        return TrustLevel.NEW;
    }

    public int trustedMin() { return trustedMin; }
    public int highTrustMin() { return highTrustMin; }
}