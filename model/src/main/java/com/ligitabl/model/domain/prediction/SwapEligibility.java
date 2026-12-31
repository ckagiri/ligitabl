package com.ligitabl.model.domain.prediction;

import java.time.Instant;

import com.ligitabl.model.domain.league.RoundStatus;

/**
 * Whether a prediction may change right now. {@link SeasonPrediction#swapEligibility} answers for a
 * single swap in a round, {@link SeasonPrediction#openingSwapEligibility} for the opening window and
 * {@link SeasonPrediction#preSeasonSwapEligibility} for a swap before the first round.
 */
public sealed interface SwapEligibility {

    sealed interface Allowed extends SwapEligibility {}

    sealed interface Blocked extends SwapEligibility {}

    record FirstSwapFree() implements Allowed {}

    record CooldownElapsed() implements Allowed {}

    record OpeningWindowOpen() implements Allowed {}

    record RoundNotOpen(RoundStatus status) implements Blocked {}

    record UseSetupFirst() implements Blocked {}

    record UseOpeningWindowFirst() implements Blocked {}

    record OpeningAlreadyUsed() implements Blocked {}

    record CooldownActive(Instant nextSwapAt) implements Blocked {}

    default boolean allowed() {
        return this instanceof Allowed;
    }
}
