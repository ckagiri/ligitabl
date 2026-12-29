package com.ligitabl.app.ui.testdata;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;

import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.ContestRepo;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.RoundRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A private contest, open for joining. By default everyone joined when it started, or in the
 * current round if it hasn't yet. The window isn't checked against the rules for creating one.
 */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
@Setter
public class ContestBuilder {

    private final ContestRepo contestRepo;
    private final EntryRepo entryRepo;
    private final RoundRepo roundRepo;

    private Season season;
    private User owner;
    private String name = "Test Contest";
    private int fromRound;
    private int toRound;

    /** Null for the default joining round. */
    private final Map<User, Integer> joinRounds = new LinkedHashMap<>();

    public ContestBuilder with(Season inSeason) {
        return setSeason(inSeason);
    }

    /** The owner is a member too. */
    public ContestBuilder withOwner(User user) {
        return setOwner(user).withMember(user);
    }

    public ContestBuilder withMember(User user) {
        joinRounds.put(user, null);
        return this;
    }

    public ContestBuilder withMember(User user, int joinRound) {
        joinRounds.put(user, joinRound);
        return this;
    }

    public ContestBuilder withWindow(String sprint) {
        return withWindow(sprint, sprint);
    }

    /** From the start of one sprint to the end of another, by code: {@code ("S1", "S4")}. */
    public ContestBuilder withWindow(String fromSprint, String toSprint) {
        RoundSpan from = CompetitionPhaseFixtures.s(fromSprint);
        RoundSpan to = CompetitionPhaseFixtures.s(toSprint);
        return setFromRound(from.getFrom()).setToRound(to.getTo());
    }

    public Contest build() {
        if (owner == null || fromRound < 1 || toRound < fromRound) {
            throw new IllegalStateException(
                    "A contest needs an owner and a window, not " + owner + " and GW " + fromRound + "-" + toRound);
        }
        Contest contest = contestRepo.save(Contest.builder()
                .seasonId(season.getId())
                .name(name)
                .isPrivate(true)
                .isOpen(true)
                .joinCode("JOIN" + Seq.next())
                .fromRoundPosition(fromRound)
                .toRoundPosition(toRound)
                .ownerId(owner.getId())
                .build());

        int defaultJoinRound = Math.min(fromRound, roundRepo.findPosition(season.getCurrentRoundId()));
        joinRounds.forEach((user, joinRound) -> entryRepo.save(Entry.builder()
                .userId(user.getId())
                .contestId(contest.getId())
                .joinedAtRound(joinRound != null ? joinRound : defaultJoinRound)
                .build()));
        return contest;
    }
}
