package com.ligitabl.model.domain.league;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RoundTest {

    private static final Instant NOW = Instant.parse("2026-01-10T15:00:00Z");

    @Test
    void shouldReturnCompletedWhenMatchesNull() {
        var round = createRound();

        assertThat(round.computeStatus(null)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void shouldReturnCompletedWhenNoMatches() {
        var round = createRound();

        assertThat(round.computeStatus(List.of())).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void shouldReturnOpenWhenAllMatchesScheduled() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.SCHEDULED), createMatch(MatchStatus.SCHEDULED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.OPEN);
    }

    @Test
    void shouldReturnLockedWhenSomeMatchesFinishedAndSomeScheduled() {
        var round = createRound();
        var matches = List.of(
                createMatch(MatchStatus.FINISHED),
                createMatch(MatchStatus.FINISHED),
                createMatch(MatchStatus.SCHEDULED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void shouldReturnLockedWhenAnyMatchLive() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.SCHEDULED), createMatch(MatchStatus.LIVE));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void shouldReturnLockedWhenAnyMatchSuspended() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.POSTPONED), createMatch(MatchStatus.SUSPENDED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void shouldReturnLockedWhenAnyMatchCancelled() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.FINISHED), createMatch(MatchStatus.CANCELLED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void shouldReturnCompletedWhenAllMatchesFinished() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.FINISHED), createMatch(MatchStatus.FINISHED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void shouldReturnCompletedWhenAllMatchesPostponed() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.POSTPONED), createMatch(MatchStatus.POSTPONED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void shouldReturnCompletedWhenFinishedAndPostponedButNoScheduled() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.FINISHED), createMatch(MatchStatus.POSTPONED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void shouldReturnOpenWhenScheduledAndPostponed() {
        var round = createRound();
        var matches = List.of(createMatch(MatchStatus.SCHEDULED), createMatch(MatchStatus.POSTPONED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.OPEN);
    }

    @Test
    void shouldReturnAdvancedRegardlessOfMatches() {
        var round = Round.builder()
                .id(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .name("Round 1")
                .slug("round-1")
                .position(1)
                .advanced(true)
                .build();
        var matches = List.of(createMatch(MatchStatus.SCHEDULED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.ADVANCED);
    }

    @Test
    void shouldReturnFinalizedRegardlessOfMatches() {
        var round = Round.builder()
                .id(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .name("Round 1")
                .slug("round-1")
                .position(1)
                .finalized(true)
                .build();
        var matches = List.of(createMatch(MatchStatus.SCHEDULED));

        assertThat(round.computeStatus(matches)).isEqualTo(RoundStatus.FINALIZED);
    }

    @Test
    void schedulingAnAdvanceClearsAnEarlierAdvancedFlag() {
        var round = Round.builder()
                .id(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .name("Round 1")
                .slug("round-1")
                .advanced(true)
                .build();
        var at = OffsetDateTime.parse("2026-01-10T12:00:00Z");

        round.scheduleAdvance(at);

        assertThat(round.getAdvanceAt()).isEqualTo(at);
        assertThat(round.isAdvanced()).isFalse();

        round.cancelScheduledAdvance();

        assertThat(round.getAdvanceAt()).isNull();
    }

    @Test
    void markAdvancedRecordsWhen() {
        var round = Round.builder()
                .id(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .name("Round 1")
                .slug("round-1")
                .build();
        var at = OffsetDateTime.parse("2026-01-10T12:00:00Z");

        round.markAdvanced(at);

        assertThat(round.computeStatus(List.of())).isEqualTo(RoundStatus.ADVANCED);
        assertThat(round.getAdvancedAt()).isEqualTo(at);
    }

    @Test
    void computeMatchStatus_staticVariant_matchesInstanceMethod_whenNotAdvancedOrFinalized() {
        var matches = List.of(createMatch(MatchStatus.FINISHED), createMatch(MatchStatus.SCHEDULED));

        assertThat(Round.computeMatchStatus(matches)).isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void computeMatchStatus_staticVariant_ignoresAdvancedAndFinalized() {
        // Unlike the instance method, the static matches-only variant has no Round to short-circuit
        // on advanced/finalized — it always classifies purely from the match list.
        var matches = List.of(createMatch(MatchStatus.FINISHED), createMatch(MatchStatus.FINISHED));

        assertThat(Round.computeMatchStatus(matches)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void computeMatchStatus_staticVariant_returnsCompletedForNullOrEmpty() {
        assertThat(Round.computeMatchStatus(null)).isEqualTo(RoundStatus.COMPLETED);
        assertThat(Round.computeMatchStatus(List.of())).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void computeStatusAt_staysOpenBeforeTheFirstKickOff() {
        var matches = List.of(scheduledAt(NOW.plusSeconds(1)), scheduledAt(NOW.plusSeconds(3600)));

        assertThat(createRound().computeStatusAt(matches, NOW)).isEqualTo(RoundStatus.OPEN);
    }

    @Test
    void computeStatusAt_locksAtTheFirstKickOffWithLaterMatchesStillToCome() {
        assertThat(createRound().computeStatusAt(List.of(scheduledAt(NOW), scheduledAt(NOW.plusSeconds(3600))), NOW))
                .isEqualTo(RoundStatus.LOCKED);
        assertThat(createRound()
                        .computeStatusAt(
                                List.of(scheduledAt(NOW.plusSeconds(3600)), scheduledAt(NOW.minusSeconds(60))), NOW))
                .isEqualTo(RoundStatus.LOCKED);
    }

    @Test
    void computeStatusAt_ignoresAPostponedMatchPastItsKickOff() {
        var postponed = scheduledAt(NOW.minusSeconds(60)).toBuilder()
                .status(MatchStatus.POSTPONED)
                .build();

        assertThat(createRound().computeStatusAt(List.of(postponed, scheduledAt(NOW.plusSeconds(3600))), NOW))
                .isEqualTo(RoundStatus.OPEN);
    }

    @Test
    void computeStatusAt_keepsEveryStatusOtherThanOpen() {
        var due = List.of(scheduledAt(NOW));
        var finalized = createRound().toBuilder().finalized(true).build();

        assertThat(finalized.computeStatusAt(due, NOW)).isEqualTo(RoundStatus.FINALIZED);
        assertThat(finalized.toBuilder().advanced(true).build().computeStatusAt(due, NOW))
                .isEqualTo(RoundStatus.ADVANCED);
        assertThat(createRound().computeStatusAt(List.of(createMatch(MatchStatus.FINISHED)), NOW))
                .isEqualTo(RoundStatus.COMPLETED);
        assertThat(createRound().computeStatusAt(null, NOW)).isEqualTo(RoundStatus.COMPLETED);
    }

    @Test
    void computeStatus_ignoresTheClock_soFinalizationStaysFeedDriven() {
        assertThat(createRound().computeStatus(List.of(scheduledAt(Instant.EPOCH))))
                .isEqualTo(RoundStatus.OPEN);
    }

    private static Match scheduledAt(Instant kickOff) {
        return createMatch(MatchStatus.SCHEDULED).toBuilder()
                .kickOff(kickOff.atOffset(ZoneOffset.UTC))
                .build();
    }

    private static Round createRound() {
        return Round.builder()
                .id(UUID.randomUUID())
                .seasonId(UUID.randomUUID())
                .name("Round 1")
                .slug("round-1")
                .position(1)
                .finalized(false)
                .build();
    }

    private static Match createMatch(MatchStatus status) {
        return Match.builder().id(UUID.randomUUID()).status(status).build();
    }
}
