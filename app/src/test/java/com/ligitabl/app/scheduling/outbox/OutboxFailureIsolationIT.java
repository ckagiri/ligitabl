package com.ligitabl.app.scheduling.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

import java.time.Clock;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.scheduling.health.JobHeartbeat;
import com.ligitabl.app.scheduling.health.ScheduledJobRunner;
import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.InPlaySeasonFixture;
import com.ligitabl.app.usecase.shared.outbox.OutboxEventTypes;
import com.ligitabl.app.usecase.shared.outbox.SeasonInPlayPayload;
import com.ligitabl.model.outbox.OutboxEvent;
import com.ligitabl.model.repo.OutboxRepo;

/**
 * What happens to the outbox when a batch dies mid-flight. Only real PostgreSQL shows it: the
 * mechanism is server-side transaction abort ({@code current transaction is aborted}), which mocks
 * cannot reproduce.
 *
 * <p>The poison is a trigger raising on the welcome events' insert, standing in for any database
 * error mid-batch; a unique violation won't do, because {@code OutboxRepo.save} ignores conflicts.
 * Everything after the raise is production code:
 *
 * <ol>
 *   <li>the fan-out logs the error per user and carries on, though the transaction is dead;
 *   <li>{@code markSent} fails for that reason, then {@code recordFailure} does too, so the exception
 *       escapes {@code processOne};
 *   <li>{@link OutboxRelayJob} records the failure from outside the rolled-back transaction.
 * </ol>
 */
@SpringBootTest
@DisplayName("Outbox failure isolation (real Postgres)")
class OutboxFailureIsolationIT extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    OutboxRepo outboxRepo;

    @Autowired
    OutboxEventProcessor processor;

    @Autowired
    Clock clock;

    @Autowired
    CompetitionDefaults competitionDefaults;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private InPlaySeasonFixture season;

    @BeforeEach
    void setup() {
        season = InPlaySeasonFixture.createFresh(jdbc, competitionDefaults.defaultCompetitionSlug());
    }

    @AfterEach
    void dropPoison() {
        jdbc.execute("DROP TRIGGER IF EXISTS it_poison_trg ON t_outbox_event");
    }

    /** Any server-side error inside the batch's transaction will do; a trigger just guarantees one. */
    private void poisonWelcomeInserts() {
        jdbc.execute("CREATE OR REPLACE FUNCTION it_poison() RETURNS trigger AS $$ "
                + "BEGIN RAISE EXCEPTION 'it-poison'; END $$ LANGUAGE plpgsql");
        jdbc.execute("CREATE TRIGGER it_poison_trg BEFORE INSERT ON t_outbox_event "
                + "FOR EACH ROW WHEN (NEW.c_event_type = 'SEASON_WELCOME') EXECUTE FUNCTION it_poison()");
    }

    private OutboxEvent saveEvent(String key, String type, String payload) {
        OutboxEvent event = OutboxEvent.create(key, type, "season", season.seasonId.toString(), payload);
        outboxRepo.save(event);
        return event;
    }

    private String seasonInPlayPayload() throws Exception {
        return objectMapper.writeValueAsString(new SeasonInPlayPayload(season.seasonId));
    }

    private OutboxEvent stored(String key) {
        return outboxRepo.findByIdempotencyKey(key).orElseThrow();
    }

    private int countWelcomes() {
        return jdbc.queryForObject(
                "SELECT count(*) FROM t_outbox_event WHERE c_event_type = ?",
                Integer.class,
                OutboxEventTypes.SEASON_WELCOME);
    }

    /**
     * The relay bean is absent in tests and batch order must be deterministic, so only
     * {@code claimBatchForProcessing} is spied; everything else hits the real database.
     */
    private void relay(List<OutboxEvent> batch) {
        OutboxRepo spied = spy(outboxRepo);
        doReturn(batch).when(spied).claimBatchForProcessing(25);
        JobHeartbeat heartbeat = new JobHeartbeat(clock);
        new OutboxRelayJob(spied, processor, clock, 25, new ScheduledJobRunner(heartbeat), heartbeat).relay();
    }

    private void relayClaimed() {
        relay(outboxRepo.claimBatchForProcessing(10));
    }

    @Test
    @DisplayName("A poisoned event lands FAILED with backoff rather than stranded PROCESSING")
    void poisonedEventIsMarkedFailedOutOfBand() throws Exception {
        season.insertPreSeasonUser("first@example.com");
        season.insertPreSeasonUser("second@example.com");
        poisonWelcomeInserts();

        saveEvent("season-in-play:poison", OutboxEventTypes.SEASON_IN_PLAY, seasonInPlayPayload());
        relayClaimed();

        OutboxEvent event = stored("season-in-play:poison");
        assertThat(event.getStatus())
                .as("must not be left PROCESSING awaiting the 10-minute stuck sweep")
                .isEqualTo(OutboxEvent.Status.FAILED);
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getLastError()).isNotBlank();
        assertThat(countWelcomes()).isZero();
    }

    @Test
    @DisplayName("A poisoned event does not strand the rest of its claimed batch")
    void poisonedEventDoesNotStrandItsBatchMates() throws Exception {
        season.insertPreSeasonUser("first@example.com");
        poisonWelcomeInserts();

        saveEvent("season-in-play:poison", OutboxEventTypes.SEASON_IN_PLAY, seasonInPlayPayload());
        saveEvent("mystery:1", "MYSTERY", "{}");

        List<OutboxEvent> claimed = outboxRepo.claimBatchForProcessing(10);
        assertThat(claimed).hasSize(2);

        // Order is pinned rather than assumed: RETURNING makes no ordering guarantee, and if the
        // healthy event happened to run first the test would pass without the guard.
        List<OutboxEvent> poisonFirst = claimed.stream()
                .sorted((a, b) -> Boolean.compare(
                        !OutboxEventTypes.SEASON_IN_PLAY.equals(a.getEventType()),
                        !OutboxEventTypes.SEASON_IN_PLAY.equals(b.getEventType())))
                .toList();

        relay(poisonFirst);

        assertThat(stored("season-in-play:poison").getStatus()).isEqualTo(OutboxEvent.Status.FAILED);
        assertThat(stored("mystery:1").getStatus())
                .as("claimed after the poisoned event, so it would be lost without the relay guard")
                .isEqualTo(OutboxEvent.Status.DEAD_LETTER);
    }

    @Test
    @DisplayName("A retry after the poison clears succeeds, because nothing was half-written")
    void retryAfterPoisonClearsSucceeds() throws Exception {
        // The other half of "it rolls back": rolling back is only useful if the retry then works.
        season.insertPreSeasonUser("retrying@example.com");
        poisonWelcomeInserts();

        saveEvent("season-in-play:retry", OutboxEventTypes.SEASON_IN_PLAY, seasonInPlayPayload());
        relayClaimed();
        assertThat(stored("season-in-play:retry").getStatus()).isEqualTo(OutboxEvent.Status.FAILED);

        dropPoison();
        // markFailed pushes availability into the future, so re-claim by hand rather than wait.
        relay(List.of(stored("season-in-play:retry")));

        assertThat(stored("season-in-play:retry").getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        assertThat(countWelcomes()).isEqualTo(1);
    }
}
