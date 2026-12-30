package com.ligitabl.app.usecase.prediction.ensureregistered;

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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.app.usecase.prediction.shared.PreviewRankingsSupport;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.SeasonState;
import com.ligitabl.model.domain.league.Standings;
import com.ligitabl.model.domain.league.StandingsMetadata;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EnsureRegisteredUseCaseTest {

    private static final int LAST_ROUND = 10;
    private static final List<TeamRank> BASELINE = List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2));
    private static final List<TeamRank> STANDINGS = List.of(TeamRank.of("LIV", 1), TeamRank.of("ARS", 2));

    private final CompetitionDefaults competitionDefaults = new CompetitionDefaults("premier-league");
    private final Instant now = TestCalendar.MID_SEASON;
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final OffsetDateTime atNow = OffsetDateTime.ofInstant(now, ZoneOffset.UTC);

    @Mock
    private SeasonRepo seasonRepo;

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
    private StandingsRepo standingsRepo;

    private final UUID userId = UUID.randomUUID();
    private final UUID seasonId = UUID.randomUUID();
    private final UUID roundId = UUID.randomUUID();
    private final UUID mainContestId = UUID.randomUUID();

    private EnsureRegisteredUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new EnsureRegisteredUseCase(
                competitionDefaults,
                seasonRepo,
                roundRepo,
                new RoundSupport(roundRepo, matchRepo, hierarchyValidator, competitionDefaults, clock),
                predictionRepo,
                entryRepo,
                new PreviewRankingsSupport(seasonRepo, standingsRepo),
                clock);
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.empty());
        when(predictionRepo.save(any())).thenAnswer(returnsFirstArg());
        when(entryRepo.save(any())).thenAnswer(returnsFirstArg());
    }

    @Test
    void preSeason_registersAtRoundZeroOnTheBaseline() {
        givenActive(preSeason());

        var result = useCase.execute(userId);

        assertRegistered(0, BASELINE);
        assertThat(result.get().prediction().getAtRoundNumber()).isZero();
        verifyNoInteractions(roundRepo);
    }

    @ParameterizedTest(name = "round {0}, locked={1}: starts at round {2}")
    @CsvSource({"1, false, 1", "5, false, 5", "5, true, 6", "10, false, 10"})
    void inPlay_joinsTheRoundTheyCanStillPlay(int current, boolean locked, int expectedRound) {
        givenActive(inPlay());
        givenCurrentRound(current, locked);

        useCase.execute(userId);

        assertRegistered(expectedRound, BASELINE);
    }

    @Test
    void inPlay_startsFromTheStandingsTwoRoundsBack() {
        givenActive(inPlay());
        givenCurrentRound(9, false);
        givenStandings(7);

        useCase.execute(userId);

        assertRegistered(9, STANDINGS);
    }

    @Test
    void lastRoundLocked_isTooLate() {
        givenActive(inPlay());
        givenCurrentRound(LAST_ROUND, true);

        assertRefused(new RegistrationError.Ended(LAST_ROUND, LAST_ROUND));
    }

    @Test
    void aUserWithATableKeepsIt() {
        givenActive(inPlay());
        SeasonPrediction existing =
                SeasonPrediction.builder().id(UUID.randomUUID()).build();
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(existing));

        assertThat(useCase.execute(userId).get().prediction()).isSameAs(existing);
        assertNothingSaved();
    }

    @ParameterizedTest
    @EnumSource(
            value = SeasonState.class,
            names = {"OFF_SEASON", "INACTIVE"})
    void neitherPreSeasonNorInPlay_registersNobody(SeasonState state) {
        Season season =
                switch (state) {
                    case OFF_SEASON -> preSeason().toBuilder()
                            .preSeasonOpensAt(atNow.plusDays(1))
                            .build();
                    default -> inPlay().toBuilder()
                            .predictionsOpenAt(atNow.plusDays(1))
                            .build();
                };
        assertThat(season.getSeasonState(now)).isEqualTo(state);
        givenActive(season);

        assertRefused(new RegistrationError.SeasonNotOpen());
    }

    @Test
    void setupMode_registersNobody() {
        givenActive(inPlay().toBuilder().mainContestId(null).build());

        assertRefused(new RegistrationError.SeasonInSetupMode());
    }

    @Test
    void completedSeason_registersNobody() {
        givenActive(inPlay().toBuilder().completed(true).build());

        assertRefused(new RegistrationError.Completed());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void noInitialRankings_registersNobodyUntilTheyAreLoaded(List<TeamRank> notLoaded) {
        var expected = new RegistrationError.NoStartingTable(seasonId);
        givenActive(preSeason().toBuilder().initialRankings(notLoaded).build());
        assertRefused(expected);

        Season inPlay = inPlay().toBuilder().initialRankings(notLoaded).build();
        givenActive(inPlay);
        givenCurrentRound(1, false);
        assertRefused(expected);
        assertAutoJoinRefused(inPlay, expected);

        givenActive(preSeason());
        useCase.execute(userId);
        assertRegistered(0, BASELINE);
    }

    @Test
    void lockedRoundJoin_usesTheGivenRoundWithoutLookingItUp() {
        givenStandings(7);

        useCase.execute(userId, new JoinLockedRoundCommand(inPlay(), 9));

        assertRegistered(9, STANDINGS);
        verifyNoInteractions(roundRepo, seasonRepo);
    }

    @Test
    void defaultTable_isTheSameRowPreSeasonGives_evenOnceInPlay() {
        useCase.execute(userId, new RegisterDefaultTableCommand(inPlay()));

        assertRegistered(0, BASELINE);
    }

    @Test
    void lockedRoundJoin_worksOnTheLastRoundButNotPastIt() {
        assertThat(join(inPlay(), LAST_ROUND + 1).getLeft())
                .isEqualTo(new RegistrationError.Ended(LAST_ROUND + 1, LAST_ROUND));
        assertNothingSaved();

        assertThat(join(inPlay(), LAST_ROUND).isRight()).isTrue();
        assertRegistered(LAST_ROUND, BASELINE);
    }

    @Test
    void autoJoin_obeysTheSameSeasonRulesAsSigningIn() {
        Season completed = inPlay().toBuilder().completed(true).build();
        Season inSetupMode = inPlay().toBuilder().mainContestId(null).build();
        Season notOpen =
                inPlay().toBuilder().predictionsOpenAt(atNow.plusDays(1)).build();

        assertAutoJoinRefused(completed, new RegistrationError.Completed());
        assertAutoJoinRefused(inSetupMode, new RegistrationError.SeasonInSetupMode());
        assertAutoJoinRefused(notOpen, new RegistrationError.SeasonNotOpen());
    }

    @Test
    void autoJoin_leavesAnExistingTableAlone() {
        SeasonPrediction existing =
                SeasonPrediction.builder().id(UUID.randomUUID()).build();
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(existing));

        assertThat(join(inPlay(), 5).get().prediction()).isSameAs(existing);
        assertThat(registerDefault(inPlay()).get().prediction()).isSameAs(existing);
        assertNothingSaved();
    }

    private Either<RegistrationError, Registration> join(Season season, int round) {
        return useCase.execute(userId, new JoinLockedRoundCommand(season, round));
    }

    private Either<RegistrationError, Registration> registerDefault(Season season) {
        return useCase.execute(userId, new RegisterDefaultTableCommand(season));
    }

    private void assertAutoJoinRefused(Season season, RegistrationError expected) {
        assertThat(join(season, 5).getLeft()).isEqualTo(expected);
        assertThat(registerDefault(season).getLeft()).isEqualTo(expected);
        assertNothingSaved();
    }

    private Season inPlay() {
        return Season.builder()
                .id(seasonId)
                .maxRounds(LAST_ROUND)
                .currentRoundId(roundId)
                .mainContestId(mainContestId)
                .initialRankings(BASELINE)
                .build();
    }

    private Season preSeason() {
        return inPlay().toBuilder()
                .startDate(atNow.toLocalDate().plusDays(1))
                .preSeasonOpensAt(atNow.minusDays(1))
                .predictionsOpenAt(atNow.plusDays(30))
                .build();
    }

    private void givenActive(Season season) {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
    }

    private void givenCurrentRound(int position, boolean locked) {
        when(roundRepo.findById(roundId))
                .thenReturn(Optional.of(
                        Round.builder().id(roundId).position(position).build()));
        when(matchRepo.findByRoundId(roundId))
                .thenReturn(
                        locked
                                ? List.of(Match.builder()
                                        .id(UUID.randomUUID())
                                        .status(MatchStatus.LIVE)
                                        .build())
                                : List.of());
    }

    private void givenStandings(int round) {
        var notPlayed = new StandingsMetadata(0, 0, 0, 0, 0, 0, 0, 0);
        List<StandingsTeamRank> ranks = STANDINGS.stream()
                .map(rank -> new StandingsTeamRank(rank, notPlayed))
                .toList();
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, round))
                .thenReturn(Optional.of(Standings.builder().rankings(ranks).build()));
    }

    private void assertRegistered(int round, List<TeamRank> table) {
        ArgumentCaptor<SeasonPrediction> prediction = ArgumentCaptor.forClass(SeasonPrediction.class);
        verify(predictionRepo).save(prediction.capture());
        assertThat(prediction.getValue()).satisfies(p -> {
            assertThat(p.getUserId()).isEqualTo(userId);
            assertThat(p.getCurrentRankings()).isEqualTo(table);
            assertThat(p.getInitialRankings()).isNull();
            assertThat(p.isSetupAvailable()).isTrue();
            assertThat(p.getSwaps()).isEmpty();
            assertThat(p.getLastSwapAt()).isNull();
            assertThat(p.getAtRoundNumber()).isEqualTo(round);
            assertThat(p.getOpeningCommittedRound()).isEqualTo(round);
        });
        ArgumentCaptor<Entry> entry = ArgumentCaptor.forClass(Entry.class);
        verify(entryRepo).save(entry.capture());
        assertThat(entry.getValue().getContestId()).isEqualTo(mainContestId);
        assertThat(entry.getValue().getJoinedAtRound()).isEqualTo(round);
    }

    private void assertRefused(RegistrationError expected) {
        assertThat(useCase.execute(userId).getLeft()).isEqualTo(expected);
        assertNothingSaved();
    }

    private void assertNothingSaved() {
        verify(predictionRepo, never()).save(any());
        verify(entryRepo, never()).save(any());
    }
}
