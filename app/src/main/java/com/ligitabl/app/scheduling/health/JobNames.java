package com.ligitabl.app.scheduling.health;

/**
 * Names of the background jobs monitored by {@link JobHeartbeat}. Constants rather than an enum so
 * the registry key stays a tolerant {@code String} while call sites stay typo-proof.
 *
 * <p>Which jobs are monitored and which deliberately are not: {@code docs/background-jobs.md}.
 * Adding a {@code @Scheduled} method without deciding fails {@code ScheduledJobRegistryTest}.
 */
public final class JobNames {

    /** A self-rescheduling chain: it can stop without ever failing. */
    public static final String MATCH_SYNC = "matchSync";

    public static final String OUTBOX_RELAY = "outboxRelay";

    public static final String SEASON_ACTIVATION = "seasonActivation";

    public static final String SEASON_IN_PLAY = "seasonInPlay";

    public static final String MATCHDAY_ADVANCEMENT = "matchdayAdvancement";

    public static final String JOIN_REMINDER = "joinReminder";

    private JobNames() {}
}
