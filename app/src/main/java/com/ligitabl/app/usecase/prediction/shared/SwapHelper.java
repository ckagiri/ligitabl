package com.ligitabl.app.usecase.prediction.shared;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.makeswap.SwapError;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.domain.prediction.SwapChange;
import com.ligitabl.model.domain.prediction.SwapEligibility;
import com.ligitabl.model.domain.prediction.TeamSwap;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class SwapHelper {

    private final CompetitionDefaults competitionDefaults;
    private final SeasonRepo seasonRepo;
    private final RoundRepo roundRepo;
    private final SeasonPredictionRepo predictionRepo;
    private final RoundSupport roundSupport;
    private final Clock clock;

    /** The active season, while it is in play. */
    public Either<SwapError, Season> getActiveSeason() {
        return findActiveSeason()
                .flatMap(season -> season.isInPlay(clock.instant())
                        ? rejectSetupMode(season)
                        : reject(season, "is not in play", new SwapError.SeasonNotInPlay(season.getId())));
    }

    /** The active season, while it is in pre-season. */
    public Either<SwapError, Season> getPreSeason() {
        Instant now = clock.instant();
        return findActiveSeason().flatMap(season -> {
            if (season.isPreSeason(now)) {
                return rejectSetupMode(season);
            }
            return reject(
                    season,
                    "is not in pre-season",
                    season.isInPlay(now)
                            ? new SwapError.PreSeasonOver()
                            : new SwapError.SeasonNotInPlay(season.getId()));
        });
    }

    private Either<SwapError, Season> findActiveSeason() {
        return seasonRepo
                .findActiveSeason(competitionDefaults.defaultCompetitionSlug())
                .map(Either::<SwapError, Season>right)
                .orElseGet(() -> {
                    log.warn("No active season found for competition {}", competitionDefaults.defaultCompetitionSlug());
                    return Either.left(new SwapError.SeasonNotFound(null));
                })
                .flatMap(season -> season.isCompleted()
                        ? reject(season, "is completed", new SwapError.SeasonCompleted())
                        : Either.right(season));
    }

    private Either<SwapError, Season> rejectSetupMode(Season season) {
        return season.isInSetupMode()
                ? reject(season, "is in setup mode", new SwapError.SeasonInSetupMode())
                : Either.right(season);
    }

    private static Either<SwapError, Season> reject(Season season, String why, SwapError error) {
        log.info("Season {} {}, rejecting swap", season.getId(), why);
        return Either.left(error);
    }

    public Either<SwapError, Round> getCurrentRound(Season season) {
        return roundRepo
                .findById(season.getCurrentRoundId())
                .map(Either::<SwapError, Round>right)
                .orElseGet(() -> Either.left(new SwapError.RoundNotOpen(RoundStatus.UNKNOWN.name())))
                .flatMap(round -> isLastRoundClosed(round, season)
                        ? Either.left(new SwapError.RoundNotOpen(
                                resolveClosedStatus(round).name()))
                        : Either.right(round));
    }

    private boolean isLastRoundClosed(Round round, Season season) {
        return round.getPosition() == season.getMaxRounds() && (round.isFinalized() || round.isAdvanced());
    }

    private RoundStatus resolveClosedStatus(Round round) {
        return round.isAdvanced() ? RoundStatus.ADVANCED : RoundStatus.FINALIZED;
    }

    public Either<SwapError, SeasonPrediction> getPrediction(UUID userId, UUID seasonId) {
        return predictionRepo
                .findByUserAndSeason(userId, seasonId)
                .map(Either::<SwapError, SeasonPrediction>right)
                .orElseGet(() -> Either.left(new SwapError.NoPredictionFound(userId, seasonId)));
    }

    /** COMPLETED once finalized, whatever its matches say. */
    public RoundStatus roundStatus(Round round) {
        return round.isFinalized() ? RoundStatus.COMPLETED : roundSupport.resolveStatus(round);
    }

    public Either<SwapError, Void> validateEligibility(SwapEligibility eligibility, int round, Instant now) {
        return switch (eligibility) {
            case SwapEligibility.Allowed allowed -> Either.right(null);
            case SwapEligibility.RoundNotOpen notOpen -> Either.left(
                    new SwapError.RoundNotOpen(notOpen.status().name()));
            case SwapEligibility.UseSetupFirst s -> Either.left(new SwapError.UseSetupFirst());
            case SwapEligibility.UseOpeningWindowFirst u -> Either.left(new SwapError.UseOpeningWindowFirst(round));
            case SwapEligibility.OpeningAlreadyUsed o -> Either.left(new SwapError.OpeningAlreadyUsed(round));
            case SwapEligibility.CooldownActive cooldown -> Either.left(new SwapError.CooldownActive(
                    cooldown.nextSwapAt(),
                    Duration.between(now, cooldown.nextSwapAt()).toMinutes() / 60.0));
        };
    }

    public Set<String> resolveValidCodes(Season season, SeasonPrediction prediction) {
        List<TeamRank> rankings = season.getInitialRankings();
        if (rankings == null && prediction != null) {
            rankings = prediction.getCurrentRankings();
        }
        return rankings == null
                ? Set.of()
                : rankings.stream().map(TeamRank::getCode).collect(Collectors.toSet());
    }

    /** Checks the codes are two different teams in the season and the prediction. Swaps only permute positions, so a batch can check every pair up front. */
    public Either<SwapError, TeamSwap> validateTeams(SwapCommand command, Season season, SeasonPrediction prediction) {
        if (isMissing(command.teamACode()) || isMissing(command.teamBCode())) {
            return Either.left(new SwapError.MissingTeamCode());
        }
        String teamACode = command.teamACode().toUpperCase();
        String teamBCode = command.teamBCode().toUpperCase();
        if (teamACode.equals(teamBCode)) return Either.left(new SwapError.SameTeam());
        var validCodes = resolveValidCodes(season, prediction);
        if (!validCodes.contains(teamACode)) return Either.left(new SwapError.InvalidTeamCode(teamACode));
        if (!validCodes.contains(teamBCode)) return Either.left(new SwapError.InvalidTeamCode(teamBCode));
        var predictionCodes =
                prediction.getCurrentRankings().stream().map(TeamRank::getCode).collect(Collectors.toSet());
        if (!predictionCodes.contains(teamACode) || !predictionCodes.contains(teamBCode)) {
            return Either.left(new SwapError.TeamsNotFound(teamACode, teamBCode));
        }
        return Either.right(new TeamSwap(teamACode, teamBCode));
    }

    public static boolean isMissing(String code) {
        return code == null || code.isBlank();
    }

    public SwapChange applySwap(List<TeamRank> rankings, TeamRank teamA, TeamRank teamB, Instant now) {
        return SwapChange.exchange(rankings, teamA, teamB, now);
    }
}
