package com.ligitabl.app.usecase.prediction.preseasonswap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.shared.Either;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.makeswap.SwapError;
import com.ligitabl.app.usecase.prediction.shared.SwapHelper;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PreSeasonSwapUseCaseTest {

    private static final List<TeamRank> TABLE =
            List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3));

    private final Instant now = TestCalendar.MID_SEASON;
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final OffsetDateTime today = now.atOffset(ZoneOffset.UTC);
    private final UUID userId = UUID.randomUUID();

    @Mock
    private SeasonRepo seasonRepo;

    @Mock
    private RoundRepo roundRepo;

    @Mock
    private SeasonPredictionRepo predictionRepo;

    @Mock
    private RoundSupport roundSupport;

    private PreSeasonSwapUseCase useCase;

    private final Season preSeason = Season.builder()
            .id(UUID.randomUUID())
            .mainContestId(UUID.randomUUID())
            .maxRounds(38)
            .initialRankings(TABLE)
            .startDate(today.toLocalDate().plusDays(10))
            .endDate(today.toLocalDate().plusDays(280))
            .preSeasonOpensAt(today.minusDays(5))
            .predictionsOpenAt(today.plusDays(10))
            .build();

    @BeforeEach
    void setUp() {
        CompetitionDefaults defaults = new CompetitionDefaults("premier-league");
        useCase = new PreSeasonSwapUseCase(
                predictionRepo,
                clock,
                new SwapHelper(defaults, seasonRepo, roundRepo, predictionRepo, roundSupport, clock));
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));
        given(preSeason);
        givenPrediction(p -> p);
    }

    @Test
    void changesBothTablesAndNothingElseButTheCooldown() {
        SeasonPrediction saved = swap("ars", "MCI").get();

        assertThat(saved.getCurrentRankings())
                .extracting(TeamRank::getCode, TeamRank::getPosition)
                .containsExactlyInAnyOrder(tuple("MCI", 1), tuple("LIV", 2), tuple("ARS", 3));
        assertThat(saved.getInitialRankings()).isEqualTo(saved.getCurrentRankings());
        assertThat(saved.getLastSwapAt()).isEqualTo(now);
        assertThat(saved.getSwaps()).isEmpty();
        assertThat(saved.getRankingsRound()).isZero();
        assertThat(saved.getOpeningCommittedRound()).isZero();
    }

    @Test
    void doesNotLookAtTheRounds() {
        assertThat(swap("ARS", "LIV").isRight()).isTrue();

        verifyNoInteractions(roundRepo, roundSupport);
    }

    @Test
    void waitsForTheCooldown() {
        givenPrediction(
                p -> p.toBuilder().lastSwapAt(now.minus(Duration.ofHours(23))).build());

        assertRefused(swap("ARS", "LIV"), new SwapError.CooldownActive(now.plus(Duration.ofHours(1)), 1.0));
    }

    @Test
    void theSetupComesFirst() {
        givenPrediction(p -> p.toBuilder().setupAvailable(true).build());

        assertRefused(swap("ARS", "LIV"), new SwapError.UseSetupFirst());
    }

    @Test
    void refusesOncePredictionsOpen() {
        given(preSeason.toBuilder()
                .startDate(today.toLocalDate().minusDays(1))
                .predictionsOpenAt(today.minusDays(1))
                .build());

        assertRefused(swap("ARS", "LIV"), new SwapError.PreSeasonOver());
    }

    @Test
    void refusesBeforePreSeasonOpens() {
        given(preSeason.toBuilder().preSeasonOpensAt(today.plusDays(1)).build());

        assertRefused(swap("ARS", "LIV"), new SwapError.SeasonNotInPlay(preSeason.getId()));
    }

    @Test
    void refusesInSetupMode() {
        given(preSeason.toBuilder().mainContestId(null).build());

        assertRefused(swap("ARS", "LIV"), new SwapError.SeasonInSetupMode());
    }

    @Test
    void refusesATeamOutsideTheSeason() {
        assertRefused(swap("ARS", "XYZ"), new SwapError.InvalidTeamCode("XYZ"));
    }

    @Test
    void refusesAPlayerWithoutATable() {
        when(predictionRepo.findByUserAndSeason(userId, preSeason.getId())).thenReturn(Optional.empty());

        assertRefused(swap("ARS", "LIV"), new SwapError.NoPredictionFound(userId, preSeason.getId()));
    }

    private void assertRefused(Either<SwapError, SeasonPrediction> result, SwapError expected) {
        assertThat(result.isLeft()).isTrue();
        assertThat(result.getLeft()).isEqualTo(expected);
        verify(predictionRepo, never()).save(any());
    }

    private Either<SwapError, SeasonPrediction> swap(String teamA, String teamB) {
        return useCase.execute(userId, new SwapCommand(teamA, teamB));
    }

    private void given(Season season) {
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
    }

    /** A player who saved their setup two days ago. */
    private void givenPrediction(UnaryOperator<SeasonPrediction> change) {
        SeasonPrediction setUp = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(preSeason.getId())
                .initialRankings(TABLE)
                .currentRankings(TABLE)
                .swaps(new ArrayList<>())
                .lastSwapAt(now.minus(Duration.ofDays(2)))
                .build();
        when(predictionRepo.findByUserAndSeason(userId, preSeason.getId()))
                .thenReturn(Optional.of(change.apply(setUp)));
    }
}
