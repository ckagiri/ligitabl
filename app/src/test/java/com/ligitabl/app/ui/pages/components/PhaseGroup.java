package com.ligitabl.app.ui.pages.components;

/** The leaderboard's top-level tabs. */
public enum PhaseGroup {
    FULL_SEASON("group-full-season"),
    HALVES("group-halves"),
    QUARTERS("group-quarters"),
    SPRINTS("group-sprints");

    private final String testId;

    PhaseGroup(String testId) {
        this.testId = testId;
    }

    String testId() {
        return testId;
    }
}
