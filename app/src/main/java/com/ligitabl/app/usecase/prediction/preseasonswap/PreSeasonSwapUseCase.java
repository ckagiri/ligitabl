package com.ligitabl.app.usecase.prediction.preseasonswap;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.makeswap.SwapError;
import com.ligitabl.app.usecase.prediction.shared.SwapHelper;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.domain.prediction.TeamSwap;
import com.ligitabl.model.repo.SeasonPredictionRepo;

import lombok.RequiredArgsConstructor;

/**
 * One swap before the season starts, for a player who has saved their setup. It doesn't look at the
 * rounds, which may not be configured yet.
 */
@Component
@RequiredArgsConstructor
public class PreSeasonSwapUseCase {

    /** {@code validateEligibility} names the round in some errors; none of them can arise here. */
    private static final int NO_ROUND = 0;

    private final SeasonPredictionRepo predictionRepo;
    private final Clock clock;
    private final SwapHelper swapHelper;

    private record Ctx(Season season, SeasonPrediction prediction) {}

    public Either<SwapError, SeasonPrediction> execute(UUID userId, SwapCommand command) {
        Instant now = clock.instant();
        return swapHelper
                .getPreSeason()
                .flatMap(season ->
                        swapHelper.getPrediction(userId, season.getId()).map(p -> new Ctx(season, p)))
                .flatMap(ctx -> swapHelper
                        .validateEligibility(ctx.prediction().preSeasonSwapEligibility(now), NO_ROUND, now)
                        .map(__ -> ctx))
                .flatMap(ctx -> swapHelper
                        .validateTeams(command, ctx.season(), ctx.prediction())
                        .map(teams -> performSwap(ctx.prediction(), teams, now)));
    }

    private SeasonPrediction performSwap(SeasonPrediction prediction, TeamSwap teams, Instant now) {
        prediction.swapInPreSeason(teams, now);
        return predictionRepo.save(prediction);
    }
}
