package com.ligitabl.app.usecase.prediction.getmyseason;

import java.util.List;

import com.ligitabl.model.domain.league.RoundSpan;

/**
 * The gameweeks a player chose to see, always whole sprints, and how they split into two averages.
 * Recent is the last sprint in view and earlier is the rest of the range. A single sprint has no
 * rest, so it is set against the sprint before it, which counts in the average but isn't shown.
 *
 * @param sprints the sprints to choose from: those with a scored gameweek, in order
 * @param first first sprint in view; null when there are no sprints
 * @param last last sprint in view; null when there are no sprints
 */
public record SeasonRange(List<RoundSpan> sprints, RoundSpan first, RoundSpan last) {

    private static final int OPENING_SPRINTS = 2;

    public SeasonRange {
        sprints = List.copyOf(sprints);
    }

    /**
     * Widens to whole sprints. Shows the last two sprints when asked for nothing, or for gameweeks
     * with nothing scored.
     */
    static SeasonRange of(List<RoundSpan> sprints, Integer from, Integer to) {
        if (sprints.isEmpty()) {
            return new SeasonRange(sprints, null, null);
        }
        if (from == null && to == null) {
            return opening(sprints);
        }
        RoundSpan first = sprints.stream()
                .filter(sprint -> from == null || sprint.getTo() >= from)
                .findFirst()
                .orElse(null);
        RoundSpan last = sprints.reversed().stream()
                .filter(sprint -> to == null || sprint.getFrom() <= to)
                .findFirst()
                .orElse(null);
        if (first == null || last == null || first.getFrom() > last.getFrom()) {
            return opening(sprints);
        }
        return new SeasonRange(sprints, first, last);
    }

    private static SeasonRange opening(List<RoundSpan> sprints) {
        return new SeasonRange(sprints, sprints.get(Math.max(0, sprints.size() - OPENING_SPRINTS)), sprints.getLast());
    }

    /** With a single sprint, that sprint and the season are the same. */
    public boolean hasChoice() {
        return sprints.size() > 1;
    }

    public boolean isSeason() {
        return sprints.isEmpty() || (first.equals(sprints.getFirst()) && last.equals(sprints.getLast()));
    }

    public boolean isOnly(RoundSpan sprint) {
        return !isSeason() && first.equals(sprint) && last.equals(sprint);
    }

    /** Whether a sprint is one of several in view, short of the whole season. */
    public boolean isOneOfSeveral(RoundSpan sprint) {
        return !isSeason()
                && !first.equals(last)
                && first.getFrom() <= sprint.getFrom()
                && sprint.getTo() <= last.getTo();
    }

    boolean shows(int round) {
        return isSeason() || (first.getFrom() <= round && round <= last.getTo());
    }

    /** Whether a gameweek counts in either average. */
    boolean compares(int round) {
        if (shows(round)) {
            return true;
        }
        int before = first.equals(last) ? sprints.indexOf(first) - 1 : -1;
        return before >= 0
                && sprints.get(before).getFrom() <= round
                && round <= sprints.get(before).getTo();
    }

    boolean isEarlier(int round) {
        return last != null && round < last.getFrom();
    }
}
