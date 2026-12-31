package com.ligitabl.app.usecase.shared.outbox;

public final class OutboxEventTypes {

    private OutboxEventTypes() {}

    public static final String ROUND_ADVANCED = "ROUND_ADVANCED";

    /** One user's round-results email, ready to render and send. */
    public static final String ROUND_RESULTS = "ROUND_RESULTS";

    /** One user's join-reminder email, ready to render and send. */
    public static final String JOIN_REMINDER = "JOIN_REMINDER";

    /** The season has opened for play; welcome everyone who registered in pre-season. */
    public static final String SEASON_IN_PLAY = "SEASON_IN_PLAY";

    /** One user's season-welcome email, ready to render and send. */
    public static final String SEASON_WELCOME = "SEASON_WELCOME";

    /** An admin has marked the season completed; the full-season standings are now final. */
    public static final String SEASON_COMPLETED = "SEASON_COMPLETED";

    /**
     * One user's segment-success email — the sprint and/or quarter they just finished in
     * the top 3.
     */
    public static final String SEGMENT_RESULTS = "SEGMENT_RESULTS";
}
