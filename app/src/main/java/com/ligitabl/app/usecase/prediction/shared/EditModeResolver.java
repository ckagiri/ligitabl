package com.ligitabl.app.usecase.prediction.shared;

import java.time.Instant;
import java.util.Optional;
import java.util.function.IntFunction;

import com.ligitabl.app.usecase.prediction.shared.EditState.RegularSwapBlock;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.domain.prediction.SwapEligibility;

/**
 * What a signed-in player can submit in the current round, for the page and REST. It gives the same
 * answer as the use cases that take the submission; {@code SwapEligibilityConsistencyTest} checks
 * that.
 */
public final class EditModeResolver {

    private EditModeResolver() {}

    /** {@code statusOf} is asked only about the round the player plays next: the current one or the one after. */
    public static EditState resolve(
            Season season,
            SeasonPrediction prediction,
            int currentRound,
            IntFunction<RoundStatus> statusOf,
            Instant now) {
        Optional<RegularSwapBlock> seasonBlock = seasonBlock(season, now);
        if (seasonBlock.isPresent()) {
            return EditState.of(EditMode.NONE, seasonBlock.get());
        }
        if (prediction.isSetupAvailable()) {
            return resolveSetup(season, prediction, currentRound, statusOf, now);
        }
        if (season.isPreSeason(now)) {
            return resolvePreSeasonSwap(prediction, now);
        }
        return resolveSwaps(prediction, currentRound, statusOf, now);
    }

    /** For a player without a table. Saving the setup registers them first, in the next round if this one has locked. */
    public static EditState resolveUnregistered(
            Season season, int currentRound, RoundStatus currentRoundStatus, Instant now) {
        boolean tooLate =
                season.isInPlay(now) && currentRound == season.getMaxRounds() && currentRoundStatus != RoundStatus.OPEN;
        boolean canSetUp = seasonBlock(season, now).isEmpty() && !tooLate;
        return EditState.of(canSetUp ? EditMode.SETUP : EditMode.NONE, RegularSwapBlock.NO_PREDICTION);
    }

    /** Empty in pre-season as well as in play: the table can be changed in both. */
    private static Optional<RegularSwapBlock> seasonBlock(Season season, Instant now) {
        if (season.isCompleted()) {
            return Optional.of(RegularSwapBlock.SEASON_COMPLETED);
        }
        if (!season.isPreSeason(now) && !season.isInPlay(now)) {
            return Optional.of(RegularSwapBlock.SEASON_NOT_IN_PLAY);
        }
        return season.isInSetupMode() ? Optional.of(RegularSwapBlock.SEASON_IN_SETUP_MODE) : Optional.empty();
    }

    /**
     * It can be saved whatever the round's state, for the next round if this one has locked. The last
     * round has none after it. Pre-season has no round to look at.
     */
    private static EditState resolveSetup(
            Season season,
            SeasonPrediction prediction,
            int currentRound,
            IntFunction<RoundStatus> statusOf,
            Instant now) {
        if (season.isPreSeason(now)) {
            return EditState.of(EditMode.SETUP, RegularSwapBlock.USE_SETUP_FIRST);
        }
        RoundStatus currentStatus = statusOf.apply(currentRound);
        boolean tooLate = prediction.setupRound(currentRound, currentStatus) > season.getMaxRounds();
        boolean playingLockedRound =
                currentStatus != RoundStatus.OPEN && prediction.swapTargetRound(currentRound) == currentRound;
        return EditState.of(
                tooLate ? EditMode.NONE : EditMode.SETUP,
                playingLockedRound ? RegularSwapBlock.ROUND_NOT_OPEN : RegularSwapBlock.USE_SETUP_FIRST);
    }

    private static EditState resolvePreSeasonSwap(SeasonPrediction prediction, Instant now) {
        return switch (prediction.preSeasonSwapEligibility(now)) {
            case SwapEligibility.Allowed __ -> EditState.of(
                    EditMode.PRE_SEASON_SWAP, RegularSwapBlock.SEASON_NOT_IN_PLAY);
            case SwapEligibility.CooldownActive cooldown -> EditState.coolingDownInPreSeason(cooldown.nextSwapAt());
            case SwapEligibility.Blocked __ -> throw notASwapAnswer(prediction);
        };
    }

    private static EditState resolveSwaps(
            SeasonPrediction prediction, int currentRound, IntFunction<RoundStatus> statusOf, Instant now) {
        int target = prediction.swapTargetRound(currentRound);
        return switch (prediction.swapEligibility(target, statusOf.apply(target), now)) {
            case SwapEligibility.Allowed __ -> EditState.regular();
            case SwapEligibility.UseOpeningWindowFirst __ -> EditState.of(
                    EditMode.OPENING, RegularSwapBlock.USE_OPENING_WINDOW_FIRST);
            case SwapEligibility.CooldownActive cooldown -> EditState.coolingDown(cooldown.nextSwapAt());
            case SwapEligibility.RoundNotOpen __ -> EditState.of(EditMode.NONE, RegularSwapBlock.ROUND_NOT_OPEN);
            case SwapEligibility.UseSetupFirst __ -> throw notASwapAnswer(prediction);
            case SwapEligibility.OpeningAlreadyUsed __ -> throw notASwapAnswer(prediction);
        };
    }

    private static IllegalStateException notASwapAnswer(SeasonPrediction prediction) {
        return new IllegalStateException("Unexpected swap eligibility for prediction " + prediction.getId());
    }
}
