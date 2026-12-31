package com.ligitabl.app.usecase.prediction.createprediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.app.usecase.prediction.ensureregistered.EnsureRegisteredUseCase;
import com.ligitabl.app.usecase.prediction.ensureregistered.Registration;
import com.ligitabl.app.usecase.prediction.ensureregistered.RegistrationError;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.RoundSubmission;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CreatePredictionUseCaseTest {

    private static final int CURRENT_ROUND = 5;
    private static final List<TeamRank> TABLE =
            List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3));

    private final Instant now = TestCalendar.MID_SEASON;
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    @Mock
    private EnsureRegisteredUseCase ensureRegistered;

    @Mock
    private RoundRepo roundRepo;

    @Mock
    private MatchRepo matchRepo;

    @Mock
    private HierarchyValidator hierarchyValidator;

    @Mock
    private SeasonPredictionRepo predictionRepo;

    @Mock
    private EntryRepo entryRepo;

    @Mock
    private RoundSubmissionRepo submissionRepo;

    private final UUID userId = UUID.randomUUID();
    private final UUID roundId = UUID.randomUUID();
    private final UUID contestId = UUID.randomUUID();
    private final UUID entryId = UUID.randomUUID();

    private CreatePredictionUseCase useCase;

    @BeforeEach
    void setUp() {
        RoundSupport roundSupport = new RoundSupport(
                roundRepo, matchRepo, hierarchyValidator, new CompetitionDefaults("premier-league"), clock);
        useCase = new CreatePredictionUseCase(
                ensureRegistered, roundRepo, roundSupport, predictionRepo, entryRepo, submissionRepo, clock);
        when(entryRepo.findByUserAndContest(userId, contestId))
                .thenReturn(Optional.of(Entry.builder().id(entryId).build()));
        when(predictionRepo.save(any())).thenAnswer(returnsFirstArg());
        givenCurrentRound(false);
    }

    @Test
    void savesTheSetupForTheOpenRound() {
        SeasonPrediction prediction = givenRegistered(inPlay(), CURRENT_ROUND);

        var result = useCase.execute(userId, swaps("LIV", "ARS")).get();

        assertThat(result.predictionId()).isEqualTo(prediction.getId());
        assertThat(result.entryId()).isEqualTo(entryId);
        assertThat(result.rankingsRound()).isEqualTo(CURRENT_ROUND);
        assertThat(result.message()).contains("Round " + CURRENT_ROUND);
        assertThat(prediction.getCurrentRankings())
                .containsExactly(TeamRank.of("ARS", 2), TeamRank.of("LIV", 1), TeamRank.of("MCI", 3));
        assertThat(prediction.getInitialRankings()).isEqualTo(prediction.getCurrentRankings());
        assertThat(prediction.getSwaps()).isEmpty();
        assertThat(prediction.getLastSwapAt()).isEqualTo(now);
        verify(predictionRepo).save(prediction);
        verifyNoInteractions(submissionRepo);
    }

    @Test
    void takesAnyNumberOfSwaps() {
        SeasonPrediction prediction = givenRegistered(inPlay(), CURRENT_ROUND);
        var pair = new CreatePredictionCommand.SwapPair("ARS", "MCI");

        var result = useCase.execute(userId, new CreatePredictionCommand(Collections.nCopies(19, pair)));

        assertThat(result.isRight()).isTrue();
        assertThat(prediction.getCurrentRankings())
                .containsExactly(TeamRank.of("ARS", 3), TeamRank.of("LIV", 2), TeamRank.of("MCI", 1));
    }

    @Test
    void savingTheTableAsItIsUsesTheSetupToo() {
        SeasonPrediction prediction = givenRegistered(inPlay(), CURRENT_ROUND);

        assertThat(useCase.execute(userId, swaps()).isRight()).isTrue();

        assertThat(prediction.isSetupAvailable()).isFalse();
        assertThat(prediction.getInitialRankings()).isEqualTo(TABLE);
        assertThat(prediction.getLastSwapAt()).isEqualTo(now);
    }

    @Test
    void preSeason_staysAtRoundZeroAndNeverLooksAtTheRounds() {
        SeasonPrediction prediction = givenRegistered(preSeason(), 0);

        var result = useCase.execute(userId, swaps("LIV", "ARS")).get();

        assertThat(result.rankingsRound()).isZero();
        assertThat(prediction.isPreSeasonRegistration()).isTrue();
        verifyNoInteractions(roundRepo);
    }

    @Test
    void registeredInPreSeason_isPlacedInTheCurrentRound() {
        SeasonPrediction prediction = givenRegistered(inPlay(), 0);

        useCase.execute(userId, swaps("LIV", "ARS"));

        assertThat(prediction.getRankingsRound()).isEqualTo(CURRENT_ROUND);
        assertThat(prediction.getOpeningCommittedRound()).isEqualTo(CURRENT_ROUND);
    }

    @ParameterizedTest(name = "at round {0}")
    @CsvSource({"0", "4", "5"})
    void roundLocked_aTableAlreadyInPlayIsKeptForItAndTheSetupGoesToTheNext(int atRound) {
        SeasonPrediction prediction = givenRegistered(inPlay(), atRound);
        givenCurrentRound(true);

        var result = useCase.execute(userId, swaps("LIV", "ARS")).get();

        assertThat(result.rankingsRound()).isEqualTo(CURRENT_ROUND + 1);
        assertThat(prediction.getCurrentRankings()).isNotEqualTo(TABLE);
        assertThat(prediction.getOpeningCommittedRound()).isEqualTo(CURRENT_ROUND + 1);
        ArgumentCaptor<RoundSubmission> kept = ArgumentCaptor.forClass(RoundSubmission.class);
        verify(submissionRepo).save(kept.capture());
        assertThat(kept.getValue().getRoundPosition()).isEqualTo(CURRENT_ROUND);
        assertThat(kept.getValue().getRankings()).isEqualTo(TABLE);
        assertThat(kept.getValue().getSeasonPredictionId()).isEqualTo(prediction.getId());
    }

    @Test
    void lastRoundLocked_thereIsNoRoundLeftForTheSetup() {
        SeasonPrediction prediction =
                givenRegistered(inPlay().toBuilder().maxRounds(CURRENT_ROUND).build(), CURRENT_ROUND);
        givenCurrentRound(true);

        assertRefused(swaps("LIV", "ARS"), new CreatePredictionError.Ended(CURRENT_ROUND, CURRENT_ROUND));
        assertThat(prediction.isSetupAvailable()).isTrue();
        verifyNoInteractions(submissionRepo);
    }

    @Test
    void roundLocked_joinedAfterTheLock_savesForTheNextRound() {
        givenRegistered(inPlay(), CURRENT_ROUND + 1);
        givenCurrentRound(true);

        var result = useCase.execute(userId, swaps("LIV", "ARS"));

        assertThat(result.get().rankingsRound()).isEqualTo(CURRENT_ROUND + 1);
        verifyNoInteractions(submissionRepo);
    }

    @Test
    void theSetupIsUsedOnce() {
        SeasonPrediction prediction = givenRegistered(inPlay(), CURRENT_ROUND);
        useCase.execute(userId, swaps());

        var second = useCase.execute(userId, swaps("LIV", "ARS"));

        assertThat(second.getLeft()).isEqualTo(new CreatePredictionError.AlreadyJoined(prediction.getId()));
        assertThat(prediction.getCurrentRankings()).isEqualTo(TABLE);
    }

    static Stream<Arguments> badSwaps() {
        return Stream.of(
                Arguments.of(null, "ARS", new CreatePredictionError.MissingTeamCode()),
                Arguments.of("ARS", " ", new CreatePredictionError.MissingTeamCode()),
                Arguments.of("ARS", "ars", new CreatePredictionError.SameTeam()),
                Arguments.of("ARS", "XXX", new CreatePredictionError.InvalidTeamCode("XXX")));
    }

    @ParameterizedTest(name = "{0} and {1}")
    @MethodSource("badSwaps")
    void aBadSwapLeavesTheSetupUnused(String teamA, String teamB, CreatePredictionError expected) {
        SeasonPrediction prediction = givenRegistered(inPlay(), CURRENT_ROUND);

        assertRefused(swaps(teamA, teamB), expected);
        assertThat(prediction.isSetupAvailable()).isTrue();
    }

    @Test
    void aUserWhoCannotBeRegisteredGetsTheReason() {
        when(ensureRegistered.execute(userId)).thenReturn(Either.left(new RegistrationError.Ended(10, 10)));

        assertRefused(swaps(), new CreatePredictionError.Ended(10, 10));
    }

    private void assertRefused(CreatePredictionCommand command, CreatePredictionError expected) {
        assertThat(useCase.execute(userId, command).getLeft()).isEqualTo(expected);
        verify(predictionRepo, never()).save(any());
    }

    private Season inPlay() {
        return Season.builder()
                .id(UUID.randomUUID())
                .currentRoundId(roundId)
                .mainContestId(contestId)
                .maxRounds(38)
                .build();
    }

    private Season preSeason() {
        OffsetDateTime atNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);
        return inPlay().toBuilder()
                .startDate(atNow.toLocalDate().plusDays(1))
                .preSeasonOpensAt(atNow.minusDays(1))
                .predictionsOpenAt(atNow.plusDays(30))
                .build();
    }

    private SeasonPrediction givenRegistered(Season season, int atRound) {
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .currentRankings(TABLE)
                .rankingsRound(atRound)
                .openingCommittedRound(atRound)
                .setupAvailable(true)
                .build();
        when(ensureRegistered.execute(userId)).thenReturn(Either.right(new Registration(season, prediction)));
        return prediction;
    }

    private void givenCurrentRound(boolean locked) {
        when(roundRepo.findById(roundId))
                .thenReturn(Optional.of(
                        Round.builder().id(roundId).position(CURRENT_ROUND).build()));
        when(matchRepo.findByRoundId(roundId))
                .thenReturn(
                        locked
                                ? List.of(Match.builder()
                                        .id(UUID.randomUUID())
                                        .status(MatchStatus.LIVE)
                                        .build())
                                : List.of());
    }

    private static CreatePredictionCommand swaps() {
        return new CreatePredictionCommand(List.of());
    }

    private static CreatePredictionCommand swaps(String teamA, String teamB) {
        return new CreatePredictionCommand(List.of(new CreatePredictionCommand.SwapPair(teamA, teamB)));
    }
}
