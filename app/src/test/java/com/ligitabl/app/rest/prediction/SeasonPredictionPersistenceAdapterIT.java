package com.ligitabl.app.rest.prediction;

import static com.ligitabl.app.testsupport.TestIds.randomPublicId;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.SeasonPredictionRepo;

@SpringBootTest
@DisplayName("SeasonPredictionPersistenceAdapter Integration Tests")
class SeasonPredictionPersistenceAdapterIT extends AbstractPostgresIT {

    private static final Instant SWAPPED_AT = Instant.parse("2026-01-15T12:00:00Z");

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SeasonPredictionRepo predictionRepo;

    private UUID seasonId;
    private UUID otherSeasonId;

    @BeforeEach
    void setup() {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);
        UUID competitionId = UUID.randomUUID();
        seasonId = UUID.randomUUID();
        otherSeasonId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_competition (pk_id, c_name, c_slug, c_code, c_phases, fk_active_season_id) VALUES (?,?,?,?,'[]'::jsonb,?)",
                competitionId,
                "PL",
                "premier-league",
                "PL",
                seasonId);
        insertSeason(seasonId, competitionId, 2025);
        insertSeason(otherSeasonId, competitionId, 2024);
    }

    @Test
    @DisplayName("setupAvailable survives a save, and is false on a row that never set it")
    void setupAvailable_roundTrips() {
        UUID withSetup = insertUser();
        UUID without = insertUser();
        predictionRepo.save(prediction(withSetup, seasonId, null).toBuilder()
                .setupAvailable(true)
                .build());
        jdbc.update(
                "INSERT INTO t_season_prediction (pk_id, fk_user_id, fk_season_id, c_current_rankings, c_at_round_number) VALUES (?,?,?,'[]'::jsonb,1)",
                UUID.randomUUID(),
                without,
                seasonId);

        SeasonPrediction saved =
                predictionRepo.findByUserAndSeason(withSetup, seasonId).orElseThrow();
        assertThat(saved.isSetupAvailable()).isTrue();
        assertThat(predictionRepo.findByUserAndSeason(without, seasonId).orElseThrow())
                .matches(p -> !p.isSetupAvailable());

        predictionRepo.save(saved.toBuilder().setupAvailable(false).build());
        assertThat(predictionRepo.findByUserAndSeason(withSetup, seasonId).orElseThrow())
                .matches(p -> !p.isSetupAvailable());
    }

    @Test
    @DisplayName("findActedUserIds returns only the asked-for users with a last swap in that season")
    void findActedUserIds() {
        UUID acted = insertUser();
        UUID idle = insertUser();
        UUID actedInAnotherSeason = insertUser();
        UUID notAskedFor = insertUser();
        predictionRepo.save(prediction(acted, seasonId, SWAPPED_AT));
        predictionRepo.save(prediction(idle, seasonId, null));
        predictionRepo.save(prediction(actedInAnotherSeason, otherSeasonId, SWAPPED_AT));
        predictionRepo.save(prediction(notAskedFor, seasonId, SWAPPED_AT));

        assertThat(predictionRepo.findActedUserIds(List.of(acted, idle, actedInAnotherSeason), seasonId))
                .containsExactly(acted);
        assertThat(predictionRepo.findActedUserIds(List.of(), seasonId)).isEmpty();
        assertThat(predictionRepo.findActedUserIds(List.of(acted), null)).isEmpty();
    }

    private static SeasonPrediction prediction(UUID userId, UUID seasonId, Instant lastSwapAt) {
        return SeasonPrediction.builder()
                .userId(userId)
                .seasonId(seasonId)
                .currentRankings(List.of())
                .lastSwapAt(lastSwapAt)
                .atRoundNumber(1)
                .build();
    }

    private void insertSeason(UUID id, UUID competitionId, int startYear) {
        jdbc.update(
                "INSERT INTO t_season (pk_id, c_client_id, fk_competition_id, c_name, c_slug, c_start_date, c_end_date, c_max_rounds, c_total_teams, c_initial_rankings, c_completed, c_current_match_day) VALUES (?,?,?,?,?,?,?,?,?,'[]'::jsonb,?,?)",
                id,
                startYear,
                competitionId,
                startYear + "/" + (startYear + 1) % 100,
                startYear + "-" + (startYear + 1) % 100,
                LocalDate.of(startYear, 8, 1),
                LocalDate.of(startYear + 1, 5, 31),
                38,
                12,
                false,
                1);
    }

    private UUID insertUser() {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_user (pk_id, c_email, c_password_hash, c_display_name, c_public_id, c_email_verified) VALUES (?,?,?,?,?,?)",
                id,
                id + "@example.com",
                "hash",
                "Test User",
                randomPublicId(),
                true);
        return id;
    }
}
