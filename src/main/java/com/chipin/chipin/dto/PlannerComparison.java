package com.chipin.chipin.dto;

// Two results of the same type, plus a one-line verdict.
public class PlannerComparison {
    private final PlannerResult first;
    private final PlannerResult second;
    private final String verdict;

    public PlannerComparison(PlannerResult first, PlannerResult second, String verdict) {
        this.first = first;
        this.second = second;
        this.verdict = verdict;
    }

    public PlannerResult getFirst() { return first; }
    public PlannerResult getSecond() { return second; }
    public String getVerdict() { return verdict; }
}