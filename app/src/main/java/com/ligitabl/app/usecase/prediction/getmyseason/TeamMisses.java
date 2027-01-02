package com.ligitabl.app.usecase.prediction.getmyseason;

import java.util.Comparator;
import java.util.List;

/**
 * How far off a player's pick for one team has been, gameweek by gameweek.
 *
 * @param misses places between the pick and the table, which is also the points it cost
 * @param pointsLost over the gameweeks shown
 * @param perfects gameweeks shown with the team in exactly the right place
 */
public record TeamMisses(String teamName, Trend misses, int pointsLost, long perfects) {

    /** Best-known team first. */
    static final Comparator<TeamMisses> BEST_FIRST = Comparator.comparingInt(TeamMisses::pointsLost)
            .thenComparing(Comparator.comparingLong(TeamMisses::perfects).reversed())
            .thenComparing(TeamMisses::teamName);

    static TeamMisses of(String teamName, Trend misses) {
        List<Integer> values = misses.values();
        return new TeamMisses(
                teamName,
                misses,
                values.stream().mapToInt(Integer::intValue).sum(),
                values.stream().filter(miss -> miss == 0).count());
    }
}
