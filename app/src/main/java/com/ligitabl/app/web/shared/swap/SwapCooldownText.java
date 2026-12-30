package com.ligitabl.app.web.shared.swap;

import java.time.Duration;

public final class SwapCooldownText {

    private SwapCooldownText() {}

    /** Whole hours from two hours up, then hours and minutes. Never less than a minute. */
    public static String remainingTime(Duration remaining) {
        long minutes = remaining.toMinutes();
        long hours = minutes / 60;

        if (hours >= 2) {
            return hours + "h";
        } else if (hours == 1) {
            long mins = minutes - 60;
            return mins > 0 ? "1h " + mins + "m" : "1h";
        } else {
            return minutes <= 1 ? "1m" : minutes + "m";
        }
    }
}
