package com.ligitabl.app.web.admin;

/**
 * How much a user has played, for the admin users page.
 *
 * @param currentSeasonActed whether they changed their table this season. Some changes record no
 *     swap, so {@code currentSeasonSwaps} alone would miss them.
 */
public record EngagementInfo(
        int totalPredictions,
        boolean hasCurrentSeasonPrediction,
        int totalSwaps,
        int currentSeasonSwaps,
        boolean currentSeasonActed) {

    public int pastSeasonPredictions() {
        return totalPredictions - (hasCurrentSeasonPrediction ? 1 : 0);
    }

    public boolean activeThisSeason() {
        return currentSeasonSwaps > 0 || currentSeasonActed;
    }

    /** Matches the check in {@code DeleteUserUseCase}: change both together. */
    public boolean eligibleForDelete() {
        return pastSeasonPredictions() == 0 && !activeThisSeason();
    }

    /**
     * 🚩 = never played: no past season, and nothing done in this one. Having a prediction isn't
     * enough, since the app also creates them. 👀 = played before but idle this season.
     */
    public String indicator() {
        if (activeThisSeason()) {
            return "";
        }
        return pastSeasonPredictions() == 0 ? "🚩" : "👀";
    }
}
