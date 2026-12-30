package com.ligitabl.app.usecase.prediction.getuserprediction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jooq.exception.DataAccessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.shared.errors.ConflictError;
import com.ligitabl.app.shared.errors.NotFoundError;
import com.ligitabl.app.testsupport.TestClock;
import com.ligitabl.app.usecase.prediction.shared.EditMode;
import com.ligitabl.app.usecase.prediction.shared.PreviewRankingsSupport;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.Standings;
import com.ligitabl.model.domain.league.StandingsMetadata;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.CompetitionRepo;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

@ExtendWith(MockitoExtension.class)
class GetUserPredictionUseCaseTest {

    private final CompetitionDefaults competitionDefaults = new CompetitionDefaults("premier-league");

    @Mock
    private CompetitionRepo competitionRepo;

    @Mock
    private SeasonPredictionRepo seasonPredictionRepo;

    @Mock
    private SeasonRepo seasonRepo;

    @Mock
    private RoundRepo roundRepo;

    @Mock
    private RoundResultRepo roundResultRepo;

    @Mock
    private StandingsRepo standingsRepo;

    @Mock
    private MatchRepo matchRepo;

    @Mock
    private EntryRepo entryRepo;

    @Mock
    private HierarchyValidator hierarchyValidator;

    private GetUserPredictionUseCase useCase;

    private UUID seasonId;
    private UUID roundId;
    private UUID userId;
    private List<TeamRank> baselineRankings;

    @BeforeEach
    void setUp() {
        useCase = new GetUserPredictionUseCase(
                competitionDefaults,
                competitionRepo,
                seasonPredictionRepo,
                seasonRepo,
                roundRepo,
                roundResultRepo,
                standingsRepo,
                matchRepo,
                entryRepo,
                new PreviewRankingsSupport(seasonRepo, standingsRepo),
                new RoundSupport(roundRepo, matchRepo, hierarchyValidator, competitionDefaults, TestClock.FIXED),
                TestClock.FIXED);

        seasonId = UUID.randomUUID();
        roundId = UUID.randomUUID();
        userId = UUID.randomUUID();
        baselineRankings = List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2));
    }

    private Season createSeason(int maxRounds) {
        return Season.builder()
                .id(seasonId)
                .currentRoundId(roundId)
                .mainContestId(UUID.randomUUID())
                .maxRounds(maxRounds)
                .completed(false)
                .initialRankings(baselineRankings)
                .build();
    }

    private void stubActiveSeason(Season season) {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
    }

    private Round createRound(int position, boolean finalized, boolean advanced) {
        return Round.builder()
                .id(roundId)
                .seasonId(seasonId)
                .position(position)
                .finalized(finalized)
                .advanced(advanced)
                .name("Round " + position)
                .slug("round-" + position)
                .build();
    }

    // ── Guest view ──────────────────────────────────────────────────────────

    @Test
    void guestView_returnsFallbackRankingsWithNothingToSubmit() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 3)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals(EditMode.NONE, data.editMode());
        assertTrue(data.isGuest());
        assertEquals(baselineRankings, data.rankings());
    }

    // ── Matches fetched exactly once ───────────────────────────────────────

    @Test
    void authenticatedCurrentRound_fetchesMatchesExactlyOnce() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(1)
                .build();
        // findBySeasonAndRound keys matches by team code — the same match appears under both
        // ARS and LIV, with homeTeam/awayTeam NOT loaded, exactly like the real (team-less) finder.
        Match match = Match.builder()
                .id(UUID.randomUUID())
                .status(MatchStatus.SCHEDULED)
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5))
                .thenReturn(Map.of("ARS", List.of(match), "LIV", List.of(match)));
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        verify(matchRepo, times(1)).findBySeasonAndRound(seasonId, 5);
        verify(matchRepo, never()).findByRoundId(any());
    }

    // ── One-time setup ───────────────────────────────────────────────────────

    @ParameterizedTest(name = "at round {0}, current round locked={1}")
    @CsvSource({
        "0, false, SETUP, 5",
        "3, false, SETUP, 5",
        "5, false, SETUP, 5",
        "0, true, NONE, 5",
        "5, true, NONE, 5",
        "6, true, SETUP, 6",
    })
    void unusedSetup_isOfferedOnTheUsersOwnTable(
            int atRound, boolean locked, EditMode expectedMode, int expectedRound) {
        Season season = createSeason(20);
        Match match = Match.builder()
                .id(UUID.randomUUID())
                .status(locked ? MatchStatus.LIVE : MatchStatus.SCHEDULED)
                .build();
        List<TeamRank> ownTable = List.of(TeamRank.of("LIV", 1), TeamRank.of("ARS", 2));
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(ownTable)
                .atRoundNumber(atRound)
                .setupAvailable(true)
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(createRound(5, false, false)));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of("ARS", List.of(match)));
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        UserPredictionViewData data = useCase.execute(
                        GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null))
                .get();

        assertEquals(expectedMode, data.editMode());
        assertEquals(expectedRound, data.atRoundNumber());
        assertEquals(ownTable, data.rankings());
    }

    // ── What the page allows in each state ───────────────────────────────────

    /** Round 5 is current, and round 6 is open. */
    @ParameterizedTest(name = "setup unused={0}, at round {1}, swapped {2}h ago, locked={3}, max rounds {4}")
    @CsvSource({
        // unused, at, hoursAgo, locked, maxRounds | mode,    rearrange, cooldown h, free,  waiting
        "true,     5,  ,         false,  20,         SETUP,   true,      ,           false, false",
        "true,     5,  ,         true,   20,         NONE,    false,     ,           false, true",
        "true,     5,  ,         true,   5,          NONE,    false,     ,           false, false",
        "true,     6,  ,         true,   20,         SETUP,   true,      ,           false, false",
        "false,    5,  ,         false,  20,         REGULAR, true,      ,           true,  false",
        "false,    5,  1,        false,  20,         NONE,    true,      23,         false, false",
        "false,    5,  25,       false,  20,         REGULAR, true,      ,           false, false",
        "false,    4,  1,        false,  20,         OPENING, true,      ,           false, false",
        "false,    4,  25,       true,   20,         NONE,    true,      ,           false, false",
        "false,    4,  25,       true,   5,          NONE,    false,     ,           false, false",
        "false,    6,  1,        true,   20,         NONE,    true,      23,         false, false",
        "false,    6,  25,       true,   20,         REGULAR, true,      ,           false, false",
    })
    void currentRound_saysWhatCanBeDone(
            boolean setupUnused,
            int atRound,
            Integer hoursAgo,
            boolean locked,
            int maxRounds,
            EditMode mode,
            boolean canRearrange,
            Integer cooldownHours,
            boolean nextSwapFree,
            boolean setupWaiting) {
        stubActiveSeason(createSeason(maxRounds));
        stubCurrentRound(5, locked);
        lenient()
                .when(roundRepo.findBySeasonIdAndPosition(seasonId, 6))
                .thenReturn(Optional.of(createRound(6, false, false).toBuilder()
                        .id(UUID.randomUUID())
                        .build()));
        stubPrediction(prediction(atRound).toBuilder()
                .openingCommittedRound(atRound)
                .setupAvailable(setupUnused)
                .lastSwapAt(hoursAgo == null ? null : TestClock.FIXED.instant().minus(Duration.ofHours(hoursAgo)))
                .build());

        UserPredictionViewData data = viewCurrentRound();

        assertEquals(mode, data.editMode());
        assertEquals(canRearrange, data.canRearrange());
        assertEquals(cooldownHours == null ? null : Duration.ofHours(cooldownHours), data.cooldownRemaining());
        assertEquals(nextSwapFree, data.nextSwapFree());
        assertEquals(setupWaiting, data.setupWaiting());
    }

    @ParameterizedTest(name = "setup unused={0}, round locked={1}, last swap {2}h ago")
    @CsvSource({
        "true,  false, , SETUP, ",
        "true,  true,  , SETUP, ",
        "false, false, 25, PRE_SEASON_SWAP, ",
        "false, true,  25, PRE_SEASON_SWAP, ",
        "false, false, 1, NONE, 23",
    })
    void preSeason_takesTheSetupAndThenOneSwapADay(
            boolean setupUnused, boolean locked, Integer swappedHoursAgo, EditMode expected, Integer hoursLeft) {
        OffsetDateTime atNow = OffsetDateTime.now(TestClock.FIXED);
        stubActiveSeason(createSeason(20).toBuilder()
                .startDate(atNow.toLocalDate().plusDays(1))
                .preSeasonOpensAt(atNow.minusDays(1))
                .predictionsOpenAt(atNow.plusDays(30))
                .build());
        stubCurrentRound(1, locked);
        stubPrediction(prediction(0).toBuilder()
                .setupAvailable(setupUnused)
                .lastSwapAt(
                        swappedHoursAgo == null
                                ? null
                                : atNow.minusHours(swappedHoursAgo).toInstant())
                .build());

        UserPredictionViewData data = viewCurrentRound();

        assertEquals(expected, data.editMode());
        assertEquals(hoursLeft == null ? null : Duration.ofHours(hoursLeft), data.cooldownRemaining());
        assertTrue(data.canRearrange());
        assertFalse(data.nextSwapFree());
        assertFalse(data.setupWaiting());
    }

    // ── Latest standings, to start the setup from ────────────────────────────

    @Test
    void setup_offersStandingsThatDifferFromTheTableTheyJoinedWith() {
        stubActiveSeason(createSeason(20));
        stubCurrentRound(9, false);
        stubPrediction(prediction(5).toBuilder().setupAvailable(true).build());
        stubStandings(7, "LIV", "ARS");

        var latest = viewCurrentRound().latestStandings();

        assertEquals(7, latest.round());
        assertEquals(
                List.of("LIV", "ARS"),
                latest.rankings().stream().map(TeamRank::getCode).toList());
    }

    @Test
    void setup_offersNoStandingsWhenTheyMatchTheTable() {
        stubActiveSeason(createSeason(20));
        stubCurrentRound(9, false);
        stubPrediction(prediction(9).toBuilder().setupAvailable(true).build());
        stubStandings(7, "ARS", "LIV");

        assertNull(viewCurrentRound().latestStandings());
    }

    @Test
    void setup_offersNoStandingsBeforeThereAreAny() {
        stubActiveSeason(createSeason(20));
        stubCurrentRound(2, false);
        stubPrediction(prediction(0).toBuilder()
                .setupAvailable(true)
                .currentRankings(List.of(TeamRank.of("LIV", 1), TeamRank.of("ARS", 2)))
                .build());

        assertNull(viewCurrentRound().latestStandings());
    }

    @Test
    void usedSetup_offersNoStandings() {
        stubActiveSeason(createSeason(20));
        stubCurrentRound(9, false);
        stubPrediction(prediction(9));

        assertNull(viewCurrentRound().latestStandings());
        verify(standingsRepo, never()).findBySeasonAndRoundPosition(seasonId, 7);
    }

    private SeasonPrediction prediction(int atRound) {
        return SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(atRound)
                .build();
    }

    private void stubCurrentRound(int position, boolean locked) {
        Match match = Match.builder()
                .id(UUID.randomUUID())
                .status(locked ? MatchStatus.LIVE : MatchStatus.SCHEDULED)
                .build();
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(createRound(position, false, false)));
        when(matchRepo.findBySeasonAndRound(seasonId, position)).thenReturn(Map.of("ARS", List.of(match)));
    }

    private void stubPrediction(SeasonPrediction prediction) {
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
    }

    private void stubStandings(int round, String first, String second) {
        // Lenient: the view also looks up the current round's own standings.
        lenient()
                .when(standingsRepo.findBySeasonAndRoundPosition(seasonId, round))
                .thenReturn(Optional.of(Standings.builder()
                        .seasonId(seasonId)
                        .roundPosition(round)
                        .rankings(List.of(standing(first, 1), standing(second, 2)))
                        .build()));
    }

    private static StandingsTeamRank standing(String code, int position) {
        return StandingsTeamRank.builder()
                .ranking(TeamRank.of(code, position))
                .metadata(StandingsMetadata.builder().build())
                .build();
    }

    private UserPredictionViewData viewCurrentRound() {
        return useCase.execute(GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null))
                .get();
    }

    // ── Historical round (genuinely past) ──────────────────────────────────

    @Test
    void authenticatedHistoricalRound_withRoundResult_returnsHistoricalView() {
        Season season = createSeason(20);
        Round currentRound = createRound(10, false, false);
        Round viewingRoundEntity = Round.builder()
                .id(UUID.randomUUID())
                .seasonId(seasonId)
                .position(8)
                .finalized(true)
                .advanced(true)
                .name("Round 8")
                .slug("round-8")
                .build();
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(1)
                .build();
        RoundResult roundResult = RoundResult.builder()
                .id(UUID.randomUUID())
                .roundSubmissionId(UUID.randomUUID())
                .rankings(List.of(new ResultTeamRank(TeamRank.of("ARS", 1), 1, 0)))
                .totalScore(42)
                .build();
        Competition competition = Competition.builder()
                .id(UUID.randomUUID())
                .name("Premier League")
                .code("PL")
                .phases(List.of(RoundSpan.builder()
                        .code("s1")
                        .name("Sprint 1")
                        .from(1)
                        .to(10)
                        .type(PhaseType.SPRINT)
                        .build()))
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(currentRound));
        when(roundRepo.findBySeasonIdAndPosition(seasonId, 8)).thenReturn(Optional.of(viewingRoundEntity));
        when(matchRepo.findBySeasonAndRound(seasonId, 10)).thenReturn(Map.of());
        when(matchRepo.findByRoundId(viewingRoundEntity.getId())).thenReturn(List.of());
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundResultRepo.findByUserAndRound(userId, 8)).thenReturn(Optional.of(roundResult));
        when(competitionRepo.findBySlug("premier-league")).thenReturn(Optional.of(competition));
        when(roundResultRepo.findByUserAndSeasonAndRoundPositionRange(eq(userId), eq(seasonId), anyInt(), eq(8)))
                .thenReturn(List.of(roundResult));

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, 8);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals(EditMode.NONE, data.editMode());
        assertSame(roundResult, data.roundResult());
        assertEquals(42, data.seasonBestScore());
        assertEquals(Map.of(), data.matches());
    }

    // ── Last round advanced while still "current" ──────────────────────────

    @Test
    void authenticatedCurrentRound_lastRoundAdvanced_withRoundResult_rendersAsHistorical() {
        Season season = createSeason(10);
        Round round = createRound(10, true, true); // finalized + advanced, still season.currentRoundId
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(1)
                .build();
        RoundResult roundResult = RoundResult.builder()
                .id(UUID.randomUUID())
                .roundSubmissionId(UUID.randomUUID())
                .rankings(List.of(new ResultTeamRank(TeamRank.of("ARS", 1), 1, 0)))
                .totalScore(77)
                .build();
        Competition competition = Competition.builder()
                .id(UUID.randomUUID())
                .name("Premier League")
                .code("PL")
                .phases(List.of(RoundSpan.builder()
                        .code("s1")
                        .name("Sprint 1")
                        .from(1)
                        .to(10)
                        .type(PhaseType.SPRINT)
                        .build()))
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 10)).thenReturn(Map.of());
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundResultRepo.findByUserAndRound(userId, 10)).thenReturn(Optional.of(roundResult));
        when(competitionRepo.findBySlug("premier-league")).thenReturn(Optional.of(competition));
        when(roundResultRepo.findByUserAndSeasonAndRoundPositionRange(eq(userId), eq(seasonId), anyInt(), eq(10)))
                .thenReturn(List.of(roundResult));

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals("ADVANCED", data.roundState());
        assertSame(roundResult, data.roundResult());
        assertEquals(EditMode.NONE, data.editMode());
        // Never fell through to the live-prediction path
        verify(standingsRepo, never()).findBySeasonAndRoundPosition(seasonId, 10);
    }

    @Test
    void authenticatedCurrentRound_lastRoundAdvanced_missingRoundResult_throws() {
        Season season = createSeason(10);
        Round round = createRound(10, true, true);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(1)
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 10)).thenReturn(Map.of());
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundResultRepo.findByUserAndRound(userId, 10)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null);
        var result = useCase.execute(query);

        assertInstanceOf(NotFoundError.class, result.getLeft());
    }

    @Test
    void noActiveSeason_isAConflict() {
        when(seasonRepo.findActiveSeason(any(String.class))).thenReturn(Optional.empty());

        var result = useCase.execute(GetUserPredictionQuery.forGuest(UUID.randomUUID(), null));

        assertInstanceOf(ConflictError.class, result.getLeft());
    }

    @Test
    void databaseFailure_isThrownNotReturned() {
        when(seasonRepo.findActiveSeason(any(String.class)))
                .thenThrow(new DataAccessException("SQL [select secret_column]"));
        var query = GetUserPredictionQuery.forGuest(UUID.randomUUID(), null);

        assertThrows(DataAccessException.class, () -> useCase.execute(query));
    }

    // ── seasonCompleted derivation: from round state, not Season.completed ─────

    @Test
    void seasonCompleted_trueWhenLastRoundAdvanced_regardlessOfSeasonCompletedFlag() {
        Season season = createSeason(5);
        // admin hasn't completed the season — irrelevant to the new derivation
        season = season.toBuilder().completed(false).build();
        Round round = createRound(5, true, true); // finalized + advanced, last round

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertTrue(result.get().seasonCompleted());
    }

    @Test
    void seasonCompleted_falseWhenCurrentRoundNotAdvanced_evenIfSeasonCompletedFlagIsTrue() {
        Season season = createSeason(20);
        // Season.completed is admin-set and not authoritative.
        season = season.toBuilder().completed(true).build();
        Round round = createRound(5, false, false); // not the last round, not advanced

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertFalse(result.get().seasonCompleted());
    }

    // ── resolveRoundStatus: advanced takes precedence over finalized ───────

    @Test
    void roundState_prefersAdvancedOverFinalized_whenBothFlagsSet() {
        Season season = createSeason(20);
        Round round = createRound(5, true, true); // both finalized and advanced

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertEquals("ADVANCED", result.get().roundState());
    }

    // ── No prediction yet ────────────────────────────────────────────────────

    @Test
    void authenticatedNoPrediction_currentRoundOpen_offersTheSetup() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, false, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals(EditMode.SETUP, data.editMode());
        assertEquals(5, data.atRoundNumber());
        verify(seasonPredictionRepo, never()).save(any());
    }
}
