package com.ligitabl.app.usecase.prediction.ensureregistered;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.SeasonState;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Gives a user their table and main-contest entry in the active season. Nothing else creates them.
 * A user who already has a table keeps it.
 *
 * <p>Pre-season gives a round-0 row on the season's own table. In play gives a row on earlier
 * standings, from the current round, or the next one if the current has locked. Both start with
 * the one-time setup unused.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EnsureRegisteredUseCase {

    private static final int ROUND_ZERO = 0;

    private final CompetitionDefaults competitionDefaults;
    private final SeasonRepo seasonRepo;
    private final RoundRepo roundRepo;
    private final RoundSupport roundSupport;
    private final ContestRepo contestRepo;
    private final SeasonPredictionRepo predictionRepo;
    private final EntryRepo entryRepo;
    private final StandingsRepo standingsRepo;
    private final Clock clock;

    private record StartingPoint(int atRoundNumber, List<TeamRank> rankings) {}

    @Transactional
    public Either<RegistrationError, Registration> execute(UUID userId) {
        return findActiveSeason()
                .flatMap(season ->
                        ensureRegistered(userId, season, () -> findMainContest(season), () -> startingPoint(season)));
    }

    /**
     * The auto-join overloads below are not {@code @Transactional}: they run inside the outbox
     * processor's per-event transaction (docs/architecture.md, rule 5).
     */
    public Either<RegistrationError, Registration> execute(UUID userId, JoinLockedRoundCommand command) {
        Season season = command.season();
        int round = command.roundPosition();
        return ensureRegistered(
                userId, season, () -> Either.right(command.mainContest()), () -> startInRound(season, round, round));
    }

    public Either<RegistrationError, Registration> execute(UUID userId, RegisterDefaultTableCommand command) {
        Season season = command.season();
        return ensureRegistered(
                userId, season, () -> Either.right(command.mainContest()), () -> Either.right(preSeasonStart(season)));
    }

    /** Every refusal comes before the first write, so a {@code Left} leaves nothing behind. */
    private Either<RegistrationError, Registration> ensureRegistered(
            UUID userId,
            Season season,
            Supplier<Either<RegistrationError, Contest>> mainContest,
            Supplier<Either<RegistrationError, StartingPoint>> startingPoint) {
        return requireOpen(season).flatMap(open -> findExisting(userId, open)
                .map(Either::<RegistrationError, Registration>right)
                .orElseGet(() -> mainContest
                        .get()
                        .flatMap(contest -> startingPoint.get().map(start -> register(userId, open, contest, start)))));
    }

    private Either<RegistrationError, Season> findActiveSeason() {
        return seasonRepo
                .findActiveSeason(competitionDefaults.defaultCompetitionSlug())
                .map(Either::<RegistrationError, Season>right)
                .orElseGet(() -> Either.left(new RegistrationError.SeasonNotFound()));
    }

    private Either<RegistrationError, Season> requireOpen(Season season) {
        if (season.isCompleted()) {
            return Either.left(new RegistrationError.Completed());
        }
        if (season.isInSetupMode()) {
            return Either.left(new RegistrationError.SeasonInSetupMode());
        }
        SeasonState state = season.getSeasonState(clock.instant());
        if (state != SeasonState.PRE_SEASON && state != SeasonState.IN_PLAY) {
            return Either.left(new RegistrationError.SeasonNotOpen());
        }
        return Either.right(season);
    }

    private Optional<Registration> findExisting(UUID userId, Season season) {
        return predictionRepo
                .findByUserAndSeason(userId, season.getId())
                .map(prediction -> new Registration(season, prediction));
    }

    private Either<RegistrationError, Contest> findMainContest(Season season) {
        return contestRepo
                .findById(season.getMainContestId())
                .map(Either::<RegistrationError, Contest>right)
                .orElseGet(() -> Either.left(new RegistrationError.MainContestNotFound()));
    }

    /** Pre-season must not look at the rounds: they may not be configured yet. */
    private Either<RegistrationError, StartingPoint> startingPoint(Season season) {
        return season.isPreSeason(clock.instant()) ? Either.right(preSeasonStart(season)) : inPlayStart(season);
    }

    private StartingPoint preSeasonStart(Season season) {
        return new StartingPoint(ROUND_ZERO, season.getInitialRankings());
    }

    private Either<RegistrationError, StartingPoint> inPlayStart(Season season) {
        Optional<Round> found = roundRepo.findById(season.getCurrentRoundId());
        if (found.isEmpty()) {
            return Either.left(new RegistrationError.CurrentRoundNotFound(season.getId()));
        }
        int current = found.get().getPosition();
        boolean open = roundSupport.resolveJoinEligibilityStatus(found.get()) == RoundStatus.OPEN;
        return startInRound(season, current, open ? current : current + 1);
    }

    private Either<RegistrationError, StartingPoint> startInRound(Season season, int current, int atRoundNumber) {
        if (atRoundNumber > season.getMaxRounds()) {
            return Either.left(new RegistrationError.Ended(current, season.getMaxRounds()));
        }
        return Either.right(new StartingPoint(atRoundNumber, previousRoundRankings(season, current)));
    }

    private List<TeamRank> previousRoundRankings(Season season, int currentRoundPosition) {
        if (currentRoundPosition < 3) {
            return season.getInitialRankings();
        }
        return standingsRepo
                .findBySeasonAndRoundPosition(season.getId(), currentRoundPosition - 2)
                .map(standings -> standings.getRankings().stream()
                        .map(StandingsTeamRank::getRanking)
                        .toList())
                .orElseGet(season::getInitialRankings);
    }

    private Registration register(UUID userId, Season season, Contest mainContest, StartingPoint start) {
        SeasonPrediction prediction = predictionRepo.save(SeasonPrediction.builder()
                .userId(userId)
                .seasonId(season.getId())
                .currentRankings(start.rankings())
                .atRoundNumber(start.atRoundNumber())
                // The round they start in has no opening swaps: the setup takes their place.
                .openingCommittedRound(start.atRoundNumber())
                .setupAvailable(true)
                .build());
        entryRepo.save(Entry.builder()
                .userId(userId)
                .contestId(mainContest.getId())
                .joinedAtRound(start.atRoundNumber())
                .build());
        log.info(
                "[REGISTERED] userId={} seasonId={} predictionId={} atRoundNumber={}",
                userId,
                season.getId(),
                prediction.getId(),
                start.atRoundNumber());
        return new Registration(season, prediction);
    }
}
