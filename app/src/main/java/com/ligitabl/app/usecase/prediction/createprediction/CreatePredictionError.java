package com.ligitabl.app.usecase.prediction.createprediction;

import java.util.UUID;

public sealed interface CreatePredictionError {
    record SeasonNotFound() implements CreatePredictionError {}

    record Completed() implements CreatePredictionError {}

    record SeasonInSetupMode() implements CreatePredictionError {}

    /** Neither pre-season nor in play. */
    record SeasonNotOpen() implements CreatePredictionError {}

    /** The one-time setup is already used. */
    record AlreadyJoined(UUID existingPredictionId) implements CreatePredictionError {}

    record MissingTeamCode() implements CreatePredictionError {}

    record SameTeam() implements CreatePredictionError {}

    record InvalidTeamCode(String code) implements CreatePredictionError {}

    /** The last round has locked, so there is none left to play. */
    record Ended(int currentRound, int maxRounds) implements CreatePredictionError {}

    record CurrentRoundNotFound(UUID seasonId) implements CreatePredictionError {}

    record MainContestNotFound() implements CreatePredictionError {}
}
