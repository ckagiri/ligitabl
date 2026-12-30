package com.ligitabl.app.ui.testdata;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;

import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.RoundRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A player's table and main-contest entry. By default they joined in the current round and have
 * never swapped, so their first swap is free.
 */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Setter
public class PredictionBuilder {

    private final SeasonPredictionRepo predictionRepo;
    private final EntryRepo entryRepo;
    private final RoundRepo roundRepo;
    private final Clock clock;

    private User user;
    private Season season;
    private List<TeamRank> currentRankings = Teams.baseline();
    private Integer atRoundNumber;
    private Integer openingCommittedRound;
    private Instant lastSwapAt;

    private Integer joinRound;
    private Duration lastSwapAgo;
    private boolean openingWindowOpen;
    private boolean nextRoundTarget;
    private boolean preSeasonRegistration;
    private boolean setupAvailable;

    public PredictionBuilder with(User owner) {
        return setUser(owner);
    }

    public PredictionBuilder with(Season inSeason) {
        return setSeason(inSeason);
    }

    public PredictionBuilder withJoinRound(int round) {
        return setJoinRound(round);
    }

    /** Swapped this long ago, with the opening window spent unless {@link #withOpeningWindowOpen}. */
    public PredictionBuilder withLastSwapAgo(Duration ago) {
        return setLastSwapAgo(ago);
    }

    /** Last swapped in the round before, so this round's opening window is still unused. */
    public PredictionBuilder withOpeningWindowOpen() {
        return setOpeningWindowOpen(true);
    }

    /** Joined while the current round was locked, so they start playing in the next one. */
    public PredictionBuilder withNextRoundTarget() {
        return setNextRoundTarget(true);
    }

    /** Registered in pre-season and hasn't used the one-time setup yet. */
    public PredictionBuilder withPreSeasonRegistration() {
        return setPreSeasonRegistration(true).setSetupAvailable(true);
    }

    /** Registered in pre-season and saved their setup then, a day ago unless {@link #withLastSwapAgo}. */
    public PredictionBuilder withPreSeasonSetup() {
        return setPreSeasonRegistration(true);
    }

    /** Signed in but hasn't used the one-time setup yet. */
    public PredictionBuilder withSetupAvailable() {
        return setSetupAvailable(true);
    }

    public PredictionBuilder withRankings(String... codesInOrder) {
        return setCurrentRankings(Teams.ranked(List.of(codesInOrder)));
    }

    public SeasonPrediction build() {
        int currentRound = roundRepo.findPosition(season.getCurrentRoundId());
        int playingRound = playingRound(currentRound);
        int joined = joinRound != null ? joinRound : playingRound;
        Duration swappedAgo = lastSwapAgo != null ? lastSwapAgo : impliedLastSwapAgo();
        Instant swappedAt = lastSwapAt != null || swappedAgo == null
                ? lastSwapAt
                : clock.instant().minus(swappedAgo);
        int lastActiveRound = swappedAt == null ? joined : playingRound;
        int atRound = atRoundNumber != null ? atRoundNumber : lastActiveRound;
        requirePossible(currentRound, atRound, swappedAt);

        entryRepo.save(Entry.builder()
                .userId(user.getId())
                .contestId(season.isInSetupMode() ? season.getDetachedContestId() : season.getMainContestId())
                .joinedAtRound(joined)
                .build());
        return predictionRepo.save(SeasonPrediction.builder()
                .userId(user.getId())
                .seasonId(season.getId())
                .initialRankings(preSeasonRegistration && !setupAvailable ? currentRankings : null)
                .currentRankings(currentRankings)
                .atRoundNumber(atRound)
                .openingCommittedRound(openingCommittedRound != null ? openingCommittedRound : lastActiveRound)
                .lastSwapAt(swappedAt)
                .setupAvailable(setupAvailable)
                .build());
    }

    private Duration impliedLastSwapAgo() {
        if (preSeasonRegistration && !setupAvailable) {
            return Duration.ofDays(1);
        }
        return openingWindowOpen ? Duration.ofDays(3) : null;
    }

    private int playingRound(int currentRound) {
        if (preSeasonRegistration) {
            return 0;
        }
        if (nextRoundTarget) {
            return currentRound + 1;
        }
        return openingWindowOpen ? currentRound - 1 : currentRound;
    }

    private void requirePossible(int currentRound, int atRound, Instant swappedAt) {
        if (atRound < 0 || atRound > currentRound + 1) {
            throw new IllegalStateException("No prediction can be at round " + atRound + " in round " + currentRound);
        }
        if (swappedAt != null && swappedAt.isAfter(clock.instant())) {
            throw new IllegalStateException("Last swap is in the future: " + swappedAt);
        }
        List<String> baseline =
                Teams.baseline().stream().map(TeamRank::getCode).sorted().toList();
        if (!currentRankings.stream().map(TeamRank::getCode).sorted().toList().equals(baseline)) {
            throw new IllegalStateException("Rankings must hold each season team once: " + currentRankings);
        }
    }
}
