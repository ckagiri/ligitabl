package com.ligitabl.api.ui.testdata;

import java.time.Clock;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;

import com.ligitabl.model.domain.league.Match;
import com.ligitabl.model.domain.league.MatchStatus;
import com.ligitabl.model.domain.league.Round;
import com.ligitabl.model.domain.league.Score;
import com.ligitabl.model.domain.league.Team;
import com.ligitabl.model.repo.MatchRepo;
import com.ligitabl.model.repo.RoundRepo;

import lombok.RequiredArgsConstructor;
import lombok.Setter;

/**
 * A round and its three matches. Status follows from match statuses and kickoffs, so pick a state
 * by intent. A round locks at its first kickoff: a test that advances the clock past
 * {@link #OPEN_KICKOFF_IN} needs {@link #withFirstKickOffIn}.
 */
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
@RequiredArgsConstructor
public class RoundBuilder {

    /** Longer than the swap cooldown, so an open round stays open while one runs out. */
    static final Duration OPEN_KICKOFF_IN = Duration.ofDays(3);

    private record Fixture(MatchStatus status, Duration kickOffIn) {}

    private final RoundRepo roundRepo;
    private final MatchRepo matchRepo;
    private final Clock clock;

    @Setter
    private int position = 1;

    private boolean finalized;
    private boolean advanced;
    private List<Fixture> fixtures = allScheduledFrom(OPEN_KICKOFF_IN);

    /** The default: nothing has kicked off. */
    public RoundBuilder open() {
        return withFirstKickOffIn(OPEN_KICKOFF_IN);
    }

    /** Open until {@code fromNow} has passed. */
    public RoundBuilder withFirstKickOffIn(Duration fromNow) {
        fixtures = allScheduledFrom(fromNow);
        return this;
    }

    /** Under way: one match finished, one live, one still to come. */
    public RoundBuilder locked() {
        fixtures = List.of(
                new Fixture(MatchStatus.FINISHED, Duration.ofHours(-3)),
                new Fixture(MatchStatus.LIVE, Duration.ofHours(-1)),
                new Fixture(MatchStatus.SCHEDULED, Duration.ofDays(1)));
        return this;
    }

    /** The first match has kicked off but the feed still reports every match as scheduled. */
    public RoundBuilder kickedOff() {
        return withFirstKickOffIn(Duration.ofMinutes(-5));
    }

    /** Every match finished, nothing scored yet. */
    public RoundBuilder completed() {
        Fixture finished = new Fixture(MatchStatus.FINISHED, Duration.ofDays(-4));
        fixtures = List.of(finished, finished, finished);
        return this;
    }

    /** Scored, but the season hasn't moved on yet. */
    public RoundBuilder finalized() {
        finalized = true;
        return completed();
    }

    /** Played, scored and moved on from. The last round has nowhere to move to, so this ends the season. */
    public RoundBuilder advanced() {
        advanced = true;
        return finalized();
    }

    int position() {
        return position;
    }

    Round buildIn(UUID seasonId, List<Team> teams) {
        Round round = roundRepo.save(Round.builder()
                .seasonId(seasonId)
                .name("Round " + position)
                .slug("round-" + position)
                .position(position)
                .finalized(finalized)
                .advanced(advanced)
                .advancedAt(advanced ? now() : null)
                .build());
        for (int i = 0; i < fixtures.size(); i++) {
            matchRepo.create(match(round, fixtures.get(i), teams.get(2 * i), teams.get(2 * i + 1)));
        }
        return round;
    }

    private Match match(Round round, Fixture fixture, Team home, Team away) {
        boolean started = fixture.status() != MatchStatus.SCHEDULED;
        return Match.builder()
                .clientId(Seq.next())
                .seasonId(round.getSeasonId())
                .roundId(round.getId())
                .homeTeamId(home.getId())
                .awayTeamId(away.getId())
                .slug("%s-v-%s-r%d"
                        .formatted(home.getCode(), away.getCode(), round.getPosition())
                        .toLowerCase())
                .status(fixture.status())
                .kickOff(now().plus(fixture.kickOffIn()))
                .matchday(round.getPosition())
                .score(started ? Score.builder().homeGoals(2).awayGoals(1).build() : null)
                .build();
    }

    private OffsetDateTime now() {
        return clock.instant().atOffset(ZoneOffset.UTC);
    }

    private static List<Fixture> allScheduledFrom(Duration first) {
        return List.of(
                new Fixture(MatchStatus.SCHEDULED, first),
                new Fixture(MatchStatus.SCHEDULED, first.plusDays(1)),
                new Fixture(MatchStatus.SCHEDULED, first.plusDays(2)));
    }
}
