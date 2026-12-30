package com.ligitabl.model.domain.prediction;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import com.ligitabl.model.domain.AbstractModel;
import com.ligitabl.model.domain.league.RoundStatus;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.shared.RuleViolationException;

import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import lombok.Getter;
import lombok.ToString;
import lombok.experimental.SuperBuilder;

@Getter
@ToString
@SuperBuilder(toBuilder = true)
public class SeasonPrediction extends AbstractModel<UUID> {

    public static final Duration SWAP_COOLDOWN = Duration.ofHours(24);

    @NotNull
    private UUID userId;

    @NotNull
    private UUID seasonId;

    /**
     * The table this user built before normal in-season swaps, kept for display and never scored.
     * Null unless one was saved, so readers want {@link #currentRankings}.
     */
    private List<TeamRank> initialRankings;

    @NotNull
    private List<TeamRank> currentRankings;

    @Builder.Default
    private List<RoundSwap> swaps = new ArrayList<>();

    private Instant lastSwapAt;

    private int openingCommittedRound;

    /**
     * The round {@link #currentRankings} belong to: 0 for a table not yet tied to one, or the next
     * round for a player who joined while the current one was locked. The setup and every in-season
     * swap move it, so it isn't when the user joined; that is {@code Entry.joinedAtRound}.
     */
    private int rankingsRound;

    /**
     * True until this user submits their one-time setup. False on rows that were already in a round
     * when setups were introduced.
     */
    private boolean setupAvailable;

    // Populated by the database (defaults/triggers)
    private OffsetDateTime createDate;
    private OffsetDateTime updateDate;

    /**
     * Adds a swap to the history for a specific round.
     */
    public void addSwap(int roundNumber, SwapChange change) {
        RoundSwap roundSwap = swaps.stream()
                .filter(rs -> rs.getRound() == roundNumber)
                .findFirst()
                .orElseGet(() -> {
                    RoundSwap newRoundSwap = new RoundSwap(roundNumber, new ArrayList<>());
                    swaps.add(newRoundSwap);
                    return newRoundSwap;
                });

        roundSwap.getChanges().add(change);
    }

    /** True for a row registered in pre-season whose owner hasn't saved a table in a round yet. */
    public boolean isPreSeasonRegistration() {
        return rankingsRound == 0;
    }

    /**
     * When the user last swapped in {@code round} or before, or null if they never have. Breaks
     * leaderboard ties. Not {@link #getLastSwapAt}, which is null on older rows whose pre-season
     * swaps are only in the history, and which belongs to a later round once the table has moved on.
     */
    public Instant latestSwapAt(int round) {
        return Stream.concat(
                        rankingsRound > round ? Stream.empty() : Stream.ofNullable(lastSwapAt),
                        swaps.stream()
                                .filter(roundSwap -> roundSwap.getRound() <= round)
                                .flatMap(roundSwap -> roundSwap.getChanges().stream())
                                .map(SwapChange::timestamp))
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }

    /** The round a swap made now applies to: the next one if this user joined it while the current was locked. */
    public int swapTargetRound(int currentRound) {
        return rankingsRound == currentRound + 1 ? rankingsRound : currentRound;
    }

    /**
     * The round a setup saved now applies to: once the current round has locked, the next one, even
     * for a user already playing the current. Not for pre-season, which has no round.
     */
    public int setupRound(int currentRound, RoundStatus currentStatus) {
        return currentStatus == RoundStatus.OPEN ? swapTargetRound(currentRound) : currentRound + 1;
    }

    /** Whether a single swap may be made in {@code round}: the first is free, then the opening window, then the cooldown. */
    public SwapEligibility swapEligibility(int round, RoundStatus status, Instant now) {
        if (status != RoundStatus.OPEN) {
            return new SwapEligibility.RoundNotOpen(status);
        }
        if (setupAvailable) {
            return new SwapEligibility.UseSetupFirst();
        }
        if (lastSwapAt == null) {
            return new SwapEligibility.FirstSwapFree();
        }
        if (isOpeningWindowOpen(round)) {
            return new SwapEligibility.UseOpeningWindowFirst();
        }
        return cooldownEligibility(now);
    }

    /** Whether a single swap may be made in pre-season: after the setup, one every cooldown. No round is involved. */
    public SwapEligibility preSeasonSwapEligibility(Instant now) {
        if (setupAvailable) {
            return new SwapEligibility.UseSetupFirst();
        }
        return lastSwapAt == null ? new SwapEligibility.FirstSwapFree() : cooldownEligibility(now);
    }

    /** Whether the opening window may be used in {@code round}. It ignores the cooldown. */
    public SwapEligibility openingSwapEligibility(int round, RoundStatus status) {
        if (status != RoundStatus.OPEN) {
            return new SwapEligibility.RoundNotOpen(status);
        }
        if (setupAvailable) {
            return new SwapEligibility.UseSetupFirst();
        }
        return isOpeningWindowOpen(round)
                ? new SwapEligibility.OpeningWindowOpen()
                : new SwapEligibility.OpeningAlreadyUsed();
    }

    /** One swap, under {@link #swapEligibility}. */
    public SwapChange swap(TeamSwap teams, int round, RoundStatus status, Instant now) {
        requireAllowed(swapEligibility(round, status, now));
        SwapChange change = exchange(teams, now);
        addSwap(round, change);
        lastSwapAt = now;
        rankingsRound = round;
        return change;
    }

    /**
     * One swap, under {@link #preSeasonSwapEligibility}. Like the setup, it changes the initial table
     * too and is left out of the history. The table stays at round 0, which leaves the first
     * gameweek's window open.
     */
    public void swapInPreSeason(TeamSwap teams, Instant now) {
        requireAllowed(preSeasonSwapEligibility(now));
        exchange(teams, now);
        initialRankings = currentRankings;
        lastSwapAt = now;
    }

    /** The opening window's batch, applied in order. Commits the window for {@code round}. */
    public List<SwapChange> applyOpeningSwaps(List<TeamSwap> batch, int round, RoundStatus status, Instant now) {
        requireAllowed(openingSwapEligibility(round, status));
        List<SwapChange> changes = new ArrayList<>();
        for (TeamSwap teams : batch) {
            SwapChange change = exchange(teams, now);
            addSwap(round, change);
            changes.add(change);
        }
        openingCommittedRound = round;
        lastSwapAt = now;
        rankingsRound = round;
        return changes;
    }

    /**
     * Saves the one-time setup: any number of swaps, applied in order and left out of the history.
     * It starts the cooldown and uses up {@code round}'s opening window. {@code round} is 0 in
     * pre-season, which leaves the first gameweek's window open.
     */
    public void saveSetup(List<TeamSwap> batch, int round, Instant now) {
        if (!setupAvailable) {
            throw new RuleViolationException("Setup already used");
        }
        batch.forEach(teams -> exchange(teams, now));
        initialRankings = currentRankings;
        setupAvailable = false;
        openingCommittedRound = round;
        lastSwapAt = now;
        rankingsRound = round;
    }

    /**
     * Joining and the setup stamp openingCommittedRound with the round they start in, so the
     * window opens in every later round. Rows predating that column were backfilled to 0: for those,
     * already being at this round means the window was used.
     */
    private boolean isOpeningWindowOpen(int round) {
        return openingCommittedRound == 0 ? rankingsRound != round : openingCommittedRound < round;
    }

    private SwapEligibility cooldownEligibility(Instant now) {
        Instant nextSwapAt = lastSwapAt.plus(SWAP_COOLDOWN);
        return now.isBefore(nextSwapAt)
                ? new SwapEligibility.CooldownActive(nextSwapAt)
                : new SwapEligibility.CooldownElapsed();
    }

    private SwapChange exchange(TeamSwap teams, Instant at) {
        List<TeamRank> rankings = new ArrayList<>(currentRankings);
        SwapChange change =
                SwapChange.exchange(rankings, find(rankings, teams.teamACode()), find(rankings, teams.teamBCode()), at);
        currentRankings = rankings;
        return change;
    }

    private static TeamRank find(List<TeamRank> rankings, String code) {
        return rankings.stream()
                .filter(t -> t.getCode().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Team " + code + " is not in this prediction"));
    }

    private static void requireAllowed(SwapEligibility eligibility) {
        if (!eligibility.allowed()) {
            throw new RuleViolationException("Swap not allowed: " + eligibility);
        }
    }
}
