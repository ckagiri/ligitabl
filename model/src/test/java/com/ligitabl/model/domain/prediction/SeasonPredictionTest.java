package com.ligitabl.model.domain.prediction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.TeamRank;

class SeasonPredictionTest {

    private static final int N = 10;
    private static final Instant NOW = Instant.parse("2026-01-15T12:00:00Z");

    /** Same states as the api's SwapEligibilityConsistencyTest, round N open. */
    @ParameterizedTest(name = "{0} lastSwap={3}")
    @CsvSource({
        // path,        at, opening, lastSwap, swap,                   opening swap
        "pre-season set up, 0, 0,    25h,      UseOpeningWindowFirst,  OpeningWindowOpen",
        "legacy,         9,  0,      none,     FirstSwapFree,          OpeningWindowOpen",
        "legacy,         9,  0,      25h,      UseOpeningWindowFirst,  OpeningWindowOpen",
        "legacy at N,   10,  0,      25h,      CooldownElapsed,        OpeningAlreadyUsed",
        "joined N-1,     9,  9,      none,     FirstSwapFree,          OpeningWindowOpen",
        "joined N-1,     9,  9,      1h,       UseOpeningWindowFirst,  OpeningWindowOpen",
        "joined N,      10, 10,      none,     FirstSwapFree,          OpeningAlreadyUsed",
        "joined N,      10, 10,      1h,       CooldownActive,         OpeningAlreadyUsed",
        "joined N,      10, 10,      25h,      CooldownElapsed,        OpeningAlreadyUsed",
        "free swap N,   10,  9,      1h,       UseOpeningWindowFirst,  OpeningWindowOpen",
    })
    void eligibilityInAnOpenRound(String path, int at, int opening, String lastSwap, String swap, String openingSwap) {
        SeasonPrediction prediction = prediction(at, opening, lastSwapAt(lastSwap));

        assertThat(prediction
                        .swapEligibility(N, RoundStatus.OPEN, NOW)
                        .getClass()
                        .getSimpleName())
                .isEqualTo(swap);
        assertThat(prediction
                        .openingSwapEligibility(N, RoundStatus.OPEN)
                        .getClass()
                        .getSimpleName())
                .isEqualTo(openingSwap);
    }

    @Test
    void latestSwapCountsPreSeasonSwapsKeptOnlyInTheHistory() {
        SeasonPrediction neverSwapped = prediction(0, 0, null);
        SeasonPrediction swappedInPreSeason = prediction(0, 0, null);
        swappedInPreSeason.addSwap(0, new SwapChange(NOW, "AAA:1→2", "BBB:2→1"));

        assertThat(neverSwapped.latestSwapAt(N)).isNull();
        assertThat(swappedInPreSeason.getLastSwapAt()).isNull();
        assertThat(swappedInPreSeason.latestSwapAt(N)).isEqualTo(NOW);
        assertThat(prediction(N, N, NOW).latestSwapAt(N)).isEqualTo(NOW);
    }

    @Test
    void latestSwapLeavesOutAChangeMadeForALaterRound() {
        SeasonPrediction prediction = withSetup(N);
        prediction.saveSetup(List.of(new TeamSwap("ARS", "LIV")), N + 1, NOW);

        assertThat(prediction.latestSwapAt(N)).isNull();
        assertThat(prediction.latestSwapAt(N + 1)).isEqualTo(NOW);
    }

    @Test
    void latestSwapLeavesOutLaterRoundsInTheHistory() {
        SeasonPrediction prediction = prediction(N + 1, N + 1, NOW);
        Instant earlier = NOW.minus(Duration.ofDays(7));
        prediction.addSwap(N, new SwapChange(earlier, "AAA:1→2", "BBB:2→1"));
        prediction.addSwap(N + 1, new SwapChange(NOW, "AAA:2→1", "BBB:1→2"));

        assertThat(prediction.latestSwapAt(N)).isEqualTo(earlier);
    }

    @Test
    void setupAppliesToTheNextRoundOnceTheCurrentHasLocked() {
        for (int at : List.of(0, N - 1, N)) {
            assertThat(withSetup(at).setupRound(N, RoundStatus.OPEN)).isEqualTo(N);
            assertThat(withSetup(at).setupRound(N, RoundStatus.LOCKED)).isEqualTo(N + 1);
            assertThat(withSetup(at).setupRound(N, RoundStatus.FINALIZED)).isEqualTo(N + 1);
        }
        assertThat(withSetup(N + 1).setupRound(N, RoundStatus.OPEN)).isEqualTo(N + 1);
        assertThat(withSetup(N + 1).setupRound(N, RoundStatus.LOCKED)).isEqualTo(N + 1);
    }

    @Test
    void roundNotOpenComesFirst() {
        SeasonPrediction preSeason = prediction(0, 0, null);

        assertThat(preSeason.swapEligibility(N, RoundStatus.LOCKED, NOW))
                .isEqualTo(new SwapEligibility.RoundNotOpen(RoundStatus.LOCKED));
        assertThat(preSeason.openingSwapEligibility(N, RoundStatus.LOCKED))
                .isEqualTo(new SwapEligibility.RoundNotOpen(RoundStatus.LOCKED));
    }

    @Test
    void cooldownReportsWhenTheNextSwapIsDue() {
        Instant lastSwapAt = NOW.minus(Duration.ofHours(1));

        assertThat(prediction(N, N, lastSwapAt).swapEligibility(N, RoundStatus.OPEN, NOW))
                .isEqualTo(new SwapEligibility.CooldownActive(lastSwapAt.plus(SeasonPrediction.SWAP_COOLDOWN)));
    }

    @Test
    void cooldownEndsExactlyAtTwentyFourHours() {
        Instant lastSwapAt = NOW.minus(SeasonPrediction.SWAP_COOLDOWN);

        assertThat(prediction(N, N, lastSwapAt).swapEligibility(N, RoundStatus.OPEN, NOW))
                .isInstanceOf(SwapEligibility.CooldownElapsed.class);
    }

    @Test
    void swapTargetsTheNextRoundOnlyWhenJoinedForIt() {
        assertThat(prediction(N + 1, N + 1, null).swapTargetRound(N)).isEqualTo(N + 1);
        assertThat(prediction(N, N, null).swapTargetRound(N)).isEqualTo(N);
        assertThat(prediction(N - 1, N - 1, null).swapTargetRound(N)).isEqualTo(N);
    }

    @Test
    void swapExchangesPositionsAndStartsTheCooldown() {
        SeasonPrediction prediction = prediction(N - 1, N - 1, null);

        SwapChange change = prediction.swap(new TeamSwap("ARS", "MCI"), N, RoundStatus.OPEN, NOW);

        assertThat(prediction.getCurrentRankings())
                .containsExactly(TeamRank.of("ARS", 3), TeamRank.of("LIV", 2), TeamRank.of("MCI", 1));
        assertThat(change).isEqualTo(new SwapChange(NOW, "ARS:1→3", "MCI:3→1"));
        assertThat(prediction.getSwaps()).containsExactly(new RoundSwap(N, List.of(change)));
        assertThat(prediction.getLastSwapAt()).isEqualTo(NOW);
        assertThat(prediction.getRankingsRound()).isEqualTo(N);
        assertThat(prediction.getOpeningCommittedRound()).isEqualTo(N - 1);
    }

    @Test
    void freeSwapLeavesTheOpeningWindowOpen() {
        SeasonPrediction prediction = prediction(N - 1, N - 1, null);

        prediction.swap(new TeamSwap("ARS", "LIV"), N, RoundStatus.OPEN, NOW);

        assertThat(prediction.openingSwapEligibility(N, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningWindowOpen.class);
    }

    @Test
    void swapRefusesWhenNotEligible() {
        SeasonPrediction prediction = prediction(N, N, NOW.minus(Duration.ofHours(1)));

        assertThatThrownBy(() -> prediction.swap(new TeamSwap("ARS", "LIV"), N, RoundStatus.OPEN, NOW))
                .isInstanceOf(IllegalStateException.class);
        assertThat(prediction.getCurrentRankings()).isEqualTo(rankings());
    }

    @Test
    void openingSwapsApplyInOrderAndCommitTheWindow() {
        SeasonPrediction prediction = prediction(N - 1, N - 1, NOW.minus(Duration.ofHours(1)));

        List<SwapChange> changes = prediction.applyOpeningSwaps(
                List.of(new TeamSwap("ARS", "LIV"), new TeamSwap("ARS", "MCI")), N, RoundStatus.OPEN, NOW);

        assertThat(prediction.getCurrentRankings())
                .containsExactly(TeamRank.of("ARS", 3), TeamRank.of("LIV", 1), TeamRank.of("MCI", 2));
        assertThat(changes).extracting(SwapChange::teamA).containsExactly("ARS:1→2", "ARS:2→3");
        assertThat(prediction.getOpeningCommittedRound()).isEqualTo(N);
        assertThat(prediction.getLastSwapAt()).isEqualTo(NOW);
        assertThat(prediction.getRankingsRound()).isEqualTo(N);
        assertThat(prediction.openingSwapEligibility(N, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningAlreadyUsed.class);
    }

    @Test
    void openingSwapsRefuseOnceTheWindowIsUsed() {
        SeasonPrediction prediction = prediction(N, N, null);

        assertThatThrownBy(() ->
                        prediction.applyOpeningSwaps(List.of(new TeamSwap("ARS", "LIV")), N, RoundStatus.OPEN, NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anUnusedSetupComesBeforeAnySwap() {
        SeasonPrediction prediction = withSetup(N - 1);

        assertThat(prediction.swapEligibility(N, RoundStatus.OPEN, NOW))
                .isInstanceOf(SwapEligibility.UseSetupFirst.class);
        assertThat(prediction.openingSwapEligibility(N, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.UseSetupFirst.class);
    }

    @Test
    void setupAppliesInOrderAndIsKeptAsTheInitialTable() {
        SeasonPrediction prediction = withSetup(N - 1);

        prediction.saveSetup(List.of(new TeamSwap("ARS", "LIV"), new TeamSwap("ARS", "MCI")), N, NOW);

        assertThat(prediction.getCurrentRankings())
                .containsExactly(TeamRank.of("ARS", 3), TeamRank.of("LIV", 1), TeamRank.of("MCI", 2));
        assertThat(prediction.getInitialRankings()).isEqualTo(prediction.getCurrentRankings());
        assertThat(prediction.getSwaps()).isEmpty();
        assertThat(prediction.isSetupAvailable()).isFalse();
    }

    @Test
    void setupInARoundStartsTheCooldownAndUsesUpItsOpeningWindow() {
        SeasonPrediction prediction = withSetup(0);

        prediction.saveSetup(List.of(), N, NOW);

        assertThat(prediction.getRankingsRound()).isEqualTo(N);
        assertThat(prediction.swapEligibility(N, RoundStatus.OPEN, NOW))
                .isInstanceOf(SwapEligibility.CooldownActive.class);
        assertThat(prediction.openingSwapEligibility(N, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningAlreadyUsed.class);
        assertThat(prediction.openingSwapEligibility(N + 1, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningWindowOpen.class);
    }

    @Test
    void setupInPreSeasonLeavesTheFirstRoundsOpeningWindow() {
        SeasonPrediction prediction = withSetup(0);

        prediction.saveSetup(List.of(new TeamSwap("ARS", "LIV")), 0, NOW);

        assertThat(prediction.isPreSeasonRegistration()).isTrue();
        assertThat(prediction.openingSwapEligibility(1, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningWindowOpen.class);
    }

    @ParameterizedTest(name = "setup unused={0} lastSwap={1}")
    @CsvSource({
        "true,  none, UseSetupFirst",
        "false, none, FirstSwapFree",
        "false, 1h,   CooldownActive",
        "false, 25h,  CooldownElapsed",
    })
    void eligibilityInPreSeason(boolean setupUnused, String lastSwap, String expected) {
        SeasonPrediction prediction = prediction(0, 0, lastSwapAt(lastSwap)).toBuilder()
                .setupAvailable(setupUnused)
                .build();

        assertThat(prediction.preSeasonSwapEligibility(NOW).getClass().getSimpleName())
                .isEqualTo(expected);
    }

    @Test
    void preSeasonSwapsChangeBothTablesAndLeaveTheFirstRoundsOpeningWindow() {
        SeasonPrediction prediction = prediction(0, 0, lastSwapAt("25h"));

        prediction.swapInPreSeason(new TeamSwap("ARS", "LIV"), NOW);

        assertThat(prediction.getInitialRankings()).isEqualTo(prediction.getCurrentRankings());
        assertThat(prediction.getSwaps()).isEmpty();
        assertThat(prediction.latestSwapAt(1)).isEqualTo(NOW);
        assertThat(prediction.isPreSeasonRegistration()).isTrue();
        assertThat(prediction.openingSwapEligibility(1, RoundStatus.OPEN))
                .isInstanceOf(SwapEligibility.OpeningWindowOpen.class);
        assertThatThrownBy(() -> prediction.swapInPreSeason(new TeamSwap("ARS", "LIV"), NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void inSeasonSwapsLeaveTheInitialTableAlone() {
        SeasonPrediction prediction = withSetup(0);
        prediction.saveSetup(List.of(new TeamSwap("ARS", "LIV")), 0, NOW);
        List<TeamRank> built = prediction.getInitialRankings();

        prediction.applyOpeningSwaps(List.of(new TeamSwap("ARS", "MCI")), 1, RoundStatus.OPEN, NOW);

        assertThat(prediction.getInitialRankings()).isEqualTo(built);
        assertThat(prediction.getCurrentRankings()).isNotEqualTo(built);
        assertThat(prediction.getRankingsRound()).isEqualTo(1);
    }

    @Test
    void setupIsUsedOnce() {
        SeasonPrediction prediction = withSetup(N);
        prediction.saveSetup(List.of(), N, NOW);

        assertThatThrownBy(() -> prediction.saveSetup(List.of(), N, NOW)).isInstanceOf(IllegalStateException.class);
    }

    private static SeasonPrediction withSetup(int rankingsRound) {
        return prediction(rankingsRound, rankingsRound, null).toBuilder()
                .setupAvailable(true)
                .build();
    }

    private static Instant lastSwapAt(String ago) {
        return switch (ago) {
            case "none" -> null;
            case "1h" -> NOW.minus(Duration.ofHours(1));
            case "25h" -> NOW.minus(Duration.ofHours(25));
            default -> throw new IllegalArgumentException(ago);
        };
    }

    private static List<TeamRank> rankings() {
        return List.of(TeamRank.of("ARS", 1), TeamRank.of("LIV", 2), TeamRank.of("MCI", 3));
    }

    private static SeasonPrediction prediction(int at, int opening, Instant lastSwapAt) {
        return SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .currentRankings(rankings())
                .swaps(new ArrayList<>())
                .lastSwapAt(lastSwapAt)
                .rankingsRound(at)
                .openingCommittedRound(opening)
                .build();
    }
}
