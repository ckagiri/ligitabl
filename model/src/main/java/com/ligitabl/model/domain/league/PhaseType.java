package com.ligitabl.model.domain.league;

public enum PhaseType {
    FULL_SEASON,
    /** Worked out from the quarters by {@link PhaseRules#halvesOf}, never stored with a competition's phases. */
    HALF,
    QUARTER,
    SPRINT
}
