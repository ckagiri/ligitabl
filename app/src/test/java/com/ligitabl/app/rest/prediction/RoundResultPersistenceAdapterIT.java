package com.ligitabl.app.rest.prediction;

import static com.ligitabl.app.testsupport.TestIds.randomPublicId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.RoundSubmission;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.query.GameweekResult;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

@SpringBootTest
@DisplayName("RoundResultPersistenceAdapter Integration Tests")
class RoundResultPersistenceAdapterIT extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    SeasonPredictionRepo predictionRepo;

    @Autowired
    RoundSubmissionRepo submissionRepo;

    @Autowired
    RoundResultRepo resultRepo;

    private final UUID userId = UUID.randomUUID();
    private final UUID lastSeason = UUID.randomUUID();
    private final UUID thisSeason = UUID.randomUUID();

    @BeforeEach
    void setup() {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);

        UUID competitionId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_competition (pk_id, c_name, c_slug, c_code, c_phases, fk_active_season_id) VALUES (?,?,?,?,'[]'::jsonb,?)",
                competitionId,
                "PL",
                "premier-league",
                "PL",
                thisSeason);
        insertSeason(lastSeason, competitionId, 1, 2025);
        insertSeason(thisSeason, competitionId, 2, 2026);
        insertUser(userId, "player@test.com");
    }

    @Test
    @DisplayName("a gameweek scored in two seasons gives each season its own result")
    void findByUserAndSeasonAndRound_keepsSeasonsApart() {
        score(userId, lastSeason, 5, 120);
        score(userId, thisSeason, 5, 160);

        assertThat(totalScore(lastSeason, 5)).contains(120);
        assertThat(totalScore(thisSeason, 5)).contains(160);
    }

    @Test
    @DisplayName("a player's gameweeks come back in order, for one season, up to the cut-off")
    void findGameweekResults_inRoundOrder() {
        UUID rival = UUID.randomUUID();
        insertUser(rival, "rival@test.com");
        score(userId, lastSeason, 2, 100);
        score(rival, thisSeason, 2, 110);
        score(userId, thisSeason, 7, 170);
        score(userId, thisSeason, 2, 120);
        score(userId, thisSeason, 10, 180);
        score(userId, thisSeason, 11, 190);

        assertThat(resultRepo.findGameweekResults(userId, thisSeason, 10))
                .extracting(GameweekResult::round, gameweek -> gameweek.result().getTotalScore())
                .containsExactly(tuple(2, 120), tuple(7, 170), tuple(10, 180));
    }

    private Optional<Integer> totalScore(UUID seasonId, int round) {
        return resultRepo.findByUserAndSeasonAndRound(userId, seasonId, round).map(RoundResult::getTotalScore);
    }

    private void score(UUID player, UUID seasonId, int round, int totalScore) {
        UUID predictionId = predictionRepo
                .findByUserAndSeason(player, seasonId)
                .map(SeasonPrediction::getId)
                .orElseGet(() -> savePrediction(player, seasonId));
        RoundSubmission submission = submissionRepo.save(RoundSubmission.builder()
                .userId(player)
                .seasonId(seasonId)
                .seasonPredictionId(predictionId)
                .roundPosition(round)
                .rankings(List.of())
                .build());
        resultRepo.save(RoundResult.builder()
                .roundSubmissionId(submission.getId())
                .rankings(List.of())
                .totalScore(totalScore)
                .build());
    }

    private UUID savePrediction(UUID player, UUID seasonId) {
        UUID id = UUID.randomUUID();
        predictionRepo.save(SeasonPrediction.builder()
                .id(id)
                .userId(player)
                .seasonId(seasonId)
                .initialRankings(List.of())
                .currentRankings(List.of())
                .swaps(List.of())
                .rankingsRound(1)
                .build());
        return id;
    }

    private void insertSeason(UUID id, UUID competitionId, int clientId, int startYear) {
        jdbc.update(
                "INSERT INTO t_season (pk_id, c_client_id, fk_competition_id, c_name, c_slug, c_start_date, c_end_date, c_max_rounds, c_total_teams, c_initial_rankings, c_completed, c_current_match_day) VALUES (?,?,?,?,?,?,?,?,?,'[]'::jsonb,?,?)",
                id,
                clientId,
                competitionId,
                startYear + "/" + (startYear + 1) % 100,
                startYear + "-" + (startYear + 1) % 100,
                LocalDate.of(startYear, 8, 1),
                LocalDate.of(startYear + 1, 5, 31),
                38,
                20,
                false,
                1);
    }

    private void insertUser(UUID id, String email) {
        jdbc.update(
                "INSERT INTO t_user (pk_id, c_email, c_password_hash, c_display_name, c_public_id, c_email_verified) VALUES (?,?,?,?,?,?)",
                id,
                email,
                "hash",
                "Player",
                randomPublicId(),
                true);
    }
}
