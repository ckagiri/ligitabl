package com.ligitabl.app.usecase.prediction.getprediction;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.getprediction.GetPredictionResult.SwapStatus;
import com.ligitabl.app.usecase.prediction.shared.EditMode;
import com.ligitabl.app.usecase.prediction.shared.EditModeResolver;
import com.ligitabl.app.usecase.prediction.shared.EditState;
import com.ligitabl.app.usecase.prediction.shared.EditState.RegularSwapBlock;
import com.ligitabl.app.usecase.prediction.shared.RankingSource;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.Standings;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class GetPredictionUseCase {

    private final CompetitionDefaults competitionDefaults;
    private final SeasonRepo seasonRepo;
    private final RoundRepo roundRepo;
    private final RoundSupport roundSupport;
    private final SeasonPredictionRepo predictionRepo;
    private final StandingsRepo standingsRepo;
    private final PredictionRankEnricher rankEnricher;
    private final Clock clock;

    public Either<GetPredictionError, GetPredictionResult> execute(UUID userId) {
        return getCurrentSeason().flatMap(season -> {
            if (userId != null) {
                return getCurrentRound(season)
                        .flatMap(round -> resolvePredictionSnapshot(season, userId, round.getPosition())
                                .map(snapshot -> buildResult(season, round, snapshot)));
            }

            return getCurrentRound(season).flatMap(round -> resolveFallbackSnapshot(season, round.getPosition())
                    .map(snapshot -> buildResult(season, round, snapshot)));
        });
    }

    private Either<GetPredictionError, Season> getCurrentSeason() {
        return seasonRepo
                .findActiveSeason(competitionDefaults.defaultCompetitionSlug())
                .map(Either::<GetPredictionError, Season>right)
                .orElseGet(() -> Either.left(new GetPredictionError.NotFound()));
    }

    private GetPredictionResult buildResult(Season season, Round currentRound, PredictionSnapshot snapshot) {
        RoundStatus roundStatus = resolveRoundStatus(currentRound);
        Instant now = clock.instant();
        EditState edit = resolveEditState(season, snapshot.prediction(), currentRound, roundStatus, now);
        List<PredictionRankDto> enrichedRankings = rankEnricher.enrich(snapshot.rankings());

        return new GetPredictionResult(
                snapshot.predictionId(),
                season.getId(),
                snapshot.atRoundNumber(),
                currentRound.getPosition(),
                roundStatus.name(),
                season.isCompleted(),
                snapshot.source(),
                enrichedRankings,
                snapshot.swaps(),
                snapshot.lastSwapAt(),
                edit.mode(),
                toSwapStatus(edit, now));
    }

    private Either<GetPredictionError, Round> getCurrentRound(Season season) {
        UUID currentRoundId = season.getCurrentRoundId();
        if (currentRoundId == null) {
            return Either.left(new GetPredictionError.HasNoCurrentRound(season.getId()));
        }

        return roundRepo
                .findById(currentRoundId)
                .map(Either::<GetPredictionError, Round>right)
                .orElseGet(() -> Either.left(new GetPredictionError.CurrentRoundNotFound(currentRoundId)));
    }

    private RoundStatus resolveRoundStatus(Round currentRound) {
        if (currentRound.isFinalized()) {
            return RoundStatus.COMPLETED;
        }

        return roundSupport.resolveStatus(currentRound);
    }

    private EditState resolveEditState(
            Season season,
            SeasonPrediction prediction,
            Round currentRound,
            RoundStatus currentRoundStatus,
            Instant now) {
        int current = currentRound.getPosition();
        if (prediction == null) {
            return EditModeResolver.resolveUnregistered(season, current, currentRoundStatus, now);
        }
        return EditModeResolver.resolve(
                season,
                prediction,
                current,
                position -> position == current
                        ? currentRoundStatus
                        : roundRepo
                                .findBySeasonIdAndPosition(season.getId(), position)
                                .map(this::resolveRoundStatus)
                                .orElse(RoundStatus.UNKNOWN),
                now);
    }

    /** Answers for {@code /swap}, the only swap REST exposes. The other modes are in the edit mode. */
    private static SwapStatus toSwapStatus(EditState edit, Instant now) {
        if (edit.mode() == EditMode.REGULAR) {
            return SwapStatus.allowed();
        }
        return edit.regularSwapBlock() == RegularSwapBlock.COOLDOWN_ACTIVE
                ? SwapStatus.cooldown(
                        edit.nextSwapAt(),
                        Duration.between(now, edit.nextSwapAt()).toMinutes() / 60.0)
                : SwapStatus.blocked(edit.regularSwapBlock().name());
    }

    private Either<GetPredictionError, PredictionSnapshot> resolvePredictionSnapshot(
            Season season, UUID userId, int currentRoundNumber) {
        return predictionRepo
                .findByUserAndSeason(userId, season.getId())
                .map(prediction -> Either.<GetPredictionError, PredictionSnapshot>right(new PredictionSnapshot(
                        prediction.getId(),
                        prediction.getAtRoundNumber(),
                        RankingSource.USER_PREDICTION,
                        prediction.getCurrentRankings(),
                        prediction.getSwaps(),
                        prediction.getLastSwapAt(),
                        prediction)))
                .orElseGet(() -> resolveFallbackSnapshot(season, currentRoundNumber));
    }

    private Either<GetPredictionError, PredictionSnapshot> resolveFallbackSnapshot(
            Season season, int currentRoundNumber) {
        var standings = standingsRepo.findBySeasonAndRoundPosition(season.getId(), currentRoundNumber);
        if (standings.isPresent()
                && standings.get().getRankings() != null
                && !standings.get().getRankings().isEmpty()) {
            return Either.right(new PredictionSnapshot(
                    null,
                    null,
                    RankingSource.CURRENT_ROUND_STANDINGS,
                    toTeamRanks(standings.get()),
                    List.of(),
                    null,
                    null));
        }

        List<TeamRank> baseline = season.getInitialRankings();
        if (baseline == null || baseline.isEmpty()) {
            return Either.left(new GetPredictionError.BaselineRankingsMissing(season.getId()));
        }

        return Either.right(
                new PredictionSnapshot(null, null, RankingSource.SEASON_BASELINE, baseline, List.of(), null, null));
    }

    private List<TeamRank> toTeamRanks(Standings standings) {
        return standings.getRankings().stream()
                .map(StandingsTeamRank::getRanking)
                .toList();
    }

    private record PredictionSnapshot(
            UUID predictionId,
            Integer atRoundNumber,
            RankingSource source,
            List<TeamRank> rankings,
            List<com.ligitabl.model.domain.prediction.RoundSwap> swaps,
            Instant lastSwapAt,
            SeasonPrediction prediction) {}
}
