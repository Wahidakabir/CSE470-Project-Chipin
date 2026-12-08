
package com.chipin.chipin.dto;

import java.util.List;

// Everything the Trust page shows for one member. The page only reads these values.
public class TrustView {

    private final String userId;
    private final int score;
    private final String levelName;
    private final String levelKey;
    private final String nextLevelText;
    private final boolean ledgerIntact;
    private final List<EventRow> events;

    public TrustView(String userId, int score, String levelName, String levelKey, String nextLevelText,
                     boolean ledgerIntact, List<EventRow> events) {
        this.userId = userId;
        this.score = score;
        this.levelName = levelName;
        this.levelKey = levelKey;
        this.nextLevelText = nextLevelText;
        this.ledgerIntact = ledgerIntact;
        this.events = events;
    }

    public String getUserId() { return userId; }
    public int getScore() { return score; }
    public String getLevelName() { return levelName; }
    public String getLevelKey() { return levelKey; }
    public String getNextLevelText() { return nextLevelText; }
    public boolean isLedgerIntact() { return ledgerIntact; }
    public List<EventRow> getEvents() { return events; }

    // One event in the history, newest first.
    public static class EventRow {
        private final String whenText;
        private final String typeText;
        private final String pointsText;
        private final boolean positive;
        private final boolean negative;
        private final String reason;
        private final String sourceText;
        private final int scoreAfter;

        public EventRow(String whenText, String typeText, String pointsText, boolean positive,
                        boolean negative, String reason, String sourceText, int scoreAfter) {
            this.whenText = whenText;
            this.typeText = typeText;
            this.pointsText = pointsText;
            this.positive = positive;
            this.negative = negative;
            this.reason = reason;
            this.sourceText = sourceText;
            this.scoreAfter = scoreAfter;
        }

        public String getWhenText() { return whenText; }
        public String getTypeText() { return typeText; }
        public String getPointsText() { return pointsText; }
        public boolean isPositive() { return positive; }
        public boolean isNegative() { return negative; }
        public String getReason() { return reason; }
        public String getSourceText() { return sourceText; }
        public int getScoreAfter() { return scoreAfter; }
    }
}