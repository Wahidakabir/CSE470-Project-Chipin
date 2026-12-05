package com.chipin.chipin.dto;

import java.util.List;

// A titled group of dashboard cards.
public class FeatureSection {

    private final String title;
    private final String subtitle;
    private final List<FeatureLink> features;

    public FeatureSection(String title, String subtitle, List<FeatureLink> features) {
        this.title = title;
        this.subtitle = subtitle;
        this.features = features;
    }

    public String getTitle() { return title; }
    public String getSubtitle() { return subtitle; }
    public List<FeatureLink> getFeatures() { return features; }
}
