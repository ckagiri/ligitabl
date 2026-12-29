package com.ligitabl.app.usecase.prediction.getuserprediction;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.UseCaseError;
import com.ligitabl.app.shared.errors.UseCaseErrors;
import com.ligitabl.app.usecase.prediction.shared.PredictionAccessMode;
import com.ligitabl.app.usecase.prediction.shared.RankingSource;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.user.UserContext;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.RoundSwap;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.domain.prediction.SwapChange;
import com.ligitabl.model.domain.prediction.SwapCooldown;
import com.ligitabl.model.domain.prediction.SwapEligibility;
import com.ligitabl.model.repo.*;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Resolves the viewer's predictions and access mode: a guest gets fallback rankings READONLY; a
 * user with a prediction gets it EDITABLE or READONLY; a user without one gets the fallback as
 * CAN_CREATE_ENTRY.
 */
@Service
@AllArgsConstructor
@Slf4j
public class GetUserPredictionUseCase {
    private final CompetitionDefaults competitionDefaults;
    private final CompetitionRepo competitionRepo;
    private final SeasonPredictionRepo seasonPredictionRepo;
    private final SeasonRepo seasonRepo;
    private final RoundRepo roundRepo;
    private final RoundResultRepo roundResultRepo;
    private final StandingsRepo standingsRepo;
    private final MatchRepo matchRepo;
    private final EntryRepo entryRepo;
    private final PreviewRankingsSupport previewRankingsSupport;
    private final RoundSupport roundSupport;
    private final Clock clock;

    public Either<UseCaseError, UserPredictionViewData> execute(GetUserPredictionQuery query) {
        return findActiveSeason().flatMap(season -> buildViewData(query, season));
    }

    /**
     * Request-scoped values shared by every view-builder branch, resolved once per request.
     */
    private record RequestContext(
            int currentRound,
            int lastRound,
            int viewingRound,
            boolean isCurrentRound,
            String roundState,
            boolean seasonCompleted,
            RoundStatus currentRoundStatus,
            Map<String, List<Match>> currentRoundMatches,
            UUID mainContestId,
            boolean preSeason) {}

    private Either<UseCaseError, UserPredictionViewData> buildViewData(GetUserPredictionQuery query, Season season) {
        UserContext ctx = query.userContext();
        Round currentRoundEntity = getCurrentRoundEntity(season);
        int currentRound = currentRoundEntity.getPosition();
        int lastRound = season.getMaxRounds();
        int viewingRound = query.resolveRound(currentRound, lastRound);
        boolean isCurrentRound = viewingRound == currentRound;
        Round viewingRoundEntity =
                isCurrentRound ? currentRoundEntity : getRoundByPosition(season.getId(), viewingRound);

        Map<String, List<Match>> currentRoundMatches = getMatches(season.getId(), currentRound);
        RoundStatus currentRoundStatus = resolveRoundStatus(currentRoundEntity, currentRoundMatches);
        String roundState = isCurrentRound ? currentRoundStatus.name() : resolveRoundState(viewingRoundEntity);

        // RoundAdvancementService leaves season.completed for an admin to set, so derive the
        // UI-facing "season is done" signal from round state.
        boolean seasonCompleted = currentRoundStatus == RoundStatus.ADVANCED && currentRound == lastRound;

        RequestContext rc = new RequestContext(
                currentRound,
                lastRound,
                viewingRound,
                isCurrentRound,
                roundState,
                seasonCompleted,
                currentRoundStatus,
                currentRoundMatches,
                season.getMainContestId(),
                season.isPreSeason(clock.instant()));

        return switch (ctx.userType()) {
            case GUEST -> Either.right(buildGuestView(query, rc));
            case AUTHENTICATED -> buildAuthenticatedView(query, rc);
        };
    }

    /**
     * Build view for guest users (not logged in).
     * Always returns fallback rankings with READONLY access mode.
     */
    private UserPredictionViewData buildGuestView(GetUserPredictionQuery qry, RequestContext rc) {
        PreviewRankingsSupport.RankingsWithSource rankingsWithSource =
                previewRankingsSupport.getPreviousRoundRankings(qry.seasonId(), rc.currentRound());

        int standingsRound = rc.isCurrentRound() ? rc.currentRound() : rc.viewingRound();
        StandingsMaps standingsMaps = getStandingsMaps(qry.seasonId(), standingsRound);

        return UserPredictionViewData.builder()
                .rankings(rankingsWithSource.rankings())
                .source(rankingsWithSource.source())
                .accessMode(PredictionAccessMode.READONLY)
                .matches(rc.isCurrentRound() ? rc.currentRoundMatches() : Map.of())
                .standingsMap(standingsMaps.positions())
                .pointsMap(standingsMaps.points())
                .goalDifferenceMap(standingsMaps.goalDifference())
                .currentRound(rc.currentRound())
                .lastRound(rc.lastRound())
                .viewingRound(rc.viewingRound())
                .seasonCompleted(rc.seasonCompleted())
                .roundState(rc.roundState())
                .isGuest(true)
                .build();
    }

    /**
     * Three shapes: no prediction yet (fallback, can-create-entry), a historical round (genuinely
     * past, or the last round once advanced), or the current, still-editable round.
     */
    private Either<UseCaseError, UserPredictionViewData> buildAuthenticatedView(
            GetUserPredictionQuery qry, RequestContext rc) {
        UserContext ctx = qry.userContext();

        if (!ctx.hasMainContestEntry()) {
            return Either.right(buildNoPredictionFallbackView(qry, rc));
        }

        var seasonPrediction = seasonPredictionRepo
                .findByUserAndSeason(ctx.userId(), qry.seasonId())
                .orElse(null);
        if (seasonPrediction == null) {
            log.error("User {} has a main-contest entry but no prediction", ctx.userId());
            return Either.left(UseCaseErrors.notFound("Prediction not found"));
        }

        // SeasonPrediction.atRoundNumber moves with swaps, so the stable join marker for round
        // navigation is the main-contest Entry's joinedAtRound.
        Integer joinedAtRound = rc.mainContestId() == null
                ? null
                : entryRepo
                        .findByUserAndContest(ctx.userId(), rc.mainContestId())
                        .map(entry -> Math.max(1, entry.getJoinedAtRound()))
                        .orElse(null);

        // Once the season's last round has advanced, it stays "current" (currentRoundId never
        // moves further), but must be rendered like a historical/scored round, not a live one.
        boolean showAsHistorical = !rc.isCurrentRound()
                || (rc.currentRound() == rc.lastRound() && rc.currentRoundStatus() == RoundStatus.ADVANCED);

        if (showAsHistorical) {
            return buildHistoricalResultView(qry, rc, ctx, seasonPrediction, joinedAtRound);
        }
        return Either.right(
                seasonPrediction.isSetupAvailable()
                        ? buildSetupView(qry, rc, seasonPrediction, joinedAtRound)
                        : buildCurrentEditableView(qry, rc, seasonPrediction, joinedAtRound));
    }

    /**
     * Build view for a scored round — genuinely historical, or the current round once it's the
     * season's last round and has advanced.
     */
    private Either<UseCaseError, UserPredictionViewData> buildHistoricalResultView(
            GetUserPredictionQuery qry,
            RequestContext rc,
            UserContext ctx,
            SeasonPrediction seasonPrediction,
            Integer joinedAtRound) {
        RoundResult roundResult = roundResultRepo
                .findByUserAndRound(ctx.userId(), rc.viewingRound())
                .orElse(null);
        if (roundResult == null) {
            // ?round= can name a round from before the user joined. From after, it's a data gap.
            if (joinedAtRound == null || rc.viewingRound() >= joinedAtRound) {
                log.error("No RoundResult for user {} at round {}", ctx.userId(), rc.viewingRound());
            }
            return Either.left(UseCaseErrors.notFound("You have no result for round " + rc.viewingRound()));
        }

        List<TeamRank> rankings = convertResultRankingsToTeamRankings(roundResult);

        Competition competition = competitionRepo
                .findBySlug(competitionDefaults.defaultCompetitionSlug())
                .orElseThrow(() -> new IllegalStateException("Competition not found"));

        RoundSpan sprint = competition.sprintForRound(rc.viewingRound());

        List<RoundResult> sprintResults = roundResultRepo.findByUserAndSeasonAndRoundPositionRange(
                ctx.userId(), qry.seasonId(), sprint.getFrom(), rc.viewingRound());
        int sprintBest = sprintResults.stream()
                .mapToInt(RoundResult::getTotalScore)
                .max()
                .orElse(0);

        List<RoundResult> seasonResults = roundResultRepo.findByUserAndSeasonAndRoundPositionRange(
                ctx.userId(), qry.seasonId(), 1, rc.viewingRound());
        int seasonBest = seasonResults.stream()
                .mapToInt(RoundResult::getTotalScore)
                .max()
                .orElse(0);

        return Either.right(UserPredictionViewData.builder()
                .rankings(rankings)
                .source(RankingSource.USER_PREDICTION)
                .accessMode(PredictionAccessMode.READONLY) // Historical is always readonly
                .matches(Map.of()) // No matches for historical
                .standingsMap(Map.of()) // Standings come from RoundResult
                .pointsMap(Map.of())
                .goalDifferenceMap(Map.of())
                .currentRound(rc.currentRound())
                .lastRound(rc.lastRound())
                .viewingRound(rc.viewingRound())
                .atRoundNumber(seasonPrediction.getAtRoundNumber())
                .joinedAtRound(joinedAtRound)
                .seasonCompleted(rc.seasonCompleted())
                .roundState(rc.roundState())
                .roundResult(roundResult)
                .roundSwapHistory(swapsForRound(seasonPrediction, rc.viewingRound()))
                .seasonBestScore(seasonBest)
                .sprintBestScore(sprintBest)
                .sprintLabel(sprint.getName())
                .isGuest(false)
                .build());
    }

    private UserPredictionViewData buildCurrentEditableView(
            GetUserPredictionQuery qry, RequestContext rc, SeasonPrediction seasonPrediction, Integer joinedAtRound) {
        // One clock read, handed downstream: the controller derives the cooldown banner from this
        // SwapCooldown, so a second read could disagree with the access mode across the boundary.
        Instant evaluatedAt = clock.instant();
        SwapCooldown swapCooldown;
        PredictionAccessMode accessMode;
        boolean registeredInPreSeason = rc.preSeason() && seasonPrediction.isPreSeasonRegistration();
        if (registeredInPreSeason) {
            // Set up already: nothing to swap until predictions open.
            swapCooldown = SwapCooldown.initial();
            accessMode = PredictionAccessMode.EDITABLE;
        } else {
            int target = seasonPrediction.swapTargetRound(rc.currentRound());
            RoundStatus targetStatus = target == rc.currentRound()
                    ? rc.currentRoundStatus()
                    : statusForRound(getRoundByPosition(qry.seasonId(), target));
            SwapEligibility swapEligibility = seasonPrediction.swapEligibility(target, targetStatus, evaluatedAt);
            // The page spends the free first swap before offering the opening window.
            boolean openingRoundAvailable = !(swapEligibility instanceof SwapEligibility.FirstSwapFree)
                    && seasonPrediction
                            .openingSwapEligibility(target, targetStatus)
                            .allowed();
            swapCooldown = new SwapCooldown(seasonPrediction.getLastSwapAt(), true, openingRoundAvailable);
            accessMode = swapEligibility.allowed() || openingRoundAvailable
                    ? PredictionAccessMode.EDITABLE
                    : PredictionAccessMode.READONLY;
        }

        StandingsMaps standingsMaps = getStandingsMaps(qry.seasonId(), rc.currentRound());

        return UserPredictionViewData.builder()
                .rankings(seasonPrediction.getCurrentRankings())
                .source(RankingSource.USER_PREDICTION)
                .accessMode(accessMode)
                .swapCooldown(swapCooldown)
                .accessModeEvaluatedAt(evaluatedAt)
                .matches(rc.currentRoundMatches())
                .standingsMap(standingsMaps.positions())
                .pointsMap(standingsMaps.points())
                .goalDifferenceMap(standingsMaps.goalDifference())
                .currentRound(rc.currentRound())
                .lastRound(rc.lastRound())
                .viewingRound(rc.viewingRound())
                .atRoundNumber(seasonPrediction.getAtRoundNumber())
                .joinedAtRound(joinedAtRound)
                .seasonCompleted(rc.seasonCompleted())
                .roundState(rc.roundState())
                .roundSwapHistory(swapsForRound(seasonPrediction, rc.viewingRound()))
                .isGuest(false)
                .hasPreSeasonRegistration(registeredInPreSeason)
                .build();
    }

    /**
     * The one-time setup, on the user's own table. A user already playing the current round waits
     * for the next one to open; one who joined after the lock is playing the next one already.
     */
    private UserPredictionViewData buildSetupView(
            GetUserPredictionQuery qry, RequestContext rc, SeasonPrediction seasonPrediction, Integer joinedAtRound) {
        int target = seasonPrediction.swapTargetRound(rc.currentRound());
        boolean targetOpen = target != rc.currentRound() || rc.currentRoundStatus() == RoundStatus.OPEN;
        StandingsMaps standingsMaps = getStandingsMaps(qry.seasonId(), rc.currentRound());

        return UserPredictionViewData.builder()
                .rankings(seasonPrediction.getCurrentRankings())
                .source(RankingSource.USER_PREDICTION)
                .accessMode(targetOpen ? PredictionAccessMode.CAN_CREATE_ENTRY : PredictionAccessMode.READONLY)
                .matches(rc.currentRoundMatches())
                .standingsMap(standingsMaps.positions())
                .pointsMap(standingsMaps.points())
                .goalDifferenceMap(standingsMaps.goalDifference())
                .currentRound(rc.currentRound())
                .lastRound(rc.lastRound())
                .viewingRound(rc.viewingRound())
                .atRoundNumber(target)
                .joinedAtRound(joinedAtRound)
                .seasonCompleted(rc.seasonCompleted())
                .roundState(rc.roundState())
                .roundSwapHistory(swapsForRound(seasonPrediction, rc.viewingRound()))
                .isGuest(false)
                .build();
    }

    /**
     * Build view for an authenticated user with no prediction yet — fallback rankings, and
     * CAN_CREATE_ENTRY when the current round is still open to join.
     */
    private UserPredictionViewData buildNoPredictionFallbackView(GetUserPredictionQuery qry, RequestContext rc) {
        int standingsRound = rc.isCurrentRound() ? rc.currentRound() : rc.viewingRound();
        StandingsMaps standingsMaps = getStandingsMaps(qry.seasonId(), standingsRound);

        // Same round as EnsureRegisteredUseCase would start them in
        PredictionAccessMode accessMode;
        Integer atRoundNumber = null;

        if (!rc.isCurrentRound()) {
            accessMode = PredictionAccessMode.READONLY;
        } else if (rc.currentRound() == rc.lastRound() && rc.currentRoundStatus() != RoundStatus.OPEN) {
            // Last round and not open - season ending, can't join
            accessMode = PredictionAccessMode.READONLY;
        } else {
            accessMode = PredictionAccessMode.CAN_CREATE_ENTRY;
            atRoundNumber = rc.currentRoundStatus() == RoundStatus.OPEN ? rc.currentRound() : rc.currentRound() + 1;
        }

        PreviewRankingsSupport.RankingsWithSource rankingsWithSource =
                previewRankingsSupport.getPreviousRoundRankings(qry.seasonId(), rc.currentRound());

        return UserPredictionViewData.builder()
                .rankings(rankingsWithSource.rankings())
                .source(rankingsWithSource.source())
                .accessMode(accessMode)
                .matches(rc.isCurrentRound() ? rc.currentRoundMatches() : Map.of())
                .standingsMap(standingsMaps.positions())
                .pointsMap(standingsMaps.points())
                .goalDifferenceMap(standingsMaps.goalDifference())
                .currentRound(rc.currentRound())
                .lastRound(rc.lastRound())
                .viewingRound(rc.viewingRound())
                .atRoundNumber(atRoundNumber)
                .seasonCompleted(rc.seasonCompleted())
                .roundState(rc.roundState())
                .isGuest(false)
                .build();
    }

    private List<TeamRank> convertResultRankingsToTeamRankings(RoundResult result) {
        return result.getRankings().stream().map(ResultTeamRank::getRanking).toList();
    }

    private StandingsMaps getStandingsMaps(UUID seasonId, int roundPosition) {
        var standingsOpt = standingsRepo.findBySeasonAndRoundPosition(seasonId, roundPosition);
        if (standingsOpt.isEmpty() || standingsOpt.get().getRankings() == null) {
            return StandingsMaps.empty();
        }

        Map<String, Integer> positions = new HashMap<>();
        Map<String, Integer> points = new HashMap<>();
        Map<String, Integer> goalDifference = new HashMap<>();

        for (var rank : standingsOpt.get().getRankings()) {
            if (rank == null || rank.getRanking() == null) {
                continue;
            }
            String code = rank.getRanking().getCode();
            if (code == null) {
                continue;
            }
            positions.put(code, rank.getRanking().getPosition());
            if (rank.getMetadata() != null) {
                points.put(code, rank.getMetadata().getPoints());
                goalDifference.put(code, rank.getMetadata().getGd());
            }
        }

        return new StandingsMaps(positions, points, goalDifference);
    }

    private record StandingsMaps(
            Map<String, Integer> positions, Map<String, Integer> points, Map<String, Integer> goalDifference) {
        private static StandingsMaps empty() {
            return new StandingsMaps(Map.of(), Map.of(), Map.of());
        }
    }

    /**
     * Extract swap changes for a specific round from the prediction's swap history.
     */
    private List<SwapChange> swapsForRound(SeasonPrediction prediction, int round) {
        return prediction.getSwaps().stream()
                .filter(rs -> rs.getRound() == round)
                .findFirst()
                .map(RoundSwap::getChanges)
                .orElse(List.of());
    }

    private Map<String, List<Match>> getMatches(UUID seasonId, int round) {
        return matchRepo.findBySeasonAndRound(seasonId, round);
    }

    private Either<UseCaseError, Season> findActiveSeason() {
        return Either.<UseCaseError, Season>ofOptional(
                        seasonRepo.findActiveSeason(competitionDefaults.defaultCompetitionSlug()),
                        () -> UseCaseErrors.conflict("No active season available"))
                .filter(
                        season -> season.getCurrentRoundId() != null,
                        __ -> UseCaseErrors.conflict("Season has no current round"));
    }

    private Round getCurrentRoundEntity(Season season) {
        return roundRepo
                .findById(season.getCurrentRoundId())
                .orElseThrow(() -> new IllegalStateException("Current round not found"));
    }

    private Round getRoundByPosition(UUID seasonId, int position) {
        return roundRepo.findBySeasonIdAndPosition(seasonId, position).orElse(null);
    }

    /**
     * Resolves round status from the already-fetched matches. The map is keyed by team, so each
     * match appears twice: dedupe by id, not equality, because {@link Match}'s equals/hashCode call
     * {@code getHomeTeam()}/{@code getAwayTeam()}, which throw when those fields aren't loaded.
     */
    private RoundStatus resolveRoundStatus(Round round, Map<String, List<Match>> matchesByTeam) {
        Map<UUID, Match> byId = new LinkedHashMap<>();
        matchesByTeam.values().stream().flatMap(List::stream).forEach(match -> byId.putIfAbsent(match.getId(), match));
        return statusForRound(round, List.copyOf(byId.values()));
    }

    private String resolveRoundState(Round round) {
        return statusForRound(round).name();
    }

    private RoundStatus statusForRound(Round round) {
        List<Match> matches = round == null ? List.of() : matchRepo.findByRoundId(round.getId());
        return statusForRound(round, matches);
    }

    /** Advanced and finalized beat {@link RoundSupport}'s no-matches default of OPEN. */
    private RoundStatus statusForRound(Round round, List<Match> matches) {
        if (round != null && (round.isAdvanced() || round.isFinalized())) {
            return round.computeStatus(matches);
        }
        return roundSupport.resolveStatus(round, matches);
    }
}
