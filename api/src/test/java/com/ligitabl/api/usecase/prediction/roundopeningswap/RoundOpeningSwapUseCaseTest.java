package com.ligitabl.api.usecase.prediction.roundopeningswap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.ligitabl.api.config.CompetitionDefaults;
import com.ligitabl.api.testsupport.TestCalendar;
import com.ligitabl.api.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.api.usecase.prediction.makeswap.SwapError;
import com.ligitabl.api.usecase.prediction.shared.SwapHelper;
import com.ligitabl.api.usecase.round.shared.RoundSupport;
import com.ligitabl.api.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;

@ExtendWith(MockitoExtension.class)
class RoundOpeningSwapUseCaseTest {

    private final CompetitionDefaults competitionDefaults = new CompetitionDefaults("premier-league");

    @Mock
    private SeasonPredictionRepo predictionRepo;

    @Mock
    private SeasonRepo seasonRepo;

    @Mock
    private RoundRepo roundRepo;

    @Mock
    private MatchRepo matchRepo;

    @Mock
    private HierarchyValidator hierarchyValidator;

    /** A real frozen clock, not a mock: a mock needs {@code lenient()} stubbing for paths that return early. */
    private final Instant now = TestCalendar.MID_SEASON;

    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);

    private RoundOpeningSwapUseCase useCase;

    private UUID userId;
    private UUID seasonId;
    private UUID roundId;

    private Season season;
    private Round round;
    private SeasonPrediction prediction;

    @BeforeEach
    void setUp() {

        userId = UUID.randomUUID();
        seasonId = UUID.randomUUID();
        roundId = UUID.randomUUID();

        season = createSeason();
        round = createRound(5);
        prediction = createPrediction();

        useCase = new RoundOpeningSwapUseCase(
                predictionRepo,
                clock,
                new SwapHelper(
                        competitionDefaults,
                        seasonRepo,
                        roundRepo,
                        predictionRepo,
                        new RoundSupport(roundRepo, matchRepo, hierarchyValidator, competitionDefaults, clock),
                        clock));
    }

    // ── Happy path ────────────────────────────────────────────────────────────

    @Test
    void shouldApplySingleSwap_whenOpeningWindowAvailable() {
        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
        var swapResult = result.get();
        assertTrue(swapResult.success());
        assertEquals(1, swapResult.swapsApplied());

        verify(predictionRepo)
                .save(argThat(p -> p.getOpeningCommittedRound() == round.getPosition()
                        && now.equals(p.getLastSwapAt())
                        && p.getCurrentRankings().stream()
                                .anyMatch(t -> t.getCode().equals("ARS") && t.getPosition() == 2)
                        && p.getCurrentRankings().stream()
                                .anyMatch(t -> t.getCode().equals("LIV") && t.getPosition() == 1)));
    }

    @Test
    void shouldUpdateAtRoundNumber_toRoundPosition() {
        // stale, distinct from the round being opened
        prediction =
                prediction.toBuilder().atRoundNumber(round.getPosition() - 1).build();
        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
        verify(predictionRepo).save(argThat(p -> p.getAtRoundNumber() == round.getPosition()));
    }

    @Test
    void shouldApplyMultipleSwaps_upToTwo() {
        var command =
                new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV"), new SwapCommand("MCI", "CHE")));

        season = createSeasonWithRankings(
                List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3), TeamRank.of("CHE", 4)));
        prediction = createPredictionWithRankings(
                List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3), TeamRank.of("CHE", 4)));

        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId())).thenReturn(List.of());
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
        assertEquals(2, result.get().swapsApplied());
    }

    @Test
    void shouldCommitOpeningWindow_andSetLastSwapAt() {
        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        useCase.execute(userId, command);

        verify(predictionRepo)
                .save(argThat(
                        p -> p.getOpeningCommittedRound() == round.getPosition() && now.equals(p.getLastSwapAt())));
    }

    @Test
    void shouldNormaliseTeamCodes_toLowerOrUpperCase() {
        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ars", "liv")));

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
    }

    // ── Guard: season ─────────────────────────────────────────────────────────

    @Test
    void shouldReject_whenSeasonCompleted() {
        season = season.toBuilder().completed(true).build();
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.SeasonCompleted.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenSeasonNotFound() {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.empty());

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.SeasonNotFound.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenSeasonInSetupMode() {
        season.enterSetupMode();
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.SeasonInSetupMode.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    // ── Guard: round state ────────────────────────────────────────────────────

    @Test
    void shouldReject_whenRoundNotOpen() {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId()))
                .thenReturn(List.of(Match.builder().status(MatchStatus.LIVE).build()));
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.RoundNotOpen.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenLastRoundFinalized() {
        season = season.toBuilder().maxRounds(5).build();
        round = round.toBuilder().finalized(true).build();

        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.RoundNotOpen.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenLastRoundAdvanced() {
        season = season.toBuilder().maxRounds(5).build();
        round = round.toBuilder().finalized(true).advanced(true).build();

        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.RoundNotOpen.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    // ── Guard: opening window ─────────────────────────────────────────────────

    @Test
    void shouldReject_whenOpeningAlreadyUsedThisRound() {
        // already committed
        prediction = prediction.toBuilder()
                .openingCommittedRound(round.getPosition())
                .build();

        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId())).thenReturn(List.of());
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        var error = assertInstanceOf(SwapError.OpeningAlreadyUsed.class, result.getLeft());
        assertEquals(round.getPosition(), error.round());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldAllow_whenOpeningCommittedRoundIsFromPreviousRound() {
        // previous round
        prediction = prediction.toBuilder()
                .openingCommittedRound(round.getPosition() - 1)
                .build();

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
    }

    // ── Guard: batch size ─────────────────────────────────────────────────────

    @Test
    void shouldReject_whenBatchIsEmpty() {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId())).thenReturn(List.of());
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));

        var command = new RoundOpeningSwapCommand(List.of());
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.BatchSizeInvalid.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenBatchExceedsTwo() {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId())).thenReturn(List.of());
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));

        var command = new RoundOpeningSwapCommand(List.of(
                new SwapCommand("ARS", "LIV"),
                new SwapCommand("ARS", "LIV"),
                new SwapCommand("ARS", "LIV"))); // 3 swaps
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        var error = assertInstanceOf(SwapError.BatchSizeInvalid.class, result.getLeft());
        assertEquals(3, error.size());
        verify(predictionRepo, never()).save(any());
    }

    // ── Guard: team validation ────────────────────────────────────────────────

    @Test
    void shouldReject_whenTeamCodeNotInSeason() {
        stubHappyPath();

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("XYZ", "LIV")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        var error = assertInstanceOf(SwapError.InvalidTeamCode.class, result.getLeft());
        assertEquals("XYZ", error.code());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenASwapInTheBatchRepeatsOneTeam() {
        stubHappyPath();

        var command =
                new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV"), new SwapCommand("MCI", "MCI")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.SameTeam.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_whenATeamCodeIsMissing() {
        stubHappyPath();

        var command = new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", null)));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.MissingTeamCode.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    @Test
    void shouldReject_onFirstInvalidCode_inBatch() {
        stubHappyPath();

        // First swap is valid, second has a bad code
        var command =
                new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV"), new SwapCommand("ARS", "BAD")));
        var result = useCase.execute(userId, command);

        assertTrue(result.isLeft());
        assertInstanceOf(SwapError.InvalidTeamCode.class, result.getLeft());
        verify(predictionRepo, never()).save(any());
    }

    // ── Swap mechanics ────────────────────────────────────────────────────────

    @Test
    void shouldRecordEachSwapAsSwapChange() {
        var command = new RoundOpeningSwapCommand(List.of(
                new SwapCommand("ARS", "LIV"),
                new SwapCommand("MCI", "ARS"))); // second swap uses ARS at its new position

        stubHappyPath();
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));

        var result = useCase.execute(userId, command);

        assertTrue(result.isRight());
        var saved = result.get().updatedPrediction();
        // 2 swaps in the opening batch → 1 RoundSwap with 2 changes
        assertFalse(saved.getSwaps().isEmpty());
        var roundSwap = saved.getSwaps().stream()
                .filter(rs -> rs.getRound() == round.getPosition())
                .findFirst();
        assertTrue(roundSwap.isPresent());
        assertEquals(2, roundSwap.get().getChanges().size());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void stubHappyPath() {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(season.getCurrentRoundId())).thenReturn(Optional.of(round));
        when(matchRepo.findByRoundId(round.getId())).thenReturn(List.of());
        when(predictionRepo.findByUserAndSeason(userId, seasonId)).thenReturn(Optional.of(prediction));
    }

    private Season createSeason() {
        return createSeasonWithRankings(List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3)));
    }

    private Season createSeasonWithRankings(List<TeamRank> rankings) {
        return Season.builder()
                .id(seasonId)
                .currentRoundId(roundId)
                .completed(false)
                .initialRankings(rankings)
                .mainContestId(UUID.randomUUID())
                .build();
    }

    private Round createRound(int position) {
        return Round.builder()
                .id(roundId)
                .seasonId(seasonId)
                .position(position)
                .finalized(false)
                .name("Round " + position)
                .slug("round-" + position)
                .build();
    }

    private SeasonPrediction createPrediction() {
        return createPredictionWithRankings(
                List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3)));
    }

    private SeasonPrediction createPredictionWithRankings(List<TeamRank> rankings) {
        return SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .initialRankings(rankings)
                .currentRankings(new ArrayList<>(rankings))
                .swaps(new ArrayList<>())
                .lastSwapAt(now.minusSeconds(86400 * 2)) // cooldown long expired
                .openingCommittedRound(0) // opening not yet used this season
                // Entered in an *earlier* round. The opening window is for a table carried into a
                // round, never the round the user arrived in.
                .atRoundNumber(round != null ? round.getPosition() - 1 : 4)
                .build();
    }
}
