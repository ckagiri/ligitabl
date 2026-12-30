package com.ligitabl.app.usecase.prediction.getuserprediction;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.ligitabl.app.usecase.prediction.shared.EditMode;
import com.ligitabl.app.usecase.prediction.shared.RankingSource;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.SwapChange;

import lombok.Builder;

@Builder
public record UserPredictionViewData(
        List<TeamRank> rankings,
        RankingSource source,
        EditMode editMode,
        boolean canRearrange, // Teams can be moved on the page, whether or not that can be submitted now
        Duration cooldownRemaining, // Null unless the cooldown is what stops a swap
        boolean nextSwapFree, // Has used the setup or joined before it existed, and never swapped
        Map<String, List<Match>> matches,
        Map<String, Integer> standingsMap,
        Map<String, Integer> pointsMap,
        Map<String, Integer> goalDifferenceMap,
        int currentRound,
        int lastRound,
        int viewingRound,
        Integer rankingsRound,
        Integer joinedAtRound, // Main-contest Entry.joinedAtRound — stable join marker for round navigation
        boolean seasonCompleted,
        String roundState,
        RoundResult roundResult, // Present for historical views with scored results
        List<SwapChange> roundSwapHistory, // Swaps made in the viewed round; null for guests/other users
        Integer seasonBestScore, // Best single-GW score in the season up to viewingRound
        Integer sprintBestScore, // Best single-GW score in viewingRound's sprint up to viewingRound
        String sprintLabel, // e.g. "Sprint 5"
        boolean isGuest, // Set from UserContext.isGuest() — not derivable from editMode alone
        boolean setupWaiting, // The one-time setup is unused, but can't be saved until the next round opens
        LatestStandings latestStandings // A fresher table to start the setup from; null when there is none
        ) {

    public record LatestStandings(int round, List<TeamRank> rankings) {}

    public UserPredictionViewData {
        Objects.requireNonNull(rankings, "rankings are required");
        Objects.requireNonNull(source, "source is required");
        Objects.requireNonNull(editMode, "editMode is required");
        rankings = List.copyOf(rankings);
        matches = matches != null ? Map.copyOf(matches) : Map.of();
        standingsMap = standingsMap != null ? Map.copyOf(standingsMap) : Map.of();
        pointsMap = pointsMap != null ? Map.copyOf(pointsMap) : Map.of();
        goalDifferenceMap = goalDifferenceMap != null ? Map.copyOf(goalDifferenceMap) : Map.of();
        roundSwapHistory = roundSwapHistory != null ? List.copyOf(roundSwapHistory) : null;
        // seasonBestScore, sprintBestScore, sprintLabel are nullable — no defensive copy needed
    }

    /**
     * Check if this view has historical round result data.
     */
    public boolean hasRoundResult() {
        return roundResult != null;
    }

    public boolean isCurrentRound() {
        return viewingRound == currentRound;
    }
}
