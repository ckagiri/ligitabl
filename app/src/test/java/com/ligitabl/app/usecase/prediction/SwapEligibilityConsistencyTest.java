package com.ligitabl.app.usecase.prediction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.app.usecase.prediction.getprediction.GetPredictionUseCase;
import com.ligitabl.app.usecase.prediction.getprediction.PredictionRankEnricher;
import com.ligitabl.app.usecase.prediction.getuserprediction.GetUserPredictionQuery;
import com.ligitabl.app.usecase.prediction.getuserprediction.GetUserPredictionUseCase;
import com.ligitabl.app.usecase.prediction.makeswap.MakeSwapUseCase;
import com.ligitabl.app.usecase.prediction.makeswap.SwapCommand;
import com.ligitabl.app.usecase.prediction.preseasonswap.PreSeasonSwapUseCase;
import com.ligitabl.app.usecase.prediction.roundopeningswap.RoundOpeningSwapCommand;
import com.ligitabl.app.usecase.prediction.roundopeningswap.RoundOpeningSwapUseCase;
import com.ligitabl.app.usecase.prediction.shared.PreviewRankingsSupport;
import com.ligitabl.app.usecase.prediction.shared.SwapHelper;
import com.ligitabl.app.usecase.round.shared.RoundSupport;
import com.ligitabl.app.usecase.shared.HierarchyValidator;
import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.CompetitionRepo;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;
import com.ligitabl.model.repo.SeasonRepo;
import com.ligitabl.model.repo.StandingsRepo;

/**
 * The places that ask "can this user swap?" all answer from {@code SeasonPrediction}'s
 * eligibility. This pins them to one another for the same prediction state: REST {@code can_swap}
 * matches {@code /swap}, and the page's edit mode names a swap exactly when that swap would succeed.
 *
 * <p>Columns: {@code MakeSwapUseCase}, {@code RoundOpeningSwapUseCase}, the prediction page's
 * edit mode ({@code GetUserPredictionUseCase}) and REST {@code can_swap}
 * ({@code GetPredictionUseCase}), whose own edit mode must be the page's. A rejection is the {@code SwapError} or blocked reason.
 *
 * <p>While the setup is unused neither swap is allowed, and the page offers the setup instead if the
 * round the user plays next is open. When both swaps are allowed the page offers the regular one.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SwapEligibilityConsistencyTest {

    private static final int N = 10;

    private final CompetitionDefaults competitionDefaults = new CompetitionDefaults("premier-league");
    private final Instant now = TestCalendar.MID_SEASON;
    private final Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    private final List<TeamRank> rankings = List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2));

    @Mock
    private SeasonRepo seasonRepo;

    @Mock
    private RoundRepo roundRepo;

    @Mock
    private MatchRepo matchRepo;

    @Mock
    private SeasonPredictionRepo predictionRepo;

    @Mock
    private HierarchyValidator hierarchyValidator;

    @Mock
    private CompetitionRepo competitionRepo;

    @Mock
    private RoundResultRepo roundResultRepo;

    @Mock
    private StandingsRepo standingsRepo;

    @Mock
    private EntryRepo entryRepo;

    @Mock
    private PredictionRankEnricher rankEnricher;

    private final UUID userId = UUID.randomUUID();
    private final UUID seasonId = UUID.randomUUID();
    private final UUID roundId = UUID.randomUUID();
    private final UUID nextRoundId = UUID.randomUUID();

    private Season season;

    private MakeSwapUseCase makeSwap;
    private RoundOpeningSwapUseCase openingSwap;
    private PreSeasonSwapUseCase preSeasonSwap;
    private GetUserPredictionUseCase page;
    private GetPredictionUseCase rest;

    @BeforeEach
    void setUp() {
        RoundSupport roundSupport =
                new RoundSupport(roundRepo, matchRepo, hierarchyValidator, competitionDefaults, clock);
        SwapHelper swapHelper =
                new SwapHelper(competitionDefaults, seasonRepo, roundRepo, predictionRepo, roundSupport, clock);

        makeSwap = new MakeSwapUseCase(roundRepo, predictionRepo, clock, swapHelper);
        openingSwap = new RoundOpeningSwapUseCase(predictionRepo, clock, swapHelper);
        preSeasonSwap = new PreSeasonSwapUseCase(predictionRepo, clock, swapHelper);
        page = new GetUserPredictionUseCase(
                competitionDefaults,
                competitionRepo,
                predictionRepo,
                seasonRepo,
                roundRepo,
                roundResultRepo,
                standingsRepo,
                matchRepo,
                entryRepo,
                new PreviewRankingsSupport(seasonRepo, standingsRepo),
                roundSupport,
                clock);
        rest = new GetPredictionUseCase(
                competitionDefaults,
                seasonRepo,
                roundRepo,
                roundSupport,
                predictionRepo,
                standingsRepo,
                rankEnricher,
                clock);

        season = Season.builder()
                .id(seasonId)
                .currentRoundId(roundId)
                .maxRounds(38)
                .completed(false)
                .mainContestId(UUID.randomUUID())
                .initialRankings(rankings)
                .build();
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(season));
        when(roundRepo.findById(roundId)).thenReturn(Optional.of(round(roundId, N)));
        when(roundRepo.findBySeasonIdAndPosition(seasonId, N + 1)).thenReturn(Optional.of(round(nextRoundId, N + 1)));
        when(predictionRepo.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    /**
     * Current round is N. {@code at}/{@code opening} are {@code rankingsRound} and
     * {@code openingCommittedRound}; {@code lastSwap} is how long ago, or {@code none}.
     *
     * <pre>
     * path            at   opening  how it arises
     * setup unused    0    0        registered in pre-season, setup not saved yet
     * setup unused    N    N        registered at N, setup not saved yet
     * setup unused    N+1  N+1      registered while N was locked
     * pre-season      0    0        saved their setup in pre-season, nothing since
     * legacy          N-1  0        row predating openingCommittedRound, backfilled to 0
     * joined N-1      N-1  N-1      joined, set up or opening-swapped at N-1, nothing since
     * joined N        N    N        joined, set up or opening-swapped at N
     * free swap N     N    N-1      joined at N-1 with no swaps, then the free swap at N
     * joined N+1      N+1  N+1      joined while N was locked; only reachable with N not open
     * </pre>
     */
    @ParameterizedTest(name = "{0} lastSwap={3} {4} -> {5}")
    @CsvSource({
        // path,         at, opening, lastSwap, round,  make | opening | page | rest
        "setup unused,    0,  0,      none,     OPEN,   'UseSetupFirst | UseSetupFirst | SETUP | USE_SETUP_FIRST'",
        "setup unused,    0,  0,      none,     LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "setup unused,   10, 10,      none,     OPEN,   'UseSetupFirst | UseSetupFirst | SETUP | USE_SETUP_FIRST'",
        "setup unused,   10, 10,      none,     LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "setup unused,   11, 11,      none,     LOCKED, 'UseSetupFirst | RoundNotOpen | SETUP | USE_SETUP_FIRST'",
        "pre-season,      0,  0,      1h,       OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "pre-season,      0,  0,      25h,      LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "legacy,          9,  0,      none,     OPEN,   'OK | OK | REGULAR | true'",
        "legacy,          9,  0,      1h,       OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "legacy,          9,  0,      25h,      OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "legacy,          9,  0,      none,     LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "legacy,          9,  0,      1h,       LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "legacy,          9,  0,      25h,      LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N-1,      9,  9,      none,     OPEN,   'OK | OK | REGULAR | true'",
        "joined N-1,      9,  9,      1h,       OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "joined N-1,      9,  9,      25h,      OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "joined N-1,      9,  9,      none,     LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N-1,      9,  9,      1h,       LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N-1,      9,  9,      25h,      LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N,       10, 10,      none,     OPEN,   'OK | OpeningAlreadyUsed | REGULAR | true'",
        "joined N,       10, 10,      1h,       OPEN,   'CooldownActive | OpeningAlreadyUsed | NONE | COOLDOWN_ACTIVE'",
        "joined N,       10, 10,      25h,      OPEN,   'OK | OpeningAlreadyUsed | REGULAR | true'",
        "joined N,       10, 10,      none,     LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N,       10, 10,      1h,       LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N,       10, 10,      25h,      LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "free swap N,    10,  9,      1h,       OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "free swap N,    10,  9,      25h,      OPEN,   'UseOpeningWindowFirst | OK | OPENING | USE_OPENING_WINDOW_FIRST'",
        "free swap N,    10,  9,      1h,       LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "free swap N,    10,  9,      25h,      LOCKED, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N+1,     11, 11,      none,     LOCKED, 'OK | RoundNotOpen | REGULAR | true'",
        "joined N+1,     11, 11,      1h,       LOCKED, 'CooldownActive | RoundNotOpen | NONE | COOLDOWN_ACTIVE'",
        "joined N+1,     11, 11,      25h,      LOCKED, 'OK | RoundNotOpen | REGULAR | true'",
        "setup unused,    0,  0,      none,     KICKED_OFF, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "legacy,          9,  0,      none,     KICKED_OFF, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N-1,      9,  9,      none,     KICKED_OFF, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N,       10, 10,      none,     KICKED_OFF, 'RoundNotOpen | RoundNotOpen | NONE | ROUND_NOT_OPEN'",
        "joined N+1,     11, 11,      none,     KICKED_OFF, 'OK | RoundNotOpen | REGULAR | true'",
    })
    void allFourAgree(String path, int at, int opening, String lastSwap, String roundStatus, String expected) {
        when(predictionRepo.findByUserAndSeason(userId, seasonId))
                .thenAnswer(i -> Optional.of(prediction(at, opening, lastSwapAt(lastSwap)).toBuilder()
                        .setupAvailable(path.equals("setup unused"))
                        .build()));
        stubRoundStatus(roundStatus);

        String actual = String.join(" | ", makeSwap(), openingSwap(), page(), rest());

        assertEquals(expected, actual);
    }

    /** The same in pre-season, where only the pre-season swap can succeed, whatever the round says. */
    @ParameterizedTest(name = "setup unused={0} lastSwap={1} {2} -> {3}")
    @CsvSource({
        // setup, lastSwap, round,  pre-season swap | make | opening | page | rest
        "true,  none, OPEN,   'UseSetupFirst | SeasonNotInPlay | SeasonNotInPlay | SETUP | USE_SETUP_FIRST'",
        "false, 25h,  OPEN,   'OK | SeasonNotInPlay | SeasonNotInPlay | PRE_SEASON_SWAP | SEASON_NOT_IN_PLAY'",
        "false, 25h,  LOCKED, 'OK | SeasonNotInPlay | SeasonNotInPlay | PRE_SEASON_SWAP | SEASON_NOT_IN_PLAY'",
        "false, 1h,   OPEN,   'CooldownActive | SeasonNotInPlay | SeasonNotInPlay | NONE | SEASON_NOT_IN_PLAY'",
    })
    void allAgreeInPreSeason(boolean setupUnused, String lastSwap, String roundStatus, String expected) {
        var today = now.atOffset(ZoneOffset.UTC);
        Season preSeason = season.toBuilder()
                .startDate(today.toLocalDate().plusDays(10))
                .preSeasonOpensAt(today.minusDays(5))
                .predictionsOpenAt(today.plusDays(10))
                .build();
        when(seasonRepo.findActiveSeason("premier-league")).thenReturn(Optional.of(preSeason));
        when(predictionRepo.findByUserAndSeason(userId, seasonId))
                .thenAnswer(i -> Optional.of(prediction(0, 0, lastSwapAt(lastSwap)).toBuilder()
                        .setupAvailable(setupUnused)
                        .build()));
        stubRoundStatus(roundStatus);

        String actual = String.join(" | ", preSeasonSwap(), makeSwap(), openingSwap(), page(), rest());

        assertEquals(expected, actual);
    }

    private Instant lastSwapAt(String ago) {
        return switch (ago) {
            case "none" -> null;
            case "1h" -> now.minus(Duration.ofHours(1));
            case "25h" -> now.minus(Duration.ofHours(25));
            default -> throw new IllegalArgumentException(ago);
        };
    }

    private String preSeasonSwap() {
        return preSeasonSwap
                .execute(userId, new SwapCommand("ARS", "LIV"))
                .fold(error -> error.getClass().getSimpleName(), ok -> "OK");
    }

    private String makeSwap() {
        return makeSwap.execute(userId, new SwapCommand("ARS", "LIV"))
                .fold(error -> error.getClass().getSimpleName(), ok -> "OK");
    }

    private String openingSwap() {
        return openingSwap
                .execute(userId, new RoundOpeningSwapCommand(List.of(new SwapCommand("ARS", "LIV"))))
                .fold(error -> error.getClass().getSimpleName(), ok -> "OK");
    }

    private String page() {
        return page.execute(GetUserPredictionQuery.forAuthenticatedUser(userId, seasonId, true, null))
                .fold(error -> "error: " + error, data -> data.editMode().name());
    }

    private String rest() {
        return rest.execute(userId).fold(error -> "error: " + error, result -> {
            assertEquals(page(), result.editMode().name());
            var status = result.swapStatus();
            return status.canSwap() ? "true" : status.blockedReason();
        });
    }

    /**
     * OPEN is the no-matches default; LOCKED is a live match in round N; KICKED_OFF is a match the
     * feed still calls SCHEDULED at its kickoff time. Round N+1 stays OPEN.
     */
    private void stubRoundStatus(String status) {
        List<Match> matches =
                switch (status) {
                    case "OPEN" -> List.of();
                    case "LOCKED" -> List.of(Match.builder()
                            .id(UUID.randomUUID())
                            .status(MatchStatus.LIVE)
                            .build());
                    case "KICKED_OFF" -> List.of(Match.builder()
                            .id(UUID.randomUUID())
                            .status(MatchStatus.SCHEDULED)
                            .kickOff(now.atOffset(ZoneOffset.UTC))
                            .build());
                    default -> throw new IllegalArgumentException(status);
                };
        when(matchRepo.findByRoundId(roundId)).thenReturn(matches);
        when(matchRepo.findBySeasonAndRound(seasonId, N))
                .thenReturn(matches.isEmpty() ? Map.of() : Map.of("ARS", matches, "LIV", matches));
    }

    private Round round(UUID id, int position) {
        return Round.builder()
                .id(id)
                .seasonId(seasonId)
                .position(position)
                .finalized(false)
                .name("Round " + position)
                .slug("round-" + position)
                .build();
    }

    // Fresh per call: the swap use cases mutate the prediction they load.
    private SeasonPrediction prediction(int at, int opening, Instant lastSwapAt) {
        return SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .initialRankings(rankings)
                .currentRankings(rankings)
                .swaps(new ArrayList<>())
                .lastSwapAt(lastSwapAt)
                .rankingsRound(at)
                .openingCommittedRound(opening)
                .build();
    }
}
