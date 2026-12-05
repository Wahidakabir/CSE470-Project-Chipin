package com.chipin.chipin.dto;

// One card on the dashboard: where it goes and what it is, in plain words.
public class FeatureLink {

    private final String name;
    private final String description;
    private final String path;

    public FeatureLink(String name, String description, String path) {
        this.name = name;
        this.description = description;
        this.path = path;
    }

    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getPath() { return path; }
}
