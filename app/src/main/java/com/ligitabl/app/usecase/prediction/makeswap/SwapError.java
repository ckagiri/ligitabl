package com.ligitabl.app.usecase.prediction.makeswap;

import java.time.Instant;
import java.util.UUID;

public sealed interface SwapError {
    record NoPredictionFound(UUID userId, UUID seasonId) implements SwapError {}

    record RoundNotFound(int roundPosition, UUID seasonId) implements SwapError {}

    record RoundNotOpen(String roundStatus) implements SwapError {}

    record CooldownActive(Instant nextSwapAt, double hoursRemaining) implements SwapError {}

    record MissingTeamCode() implements SwapError {}

    record SameTeam() implements SwapError {}

    record InvalidTeamCode(String code) implements SwapError {}

    record TeamsNotFound(String teamACode, String teamBCode) implements SwapError {}

    record SeasonCompleted() implements SwapError {}

    record SeasonNotFound(UUID seasonId) implements SwapError {}

    record SeasonNotInPlay(UUID seasonId) implements SwapError {}

    record PreSeasonOver() implements SwapError {}

    record SeasonInSetupMode() implements SwapError {}

    record UseOpeningWindowFirst(int round) implements SwapError {}

    record OpeningAlreadyUsed(int round) implements SwapError {}

    record UseSetupFirst() implements SwapError {}

    record BatchSizeInvalid(int size) implements SwapError {}
}
