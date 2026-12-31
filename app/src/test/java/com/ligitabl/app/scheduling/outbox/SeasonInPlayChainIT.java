package com.ligitabl.app.scheduling.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;

import java.time.Clock;
import java.util.UUID;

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
 * The season-welcome chain end to end, against a real database:
 *
 * <pre>
 * SEASON_IN_PLAY  →  one event per recipient     [tx 1]
 * SEASON_WELCOME  →  render + send               [tx 2..]
 * </pre>
 */
@SpringBootTest
@DisplayName("Season welcome chain (real Postgres)")
class SeasonInPlayChainIT extends AbstractPostgresIT {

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

    private void enqueueSeasonInPlay(String key) throws Exception {
        outboxRepo.save(OutboxEvent.create(
                key,
                OutboxEventTypes.SEASON_IN_PLAY,
                "season",
                season.seasonId.toString(),
                objectMapper.writeValueAsString(new SeasonInPlayPayload(season.seasonId))));
    }

    /** One relay tick. The scheduled bean is absent in tests, so the job is driven by hand. */
    private void relayOnce() {
        OutboxRepo spied = spy(outboxRepo);
        doReturn(outboxRepo.claimBatchForProcessing(25)).when(spied).claimBatchForProcessing(25);
        JobHeartbeat heartbeat = new JobHeartbeat(clock);
        new OutboxRelayJob(spied, processor, clock, 25, new ScheduledJobRunner(heartbeat), heartbeat).relay();
    }

    private OutboxEvent stored(String key) {
        return outboxRepo.findByIdempotencyKey(key).orElseThrow();
    }

    private String welcomeKey(UUID userId) {
        return "season-welcome:%s:%s".formatted(userId, season.seasonId);
    }

    private int countEventsOfType(String type) {
        return jdbc.queryForObject("SELECT count(*) FROM t_outbox_event WHERE c_event_type = ?", Integer.class, type);
    }

    @Test
    @DisplayName("reaches a per-user welcome that renders and sends")
    void reachesAPerUserWelcomeEmail() throws Exception {
        UUID user = season.insertPreSeasonUser("chain@example.com");

        enqueueSeasonInPlay("season-in-play:chain");
        relayOnce(); // fan out to per-user events
        relayOnce(); // render + send

        assertThat(stored("season-in-play:chain").getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        assertThat(stored(welcomeKey(user)).getStatus())
                .as("template must render and the provider must accept it")
                .isEqualTo(OutboxEvent.Status.SENT);
    }

    @Test
    @DisplayName("a second season start produces no second welcome")
    void aSecondEventProducesNoDuplicateWelcome() throws Exception {
        season.insertPreSeasonUser("chain@example.com");

        enqueueSeasonInPlay("season-in-play:first");
        relayOnce();
        relayOnce();
        enqueueSeasonInPlay("season-in-play:second");
        relayOnce();
        relayOnce();

        assertThat(stored("season-in-play:second").getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        assertThat(countEventsOfType(OutboxEventTypes.SEASON_WELCOME)).isEqualTo(1);
    }

    @Test
    @DisplayName("gives nobody a table, and welcomes nobody without one")
    void aUserWithNoTableIsLeftAlone() throws Exception {
        UUID unregistered = season.insertUser("unregistered@example.com");

        enqueueSeasonInPlay("season-in-play:unregistered");
        relayOnce();

        assertThat(stored("season-in-play:unregistered").getStatus()).isEqualTo(OutboxEvent.Status.SENT);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM t_season_prediction", Integer.class))
                .isZero();
        assertThat(outboxRepo.findByIdempotencyKey(welcomeKey(unregistered))).isEmpty();
    }
}
