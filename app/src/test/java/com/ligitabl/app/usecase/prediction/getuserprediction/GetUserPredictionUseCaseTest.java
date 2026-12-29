package com.ligitabl.app.usecase.prediction.getuserprediction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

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
import com.ligitabl.app.usecase.prediction.shared.PredictionAccessMode;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Competition;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.Season;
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
                .maxRounds(maxRounds)
                .completed(false)
                .initialRankings(baselineRankings)
                .build();
    }

    private void stubActiveSeason(Season season) {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
    }

    /** For the baseline-rankings fallback, reached only by the guest and no-prediction views. */
    private void stubSeasonBaseline(Season season) {
        when(seasonRepo.findById(season.getId())).thenReturn(Optional.of(season));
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
    void guestView_returnsFallbackRankingsWithReadonlyAccessMode() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);

        stubActiveSeason(season);
        stubSeasonBaseline(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 3)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals(PredictionAccessMode.READONLY, data.accessMode());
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
        "0, false, CAN_CREATE_ENTRY, 5",
        "3, false, CAN_CREATE_ENTRY, 5",
        "5, false, CAN_CREATE_ENTRY, 5",
        "0, true, READONLY, 5",
        "5, true, READONLY, 5",
        "6, true, CAN_CREATE_ENTRY, 6",
    })
    void unusedSetup_isOfferedOnTheUsersOwnTable(
            int atRound, boolean locked, PredictionAccessMode expectedMode, int expectedRound) {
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

        assertEquals(expectedMode, data.accessMode());
        assertEquals(expectedRound, data.atRoundNumber());
        assertEquals(ownTable, data.rankings());
        assertFalse(data.hasPreSeasonRegistration());
    }

    // ── hasPreSeasonRegistration wiring ──────────────────────────────────────

    @Test
    void authenticatedCurrentRound_hasPreSeasonRegistration_trueWhenSetUpInPreSeason() {
        OffsetDateTime atNow = OffsetDateTime.now(TestClock.FIXED);
        Season season = createSeason(20).toBuilder()
                .startDate(atNow.toLocalDate().plusDays(1))
                .preSeasonOpensAt(atNow.minusDays(1))
                .predictionsOpenAt(atNow.plusDays(30))
                .build();
        Round round = createRound(5, false, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(0)
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertTrue(result.get().hasPreSeasonRegistration());
    }

    @Test
    void authenticatedCurrentRound_hasPreSeasonRegistration_falseOnceInPlay() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .atRoundNumber(0)
                .build();

        stubActiveSeason(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());
        when(seasonPredictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertFalse(result.get().hasPreSeasonRegistration());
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
        assertEquals(PredictionAccessMode.READONLY, data.accessMode());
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
        assertEquals(PredictionAccessMode.READONLY, data.accessMode());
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
        stubSeasonBaseline(season);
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
        stubSeasonBaseline(season);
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
        stubSeasonBaseline(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forGuest(seasonId, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertEquals("ADVANCED", result.get().roundState());
    }

    // ── No prediction yet ────────────────────────────────────────────────────

    @Test
    void authenticatedNoPrediction_currentRoundOpen_returnsCanCreateEntry() {
        Season season = createSeason(20);
        Round round = createRound(5, false, false);

        stubActiveSeason(season);
        stubSeasonBaseline(season);
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round));
        when(matchRepo.findBySeasonAndRound(seasonId, 5)).thenReturn(Map.of());

        var query = GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, false, null);
        Either<?, UserPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        UserPredictionViewData data = result.get();
        assertEquals(PredictionAccessMode.CAN_CREATE_ENTRY, data.accessMode());
        assertEquals(5, data.atRoundNumber());
        verify(seasonPredictionRepo, never()).save(any());
    }
}
