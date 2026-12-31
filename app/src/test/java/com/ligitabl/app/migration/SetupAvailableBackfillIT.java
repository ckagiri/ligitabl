package com.ligitabl.app.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.FixedClockConfig;
import com.ligitabl.app.testsupport.InPlaySeasonFixture;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.SeasonPredictionRepo;

import liquibase.Scope;
import liquibase.changelog.FastCheckService;
import liquibase.integration.spring.SpringLiquibase;

/** Reruns the shipped changeset over rows that look like those written before setups existed. */
@SpringBootTest
@Import(FixedClockConfig.class)
@DisplayName("Backfill of c_setup_available")
class SetupAvailableBackfillIT extends AbstractPostgresIT {

    private static final String CHANGESET = "20261230_1_backfill_setup_available";
    private static final Instant SWAPPED_AT = Instant.parse("2024-07-20T10:00:00Z");
    private static final String TABLE =
            """
            [{"code":"ARS","position":1},{"code":"MCI","position":2},\
            {"code":"LIV","position":3},{"code":"CHE","position":4}]""";

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SpringLiquibase liquibase;

    @Autowired
    SeasonPredictionRepo predictionRepo;

    @Autowired
    CompetitionDefaults competitionDefaults;

    private InPlaySeasonFixture season;

    @BeforeEach
    void setUp() {
        season = InPlaySeasonFixture.createFresh(jdbc, competitionDefaults.defaultCompetitionSlug());
    }

    @AfterEach
    void cleanUp() {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);
    }

    @Test
    @DisplayName("a pre-season registration gets the setup, whether or not they swapped in pre-season")
    void preSeasonRegistrationsGetTheSetup() throws Exception {
        UUID untouched = insertPrediction("untouched@example.com", 0, null);
        UUID swapped = insertPrediction("swapped@example.com", 0, SWAPPED_AT);

        rerunBackfill();

        assertThat(prediction(untouched).isSetupAvailable()).isTrue();
        assertThat(prediction(swapped).isSetupAvailable()).isTrue();
    }

    @Test
    @DisplayName("nothing but the flag changes on a pre-season registration")
    void keepsTheRestOfTheRow() throws Exception {
        UUID swapped = insertPrediction("swapped@example.com", 0, SWAPPED_AT);
        SeasonPrediction before = prediction(swapped);

        rerunBackfill();

        assertThat(prediction(swapped))
                .usingRecursiveComparison()
                .ignoringFields("setupAvailable", "updateDate")
                .isEqualTo(before);
    }

    @Test
    @DisplayName("a player whose table is already in a round is left alone")
    void playersInARoundAreUntouched() throws Exception {
        UUID joinedInSeason = insertPrediction("joined@example.com", 1, null);
        UUID swappedInSeason = insertPrediction("merged@example.com", 9, SWAPPED_AT);

        rerunBackfill();

        assertThat(prediction(joinedInSeason).isSetupAvailable()).isFalse();
        assertThat(prediction(swappedInSeason).isSetupAvailable()).isFalse();
    }

    private void rerunBackfill() throws Exception {
        assertThat(jdbc.update("DELETE FROM databasechangelog WHERE id = ?", CHANGESET))
                .as("changeset is in the master changelog")
                .isEqualTo(1);
        // Liquibase caches "up to date" for the whole JVM, and would skip the changeset.
        Scope.getCurrentScope().getSingleton(FastCheckService.class).clearCache();
        liquibase.afterPropertiesSet();
    }

    private SeasonPrediction prediction(UUID userId) {
        return predictionRepo.findByUserAndSeason(userId, season.seasonId).orElseThrow();
    }

    /** Leaves c_setup_available to its default, as the old code did. */
    private UUID insertPrediction(String email, int atRound, Instant lastSwapAt) {
        UUID userId = season.insertUser(email);
        jdbc.update(
                "INSERT INTO t_season_prediction (pk_id, fk_user_id, fk_season_id, c_initial_rankings,"
                        + " c_current_rankings, c_swaps, c_last_swap_at, c_at_round_number)"
                        + " VALUES (?,?,?,?::jsonb,?::jsonb,'[]'::jsonb,?,?)",
                UUID.randomUUID(),
                userId,
                season.seasonId,
                TABLE,
                TABLE,
                lastSwapAt == null ? null : Timestamp.from(lastSwapAt),
                atRound);
        return userId;
    }
}
