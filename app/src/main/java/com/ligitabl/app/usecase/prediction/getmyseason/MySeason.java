package com.ligitabl.app.usecase.prediction.getmyseason;

import java.util.List;

/**
 * A player's scored gameweeks in the active season, oldest first, and what they add up to.
 *
 * @param gameweeks the ones in the chosen range
 * @param compared the ones behind the averages: those shown, and for a single sprint the sprint before it
 * @param points the scores, with an average for each side of the split; null when nothing is scored yet
 * @param bands null when nothing is scored yet
 * @param teams every team, the one costing the most points first
 */
public record MySeason(
        int maxScore,
        SeasonRange range,
        List<Gameweek> gameweeks,
        List<Gameweek> compared,
        GameweekSplit split,
        Trend points,
        Bands bands,
        List<TeamMisses> teams) {

    private static final int LISTED_TEAMS = 5;

    public MySeason {
        gameweeks = List.copyOf(gameweeks);
        compared = List.copyOf(compared);
        teams = List.copyOf(teams);
    }

    static MySeason empty(int maxScore) {
        return new MySeason(
                maxScore,
                SeasonRange.of(List.of(), null, null),
                List.of(),
                List.of(),
                new GameweekSplit(0, 0, 0),
                null,
                null,
                List.of());
    }

    public boolean isEmpty() {
        return gameweeks.isEmpty();
    }

    /** The biggest miss on any team in one gameweek, so every team can be drawn to one scale. */
    public int biggestMiss() {
        return teams.stream().mapToInt(team -> team.misses().highest()).max().orElse(0);
    }

    public List<TeamMisses> costliestTeams() {
        return teams.subList(0, listed());
    }

    public List<TeamMisses> bestKnownTeams() {
        return teams.reversed().subList(0, listed());
    }

    /** At most half, so no team is in both lists. */
    private int listed() {
        return Math.min(LISTED_TEAMS, teams.size() / 2);
    }
}
