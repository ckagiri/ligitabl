package com.ligitabl.app.usecase.prediction.createprediction;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.prediction.ensureregistered.EnsureRegisteredUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.Registration;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegistrationError;
import com.ligitabl.app.usecase.prediction.shared.SwapHelper;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.domain.prediction.TeamSwap;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Saves the one-time setup: a single submission with any number of swaps. Signing in normally
 * registers the user first; this registers anyone that missed.
 *
 * <p>A rejected setup still leaves the user registered, with their setup unused.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CreatePredictionUseCase {

    private static final int ROUND_ZERO = 0;

    private final EnsureRegisteredUseCase ensureRegistered;
    private final RoundRepo roundRepo;
    private final RoundSupport roundSupport;
    private final SeasonPredictionRepo predictionRepo;
    private final EntryRepo entryRepo;
    private final Clock clock;

    private record Ctx(Registration registration, Entry entry, List<TeamSwap> swaps) {
        Season season() {
            return registration.season();
        }

        SeasonPrediction prediction() {
            return registration.prediction();
        }
    }

    @Transactional
    public Either<CreatePredictionError, CreatePredictionResult> execute(UUID userId, CreatePredictionCommand request) {
        Instant now = clock.instant();
        return ensureRegistered
                .execute(userId)
                .mapLeft(CreatePredictionUseCase::toError)
                .flatMap(CreatePredictionUseCase::requireSetupAvailable)
                .flatMap(registration -> validateSwaps(request.swaps(), registration.prediction())
                        .flatMap(swaps -> findEntry(userId, registration.season())
                                .map(entry -> new Ctx(registration, entry, swaps))))
                .flatMap(ctx -> resolveSetupRound(ctx.season(), ctx.prediction(), now)
                        .map(round -> saveSetup(ctx, round, now)));
    }

    private static Either<CreatePredictionError, Registration> requireSetupAvailable(Registration registration) {
        SeasonPrediction prediction = registration.prediction();
        return prediction.isSetupAvailable()
                ? Either.right(registration)
                : Either.left(new CreatePredictionError.AlreadyJoined(prediction.getId()));
    }

    /** Swaps only permute positions, so every pair can be checked up front. */
    private static Either<CreatePredictionError, List<TeamSwap>> validateSwaps(
            List<CreatePredictionCommand.SwapPair> swaps, SeasonPrediction prediction) {
        Set<String> validCodes =
                prediction.getCurrentRankings().stream().map(TeamRank::getCode).collect(Collectors.toSet());
        List<TeamSwap> batch = new ArrayList<>();
        for (CreatePredictionCommand.SwapPair swap : swaps) {
            if (SwapHelper.isMissing(swap.teamACode()) || SwapHelper.isMissing(swap.teamBCode())) {
                return Either.left(new CreatePredictionError.MissingTeamCode());
            }
            String codeA = swap.teamACode().toUpperCase();
            String codeB = swap.teamBCode().toUpperCase();
            if (codeA.equals(codeB)) {
                return Either.left(new CreatePredictionError.SameTeam());
            }
            if (!validCodes.contains(codeA)) {
                return Either.left(new CreatePredictionError.InvalidTeamCode(codeA));
            }
            if (!validCodes.contains(codeB)) {
                return Either.left(new CreatePredictionError.InvalidTeamCode(codeB));
            }
            batch.add(new TeamSwap(codeA, codeB));
        }
        return Either.right(batch);
    }

    private Either<CreatePredictionError, Entry> findEntry(UUID userId, Season season) {
        return entryRepo
                .findByUserAndContest(userId, season.getMainContestId())
                .map(Either::<CreatePredictionError, Entry>right)
                .orElseGet(() -> Either.left(new CreatePredictionError.MainContestNotFound()));
    }

    /**
     * The round the setup is first scored in, or 0 in pre-season. A user already playing a round
     * can't change their table once it locks; one who joined after the lock is playing the next.
     */
    private Either<CreatePredictionError, Integer> resolveSetupRound(
            Season season, SeasonPrediction prediction, Instant now) {
        if (season.isPreSeason(now)) {
            return Either.right(ROUND_ZERO);
        }
        Optional<Round> found = roundRepo.findById(season.getCurrentRoundId());
        if (found.isEmpty()) {
            return Either.left(new CreatePredictionError.CurrentRoundNotFound(season.getId()));
        }
        int current = found.get().getPosition();
        int target = prediction.swapTargetRound(current);
        if (target == current && roundSupport.resolveJoinEligibilityStatus(found.get()) != RoundStatus.OPEN) {
            return Either.left(new CreatePredictionError.RoundNotOpen(current));
        }
        return Either.right(target);
    }

    private CreatePredictionResult saveSetup(Ctx ctx, int round, Instant now) {
        SeasonPrediction prediction = ctx.prediction();
        prediction.saveSetup(ctx.swaps(), round, now);
        SeasonPrediction saved = predictionRepo.save(prediction);
        log.info(
                "[SETUP_SAVED] userId={} predictionId={} swaps={} atRoundNumber={}",
                saved.getUserId(),
                saved.getId(),
                ctx.swaps().size(),
                round);
        return new CreatePredictionResult(saved.getId(), ctx.entry().getId(), round, message(round));
    }

    private static String message(int round) {
        return switch (round) {
            case ROUND_ZERO -> "You're registered! Your table is set for when predictions open.";
            case 1 -> "Welcome! Your prediction is active from Round 1";
            default -> "Welcome! Your prediction will be active from Round " + round;
        };
    }

    private static CreatePredictionError toError(RegistrationError error) {
        return switch (error) {
            case RegistrationError.SeasonNotFound __ -> new CreatePredictionError.SeasonNotFound();
            case RegistrationError.Completed __ -> new CreatePredictionError.Completed();
            case RegistrationError.SeasonInSetupMode __ -> new CreatePredictionError.SeasonInSetupMode();
            case RegistrationError.SeasonNotOpen __ -> new CreatePredictionError.SeasonNotOpen();
            case RegistrationError.Ended e -> new CreatePredictionError.Ended(e.currentRound(), e.maxRounds());
            case RegistrationError.CurrentRoundNotFound e -> new CreatePredictionError.CurrentRoundNotFound(
                    e.seasonId());
            case RegistrationError.MainContestNotFound __ -> new CreatePredictionError.MainContestNotFound();
        };
    }
}
