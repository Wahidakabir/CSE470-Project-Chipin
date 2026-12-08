package com.chipin.chipin.model;

import java.util.Locale;

// The three trust levels. The score ranges for each level are set in TrustPolicy.
public enum TrustLevel {

    NEW("New"),
    TRUSTED("Trusted"),
    HIGH_TRUST("High-trust");

    private final String displayName;

    TrustLevel(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() { return displayName; }

    // Lower-case key used for CSS classes, for example "high_trust".
    public String getKey() { return name().toLowerCase(Locale.ROOT); }
}