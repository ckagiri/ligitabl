package com.ligitabl.app.usecase.prediction.getpublicprediction;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ligitabl.app.shared.Either;
import com.ligitabl.app.usecase.shared.season.SeasonPredictionSupport;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.identity.PublicId;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.Standings;
import com.ligitabl.model.domain.league.StandingsMetadata;
import com.ligitabl.model.domain.league.StandingsTeamRank;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.HitDistribution;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.RoundSubmission;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;
import com.ligitabl.model.repo.StandingsRepo;
import com.ligitabl.model.repo.TeamRepo;
import com.ligitabl.model.repo.UserRepo;

@ExtendWith(MockitoExtension.class)
class GetPublicPredictionUseCaseTest {

    @Mock
    private SeasonPredictionSupport seasonPredictionSupport;

    @Mock
    private RoundResultRepo roundResultRepo;

    @Mock
    private StandingsRepo standingsRepo;

    @Mock
    private MatchRepo matchRepo;

    @Mock
    private UserRepo userRepo;

    @Mock
    private TeamRepo teamRepo;

    @Mock
    private EntryRepo entryRepo;

    @Mock
    private RoundSubmissionRepo roundSubmissionRepo;

    private GetPublicPredictionUseCase useCase;

    private UUID seasonId;
    private UUID roundId;
    private UUID userId;
    private String publicId;
    private List<TeamRank> baselineRankings;
    private UUID mainContestId;

    @BeforeEach
    void setUp() {
        useCase = new GetPublicPredictionUseCase(
                seasonPredictionSupport,
                roundResultRepo,
                standingsRepo,
                matchRepo,
                userRepo,
                teamRepo,
                entryRepo,
                roundSubmissionRepo);

        seasonId = UUID.randomUUID();
        roundId = UUID.randomUUID();
        userId = UUID.randomUUID();
        publicId = "T2ADsSc8hQ";
        mainContestId = UUID.randomUUID();
        baselineRankings = List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2));

        // TeamRepo lookups aren't the focus of these tests — no team rows means DTOs fall back to
        // the raw team code for every display field, which is fine for assertions on position/delta.
        lenient().when(teamRepo.findAllByCodes(any())).thenReturn(List.of());
        // Only the current-round/fallback branches fetch matches — historical-round tests never
        // reach this call, so keep it lenient rather than stubbing it everywhere.
        lenient().when(matchRepo.findBySeasonAndRound(any(), anyInt())).thenReturn(Map.of());
    }

    private Season createSeason(int maxRounds) {
        return Season.builder()
                .id(seasonId)
                .currentRoundId(roundId)
                .mainContestId(mainContestId)
                .maxRounds(maxRounds)
                .completed(false)
                .initialRankings(baselineRankings)
                .build();
    }

    private Round createRound(int position, boolean advanced) {
        return Round.builder()
                .id(roundId)
                .seasonId(seasonId)
                .position(position)
                .advanced(advanced)
                .name("Round " + position)
                .slug("round-" + position)
                .build();
    }

    private User createUser() {
        return User.builder()
                .id(userId)
                .publicId(PublicId.create(publicId))
                .displayName("Jane Doe")
                .build();
    }

    /** Stubs season + current-round resolution — every test needs this. */
    private void stubSeasonAndRound(Season season, Round round) {
        when(seasonPredictionSupport.findSeasonById(seasonId)).thenReturn(Optional.of(season));
        when(seasonPredictionSupport.findCurrentRound(season)).thenReturn(Optional.of(round));
    }

    @Test
    void userNotFound_returnsStandingsOnlyFallback() {
        Season season = createSeason(20);
        Round round = createRound(5, false);

        stubSeasonAndRound(season, round);
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.empty());
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        var query = new GetPublicPredictionQuery(publicId, seasonId, null);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        PublicPredictionViewData data = result.get();
        assertFalse(data.userFound());
        assertFalse(data.hasPrediction());
        assertNull(data.targetDisplayName());
        assertEquals(5, data.viewingRound());
        // Fallback rows come straight from the baseline — predicted == actual, delta always 0.
        assertEquals(2, data.rows().size());
        assertTrue(data.rows().stream().allMatch(row -> row.getDelta() == 0));
        // Fallback is still "current round" — matches get fetched even with no prediction.
        verify(matchRepo).findBySeasonAndRound(seasonId, 5);
    }

    @Test
    void malformedPublicId_treatedAsNotFound() {
        Season season = createSeason(20);
        Round round = createRound(5, false);

        stubSeasonAndRound(season, round);
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.empty());

        var query = new GetPublicPredictionQuery("not-a-valid-id!!", seasonId, null);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertFalse(result.get().userFound());
        verify(userRepo, never()).findByPublicId(any());
    }

    @Test
    void preSeasonRegistration_rendersCurrentRankingsAgainstBaseline_withZeroDelta() {
        Season season = createSeason(20);
        Round round = createRound(1, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .initialRankings(null)
                .rankingsRound(0)
                .build();

        stubSeasonAndRound(season, round);
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.of(createUser()));
        when(seasonPredictionSupport.findPrediction(userId, seasonId)).thenReturn(Optional.of(prediction));

        var query = new GetPublicPredictionQuery(publicId, seasonId, null);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        PublicPredictionViewData data = result.get();
        assertTrue(data.userFound());
        assertTrue(data.hasPrediction());
        assertEquals("Jane Doe", data.targetDisplayName());
        assertFalse(data.hasRoundResult());
        assertTrue(data.rows().stream().allMatch(row -> row.getDelta() == 0));
        verify(standingsRepo, never()).findBySeasonAndRoundPosition(any(), anyInt());
    }

    @Test
    void currentRound_showsTheTableItIsScoredOn_whenASetupWasSavedForTheNext() {
        List<TeamRank> forNextRound = List.of(TeamRank.of("LIV", 1), TeamRank.of("ARS", 2));
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(forNextRound)
                .rankingsRound(6)
                .build();
        stubSeasonAndRound(createSeason(20), createRound(5, false));
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.of(createUser()));
        when(seasonPredictionSupport.findPrediction(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundSubmissionRepo.findByUserAndSeasonAndRound(userId, seasonId, 5))
                .thenReturn(Optional.of(
                        RoundSubmission.builder().rankings(baselineRankings).build()));

        var data = useCase.execute(new GetPublicPredictionQuery(publicId, seasonId, null))
                .get();

        assertEquals(
                List.of("ARS", "LIV"),
                data.rows().stream().map(row -> row.getTeamCode()).toList());
    }

    @Test
    void currentInPlayRound_comparesCurrentRankingsAgainstStandings() {
        Season season = createSeason(20);
        Round round = createRound(5, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2)))
                .rankingsRound(1)
                .build();
        Standings standings = Standings.builder()
                .id(UUID.randomUUID())
                .seasonId(seasonId)
                .roundPosition(5)
                .rankings(List.of(
                        new StandingsTeamRank(TeamRank.of("ARS", 3), metadata(61, 25)),
                        new StandingsTeamRank(TeamRank.of("LIV", 2), zeroMetadata())))
                .build();

        stubSeasonAndRound(season, round);
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.of(createUser()));
        when(seasonPredictionSupport.findPrediction(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(standingsRepo.findBySeasonAndRoundPosition(seasonId, 5)).thenReturn(Optional.of(standings));

        var query = new GetPublicPredictionQuery(publicId, seasonId, null);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        PublicPredictionViewData data = result.get();
        assertFalse(data.hasRoundResult());
        assertNull(data.hitDistribution());
        var arsRow = data.rows().stream()
                .filter(r -> r.getTeamCode().equals("ARS"))
                .findFirst()
                .orElseThrow();
        assertEquals(1, arsRow.getPosition());
        assertEquals(3, arsRow.getActualPosition());
        assertEquals(2, arsRow.getDelta());
        var livRow = data.rows().stream()
                .filter(r -> r.getTeamCode().equals("LIV"))
                .findFirst()
                .orElseThrow();
        assertEquals(0, livRow.getDelta());
        // Points/GD ride along with the standings fetch for the comparison-options view.
        assertEquals(61, data.pointsMap().get("ARS"));
        assertEquals(25, data.goalDifferenceMap().get("ARS"));
    }

    @Test
    void historicalScoredRound_mapsResultTeamRanksDirectly() {
        Season season = createSeason(20);
        Round round = createRound(10, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .rankingsRound(1)
                .build();
        RoundResult roundResult = RoundResult.builder()
                .id(UUID.randomUUID())
                .roundSubmissionId(UUID.randomUUID())
                .rankings(List.of(
                        new ResultTeamRank(TeamRank.of("ARS", 1), 1, 0),
                        new ResultTeamRank(TeamRank.of("LIV", 2), 5, 3)))
                .totalScore(197)
                .build();

        stubSeasonAndRound(season, round);
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.of(createUser()));
        when(seasonPredictionSupport.findPrediction(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundResultRepo.findByUserAndSeasonAndRound(userId, seasonId, 8)).thenReturn(Optional.of(roundResult));
        stubJoinedAtRound(1);

        var query = new GetPublicPredictionQuery(publicId, seasonId, 8);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        PublicPredictionViewData data = result.get();
        assertTrue(data.hasRoundResult());
        assertEquals(8, data.viewingRound());
        assertEquals(197, data.totalScore());
        assertEquals(3, data.totalHits());
        assertEquals(1, data.zeroesCount());
        assertEquals(new HitDistribution(1, 0, 1, 0), data.hitDistribution());
        var livRow = data.rows().stream()
                .filter(r -> r.getTeamCode().equals("LIV"))
                .findFirst()
                .orElseThrow();
        assertEquals(5, livRow.getActualPosition());
        assertEquals(3, livRow.getDelta());
        // Historical rounds never need matches/points/GD — not fetched, stay empty.
        verifyNoInteractions(matchRepo);
        assertTrue(data.matches().isEmpty());
        assertTrue(data.pointsMap().isEmpty());
        assertTrue(data.goalDifferenceMap().isEmpty());
    }

    @Test
    void requestedRoundBeforeUserJoined_clampsToMinRound() {
        Season season = createSeason(20);
        Round round = createRound(10, false);
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(baselineRankings)
                .rankingsRound(6)
                .build();
        RoundResult roundResult = RoundResult.builder()
                .id(UUID.randomUUID())
                .roundSubmissionId(UUID.randomUUID())
                .rankings(List.of(new ResultTeamRank(TeamRank.of("ARS", 1), 1, 0)))
                .totalScore(200)
                .build();

        stubSeasonAndRound(season, round);
        when(userRepo.findByPublicId(PublicId.create(publicId))).thenReturn(Optional.of(createUser()));
        when(seasonPredictionSupport.findPrediction(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(roundResultRepo.findByUserAndSeasonAndRound(userId, seasonId, 6)).thenReturn(Optional.of(roundResult));
        stubJoinedAtRound(6);

        // Requested round 2 is before this user joined (round 6) — clamp up to 6, not down.
        var query = new GetPublicPredictionQuery(publicId, seasonId, 2);
        Either<?, PublicPredictionViewData> result = useCase.execute(query);

        assertTrue(result.isRight());
        assertEquals(6, result.get().viewingRound());
    }

    /**
     * The nav floor comes from the main-contest {@code Entry.joinedAtRound}, not
     * {@code SeasonPrediction.rankingsRound}, which moves with every swap.
     */
    private void stubJoinedAtRound(int joinedAtRound) {
        when(entryRepo.findByUserAndContest(userId, mainContestId))
                .thenReturn(Optional.of(Entry.builder()
                        .userId(userId)
                        .contestId(mainContestId)
                        .joinedAtRound(joinedAtRound)
                        .build()));
    }

    private static StandingsMetadata zeroMetadata() {
        return metadata(0, 0);
    }

    private static StandingsMetadata metadata(int points, int gd) {
        return StandingsMetadata.builder()
                .played(0)
                .won(0)
                .drawn(0)
                .lost(0)
                .points(points)
                .gf(Math.max(gd, 0))
                .ga(Math.max(-gd, 0))
                .gd(gd)
                .build();
    }
}
