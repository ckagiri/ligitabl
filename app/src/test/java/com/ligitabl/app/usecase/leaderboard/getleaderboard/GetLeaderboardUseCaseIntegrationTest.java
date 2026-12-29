package com.ligitabl.app.usecase.leaderboard.getleaderboard;

import static com.ligitabl.app.testsupport.TestIds.randomPublicId;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ligitabl.app.config.CompetitionDefaults;
import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.model.domain.contest.Entry;
import com.ligitabl.model.domain.league.CompetitionPhaseFixtures;
import com.ligitabl.model.domain.league.PhaseType;
import com.ligitabl.model.domain.league.RoundSpan;
import com.ligitabl.model.domain.league.TeamRank;
import com.ligitabl.model.domain.prediction.ResultTeamRank;
import com.ligitabl.model.domain.prediction.RoundResult;
import com.ligitabl.model.domain.prediction.RoundSubmission;
import com.ligitabl.model.domain.prediction.SeasonPrediction;
import com.ligitabl.model.repo.EntryRepo;
import com.ligitabl.model.repo.RoundResultRepo;
import com.ligitabl.model.repo.RoundSubmissionRepo;
import com.ligitabl.model.repo.SeasonPredictionRepo;

@SpringBootTest
@DisplayName("GetLeaderboardUseCase Integration Tests")
class GetLeaderboardUseCaseIntegrationTest extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    GetLeaderboardUseCase useCase;

    @Autowired
    CompetitionDefaults competitionDefaults;

    @Autowired
    EntryRepo entryRepo;

    @Autowired
    SeasonPredictionRepo seasonPredictionRepo;

    @Autowired
    RoundSubmissionRepo roundSubmissionRepo;

    @Autowired
    RoundResultRepo roundResultRepo;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private UUID competitionId;
    private UUID seasonId;
    private UUID contestId;

    private UUID aliceId;
    private UUID bobId;
    private UUID charlieId;

    private UUID alicePredictionId;
    private UUID bobPredictionId;
    private UUID charliePredictionId;

    private void ensureAdvancedRound(int roundPosition) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM t_round WHERE fk_season_id = ? AND c_position = ?",
                Integer.class,
                seasonId,
                roundPosition);

        if (count != null && count > 0) {
            jdbc.update(
                    "UPDATE t_round SET c_is_finalized = true, c_advanced = true WHERE fk_season_id = ? AND c_position = ?",
                    seasonId,
                    roundPosition);
            return;
        }

        jdbc.update(
                "INSERT INTO t_round (pk_id, fk_season_id, c_name, c_slug, c_position, c_is_finalized, c_advanced) VALUES (?,?,?,?,?,?,?)",
                UUID.randomUUID(),
                seasonId,
                "Round " + roundPosition,
                "round-" + roundPosition,
                roundPosition,
                true,
                true);
    }

    private UUID insertRound(int roundPosition, boolean finalized) {
        UUID roundId = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_round (pk_id, fk_season_id, c_name, c_slug, c_position, c_is_finalized) VALUES (?,?,?,?,?,?)",
                roundId,
                seasonId,
                "Round " + roundPosition,
                "round-" + roundPosition,
                roundPosition,
                finalized);
        return roundId;
    }

    @BeforeEach
    void setup() throws Exception {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);

        competitionId = UUID.randomUUID();
        seasonId = UUID.randomUUID();
        contestId = UUID.randomUUID();

        insertCompetitionSeasonAndContest(defaultPhasesJson());

        aliceId = insertUser("alice@example.com", "Alice");
        bobId = insertUser("bob@example.com", "Bob");
        charlieId = insertUser("charlie@example.com", "Charlie");

        alicePredictionId = createPrediction(aliceId);
        bobPredictionId = createPrediction(bobId);
        charliePredictionId = createPrediction(charlieId);

        entryRepo.save(Entry.builder()
                .userId(aliceId)
                .contestId(contestId)
                .joinedAtRound(1)
                .build());
        entryRepo.save(Entry.builder()
                .userId(bobId)
                .contestId(contestId)
                .joinedAtRound(1)
                .build());
        entryRepo.save(Entry.builder()
                .userId(charlieId)
                .contestId(contestId)
                .joinedAtRound(1)
                .build());
    }

    @Test
    @DisplayName("returns full season leaderboard when no phase specified")
    void returnsFullSeasonLeaderboardByDefault() {
        // Alice: round 1 + 38
        createResult(aliceId, alicePredictionId, 1, 40, 4, 1);
        createResult(aliceId, alicePredictionId, 38, 40, 4, 1);

        // Bob: round 1 + 38 (slightly worse)
        createResult(bobId, bobPredictionId, 1, 35, 3, 1);
        createResult(bobId, bobPredictionId, 38, 35, 3, 1);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var leaderboard = result.get();

        assertThat(leaderboard.contestId()).isEqualTo(contestId);
        assertThat(leaderboard.phase().getCode()).isEqualTo("FS");
        assertThat(leaderboard.phase().getName()).isEqualTo("Full Season");
        assertThat(leaderboard.phase().getFrom()).isEqualTo(1);
        assertThat(leaderboard.phase().getTo()).isEqualTo(38);

        // Alice and Bob scored; Charlie has an entry+prediction but no results → unscored
        assertThat(leaderboard.rankings()).hasSize(3);
        assertThat(leaderboard.rankings().get(0).displayName()).isEqualTo("Alice");
        assertThat(leaderboard.rankings().get(0).scored()).isTrue();
        assertThat(leaderboard.rankings().get(0).totalScore()).isEqualTo(80);
        assertThat(leaderboard.rankings().get(1).displayName()).isEqualTo("Bob");
        assertThat(leaderboard.rankings().get(1).totalScore()).isEqualTo(70);
        assertThat(leaderboard.rankings().get(2).scored()).isFalse();
    }

    @Test
    @DisplayName("returns Q1 leaderboard for rounds 1-10")
    void returnsQ1Leaderboard() {
        createResults(aliceId, alicePredictionId, 1, 10, 10);
        createResults(bobId, bobPredictionId, 1, 10, 20);
        createResults(charlieId, charliePredictionId, 1, 10, 5);

        var result = useCase.execute(new GetLeaderboardQuery("Q1"));

        assertThat(result.isRight()).isTrue();
        var leaderboard = result.get();

        assertThat(leaderboard.phase().getCode()).isEqualTo("Q1");
        assertThat(leaderboard.phase().getName()).isEqualTo("Quarter 1");
        assertThat(leaderboard.phase().getFrom()).isEqualTo(1);
        assertThat(leaderboard.phase().getTo()).isEqualTo(10);

        assertThat(leaderboard.rankings()).hasSize(3);
        assertThat(leaderboard.rankings().get(0).displayName()).isEqualTo("Bob");
        assertThat(leaderboard.rankings().get(0).totalScore()).isEqualTo(200);
        assertThat(leaderboard.rankings().get(1).displayName()).isEqualTo("Alice");
        assertThat(leaderboard.rankings().get(1).totalScore()).isEqualTo(100);
        assertThat(leaderboard.rankings().get(2).displayName()).isEqualTo("Charlie");
        assertThat(leaderboard.rankings().get(2).totalScore()).isEqualTo(50);
    }

    @Test
    @DisplayName("returns Q2 leaderboard for rounds 11-20")
    void returnsQ2Leaderboard() {
        createResults(aliceId, alicePredictionId, 11, 20, 50);
        createResults(bobId, bobPredictionId, 11, 20, 40);
        createResults(charlieId, charliePredictionId, 11, 20, 45);

        var result = useCase.execute(new GetLeaderboardQuery("Q2"));

        assertThat(result.isRight()).isTrue();
        var leaderboard = result.get();

        assertThat(leaderboard.phase().getCode()).isEqualTo("Q2");
        assertThat(leaderboard.phase().getName()).isEqualTo("Quarter 2");
        assertThat(leaderboard.phase().getFrom()).isEqualTo(11);
        assertThat(leaderboard.phase().getTo()).isEqualTo(20);

        assertThat(leaderboard.rankings()).hasSize(3);
        assertThat(leaderboard.rankings().get(0).displayName()).isEqualTo("Alice");
        assertThat(leaderboard.rankings().get(0).totalScore()).isEqualTo(500);
    }

    @Test
    @DisplayName("defaults to previous round phase when current round is not finalized")
    void defaultsToPreviousRoundPhaseWhenCurrentRoundIsNotFinalized() {
        UUID round11Id = insertRound(11, false);
        jdbc.update("UPDATE t_season SET fk_current_round_id = ? WHERE pk_id = ?", round11Id, seasonId);

        // Round 10 is in Q1; current round is 11 (Q2) but not finalized, so default phase should be Q1.
        createResult(aliceId, alicePredictionId, 10, 25, 0, 0);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var leaderboard = result.get();
        assertThat(leaderboard.phase().getCode()).isEqualTo("Q1");
        assertThat(leaderboard.phase().getFrom()).isEqualTo(1);
        assertThat(leaderboard.phase().getTo()).isEqualTo(10);
    }

    @Test
    @DisplayName("opens on the preferred group when no phase is specified")
    void opensOnPreferredGroup() {
        UUID round15Id = insertRound(15, true);
        jdbc.update("UPDATE t_season SET fk_current_round_id = ? WHERE pk_id = ?", round15Id, seasonId);

        var fullSeason = useCase.execute(new GetLeaderboardQuery(null, null, null, null, PhaseType.FULL_SEASON));
        var quarter = useCase.execute(new GetLeaderboardQuery(null, null, null, null, PhaseType.QUARTER));

        assertThat(fullSeason.get().phase().getCode()).isEqualTo("FS");
        assertThat(quarter.get().phase().getCode()).isEqualTo("Q2");
    }

    @Test
    @DisplayName("an explicit phase wins over the preferred group")
    void explicitPhaseWinsOverPreferredGroup() {
        var result = useCase.execute(new GetLeaderboardQuery("Q2", null, null, null, PhaseType.FULL_SEASON));

        assertThat(result.get().phase().getCode()).isEqualTo("Q2");
    }

    @Test
    @DisplayName("a preferred group with no current phase falls back to the default")
    void preferredGroupWithoutCurrentPhaseFallsBack() {
        // No current round: there is no quarter to place, so the default (FS) applies.
        var result = useCase.execute(new GetLeaderboardQuery(null, null, null, null, PhaseType.QUARTER));

        assertThat(result.get().phase().getCode()).isEqualTo("FS");
    }

    @Test
    @DisplayName("halves are hidden in GW19, before and after it is finalized")
    void halvesHiddenInRound19() {
        for (boolean finalized : List.of(false, true)) {
            setRealPhasesAndCurrentRound(19, finalized);

            var leaderboard = useCase.execute(new GetLeaderboardQuery(null)).get();

            assertThat(leaderboard.phases()).extracting(RoundSpan::getCode).doesNotContain("H1", "H2");
            assertThat(leaderboard.currentHalf()).isNull();
            assertThat(useCase.execute(new GetLeaderboardQuery("H1")).getLeft())
                    .isInstanceOf(GetLeaderboardError.InvalidPhase.class);
        }
    }

    @Test
    @DisplayName("halves are shown as soon as GW20 is current, with H1 current until it is finalized")
    void halvesShownFromRound20() {
        setRealPhasesAndCurrentRound(20, false);
        var underWay = useCase.execute(new GetLeaderboardQuery(null)).get();

        setRealPhasesAndCurrentRound(20, true);
        var finalized = useCase.execute(new GetLeaderboardQuery(null)).get();

        assertThat(underWay.phases()).extracting(RoundSpan::getCode).contains("H1", "H2");
        assertThat(underWay.currentHalf().getCode()).isEqualTo("H1");
        assertThat(underWay.phase().getCode()).isEqualTo("S4");
        assertThat(finalized.currentHalf().getCode()).isEqualTo("H2");
        assertThat(finalized.phase().getCode()).isEqualTo("S5");
    }

    @Test
    @DisplayName("halves stay until the last round is finalized")
    void halvesShownAtTheEndOfTheSeason() {
        setRealPhasesAndCurrentRound(38, true);

        var leaderboard = useCase.execute(new GetLeaderboardQuery(null)).get();

        assertThat(leaderboard.currentHalf().getCode()).isEqualTo("H2");
    }

    @Test
    @DisplayName("H1 sums GW1-19 and H2 sums GW20-38")
    void halvesSumTheirOwnRounds() {
        createResult(aliceId, alicePredictionId, 1, 10, 0, 0);
        createResult(aliceId, alicePredictionId, 19, 20, 0, 0);
        createResult(aliceId, alicePredictionId, 20, 40, 0, 0);
        createResult(aliceId, alicePredictionId, 38, 80, 0, 0);
        setRealPhasesAndCurrentRound(38, true);

        var firstHalf = useCase.execute(new GetLeaderboardQuery("H1")).get();
        var secondHalf = useCase.execute(new GetLeaderboardQuery("H2")).get();

        assertThat(firstHalf.rankings().get(0).totalScore()).isEqualTo(30);
        assertThat(secondHalf.rankings().get(0).totalScore()).isEqualTo(120);
    }

    @Test
    @DisplayName("a preferred half opens the current one, and falls back to the sprint while halves are hidden")
    void preferredHalf() {
        var query = new GetLeaderboardQuery(null, null, null, null, PhaseType.HALF);

        setRealPhasesAndCurrentRound(19, true);
        assertThat(useCase.execute(query).get().phase().getCode()).isEqualTo("S4");

        setRealPhasesAndCurrentRound(20, false);
        assertThat(useCase.execute(query).get().phase().getCode()).isEqualTo("H1");

        setRealPhasesAndCurrentRound(20, true);
        assertThat(useCase.execute(query).get().phase().getCode()).isEqualTo("H2");
    }

    @Test
    @DisplayName("ranks by total zeroes when scores are tied")
    void ranksByTotalZeroesWhenScoresTied() {
        // Same score, different zeroes
        createResult(aliceId, alicePredictionId, 1, 100, 10, 5);
        createResult(bobId, bobPredictionId, 1, 100, 12, 5);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var rankings = result.get().rankings();

        // Charlie has no results → unscored, ranked below Alice and Bob
        assertThat(rankings).hasSize(3);
        assertThat(rankings.get(0).displayName()).isEqualTo("Bob");
        assertThat(rankings.get(0).totalZeroes()).isEqualTo(12);
        assertThat(rankings.get(1).displayName()).isEqualTo("Alice");
        assertThat(rankings.get(1).totalZeroes()).isEqualTo(10);
        assertThat(rankings.get(2).scored()).isFalse();
    }

    @Test
    @DisplayName("ranks by total swaps when scores and zeroes are tied")
    void ranksByTotalSwapsWhenScoreAndZeroesTied() {
        // Same score and zeroes, different swaps (fewer swaps is better)
        createResult(aliceId, alicePredictionId, 1, 100, 10, 5);
        createResult(bobId, bobPredictionId, 1, 100, 10, 3);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var rankings = result.get().rankings();

        // Charlie has no results → unscored, ranked below Alice and Bob
        assertThat(rankings).hasSize(3);
        assertThat(rankings.get(0).displayName()).isEqualTo("Bob");
        assertThat(rankings.get(0).totalSwaps()).isEqualTo(3);
        assertThat(rankings.get(1).displayName()).isEqualTo("Alice");
        assertThat(rankings.get(1).totalSwaps()).isEqualTo(5);
        assertThat(rankings.get(2).scored()).isFalse();
    }

    @Test
    @DisplayName("ranks by max score when all other stats are tied")
    void ranksByMaxScoreWhenAllOtherStatsTied() {
        // Totals tied (100), zeroes tied (0), swaps tied (0) but max score differs.
        // Alice scores 50 + 50 (max 50)
        createResult(aliceId, alicePredictionId, 1, 50, 0, 0);
        createResult(aliceId, alicePredictionId, 2, 50, 0, 0);

        // Bob scores 0 + 100 (max 100)
        createResult(bobId, bobPredictionId, 1, 0, 0, 0);
        createResult(bobId, bobPredictionId, 2, 100, 0, 0);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var rankings = result.get().rankings();

        // Charlie has no results → unscored, ranked below Alice and Bob
        assertThat(rankings).hasSize(3);
        assertThat(rankings.get(0).displayName()).isEqualTo("Bob");
        assertThat(rankings.get(0).maxScore()).isEqualTo(100);
        assertThat(rankings.get(1).displayName()).isEqualTo("Alice");
        assertThat(rankings.get(1).maxScore()).isEqualTo(50);
        assertThat(rankings.get(2).scored()).isFalse();
    }

    @Test
    @DisplayName("calculates position movement using advanced rounds only")
    void calculatesPositionMovement() {
        // Round 1 standings: Alice (1st), Bob (2nd), Charlie (3rd)
        createResult(aliceId, alicePredictionId, 1, 50, 0, 0);
        createResult(bobId, bobPredictionId, 1, 40, 0, 0);
        createResult(charlieId, charliePredictionId, 1, 30, 0, 0);

        // Round 2 totals:
        // Bob: 40 + 60 = 100 (moves up 1)
        // Alice: 50 + 30 = 80 (moves down 1)
        // Charlie: 30 + 25 = 55 (no movement)
        createResult(aliceId, alicePredictionId, 2, 30, 0, 0);
        createResult(bobId, bobPredictionId, 2, 60, 0, 0);
        createResult(charlieId, charliePredictionId, 2, 25, 0, 0);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        var rankings = result.get().rankings();

        assertThat(rankings).hasSize(3);

        assertThat(rankings.get(0).displayName()).isEqualTo("Bob");
        assertThat(rankings.get(0).position()).isEqualTo(1);
        assertThat(rankings.get(0).movement()).isEqualTo(1);

        assertThat(rankings.get(1).displayName()).isEqualTo("Alice");
        assertThat(rankings.get(1).position()).isEqualTo(2);
        assertThat(rankings.get(1).movement()).isEqualTo(-1);

        assertThat(rankings.get(2).displayName()).isEqualTo("Charlie");
        assertThat(rankings.get(2).position()).isEqualTo(3);
        assertThat(rankings.get(2).movement()).isEqualTo(0);
    }

    @Test
    @DisplayName("returns participants as unscored when no submissions exist")
    void returnsUnscoredParticipantsWhenNoSubmissions() {
        // Alice, Bob, Charlie have predictions and entries but no round results yet
        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isRight()).isTrue();
        assertThat(result.get().rankings()).hasSize(3);
        assertThat(result.get().rankings()).allMatch(e -> !e.scored());
    }

    @Test
    @DisplayName("calculates movement within the requested phase using advanced rounds only")
    void calculatesMovementWithinPhase() {
        // Build up Q1 such that after round 9 Alice leads, but after adding round 10 Bob overtakes.
        createResults(aliceId, alicePredictionId, 1, 9, 10); // 90
        createResults(bobId, bobPredictionId, 1, 9, 9); // 81

        createResult(aliceId, alicePredictionId, 10, 0, 0, 0);
        createResult(bobId, bobPredictionId, 10, 20, 0, 0);

        var result = useCase.execute(new GetLeaderboardQuery("Q1"));

        assertThat(result.isRight()).isTrue();
        var leaderboard = result.get();

        // Alice and Bob scored; Charlie has no results in Q1 → unscored
        assertThat(leaderboard.rankings()).hasSize(3);
        assertThat(leaderboard.rankings().get(0).displayName()).isEqualTo("Bob");
        assertThat(leaderboard.rankings().get(0).movement()).isEqualTo(1);

        assertThat(leaderboard.rankings().get(1).displayName()).isEqualTo("Alice");
        assertThat(leaderboard.rankings().get(1).movement()).isEqualTo(-1);

        assertThat(leaderboard.rankings().get(2).scored()).isFalse();
    }

    @Test
    @DisplayName("returns InvalidPhase when phase code is unknown")
    void returnsInvalidPhase() {
        var result = useCase.execute(new GetLeaderboardQuery("Q9"));
        assertThat(result.isLeft()).isTrue();
        assertThat(result.getLeft()).isInstanceOf(GetLeaderboardError.InvalidPhase.class);
    }

    @Test
    @DisplayName("returns PhasesNotConfigured when competition has no phases")
    void returnsPhasesNotConfigured() throws Exception {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);

        competitionId = UUID.randomUUID();
        seasonId = UUID.randomUUID();
        contestId = UUID.randomUUID();

        insertCompetitionSeasonAndContest("[]");

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isLeft()).isTrue();
        assertThat(result.getLeft()).isInstanceOf(GetLeaderboardError.PhasesNotConfigured.class);
    }

    @Test
    @DisplayName("returns DefaultCompetitionNotFound when the default competition does not exist")
    void returnsDefaultCompetitionNotFound() {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);

        var result = useCase.execute(new GetLeaderboardQuery(null));

        assertThat(result.isLeft()).isTrue();
        assertThat(result.getLeft()).isInstanceOf(GetLeaderboardError.DefaultCompetitionNotFound.class);
    }

    /** Swaps this class's quarters-only phases for the Premier League's, where H2 starts at GW20. */
    private void setRealPhasesAndCurrentRound(int position, boolean finalized) {
        ensureAdvancedRound(position);
        jdbc.update(
                "UPDATE t_round SET c_is_finalized = ? WHERE fk_season_id = ? AND c_position = ?",
                finalized,
                seasonId,
                position);
        jdbc.update(
                "UPDATE t_season SET fk_current_round_id ="
                        + " (SELECT pk_id FROM t_round WHERE fk_season_id = ? AND c_position = ?) WHERE pk_id = ?",
                seasonId,
                position,
                seasonId);
        jdbc.update(
                "UPDATE t_competition SET c_phases = ?::jsonb WHERE pk_id = ?",
                toJson(CompetitionPhaseFixtures.phases()),
                competitionId);
    }

    private String defaultPhasesJson() {
        var phases = List.of(
                RoundSpan.builder()
                        .code("FS")
                        .name("Full Season")
                        .type(PhaseType.FULL_SEASON)
                        .from(1)
                        .to(38)
                        .build(),
                RoundSpan.builder()
                        .code("Q1")
                        .name("Quarter 1")
                        .type(PhaseType.QUARTER)
                        .from(1)
                        .to(10)
                        .build(),
                RoundSpan.builder()
                        .code("Q2")
                        .name("Quarter 2")
                        .type(PhaseType.QUARTER)
                        .from(11)
                        .to(20)
                        .build(),
                RoundSpan.builder()
                        .code("Q3")
                        .name("Quarter 3")
                        .type(PhaseType.QUARTER)
                        .from(21)
                        .to(30)
                        .build(),
                RoundSpan.builder()
                        .code("Q4")
                        .name("Quarter 4")
                        .type(PhaseType.QUARTER)
                        .from(31)
                        .to(38)
                        .build());
        return toJson(phases);
    }

    private String toJson(List<RoundSpan> phases) {
        try {
            return objectMapper.writeValueAsString(phases);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize phases", e);
        }
    }

    private void insertCompetitionSeasonAndContest(String phasesJson) {
        jdbc.update(
                "INSERT INTO t_competition (pk_id, c_name, c_slug, c_code, c_phases, fk_active_season_id) VALUES (?,?,?,?, ?::jsonb, ?)",
                competitionId,
                "Premier League",
                competitionDefaults.defaultCompetitionSlug(),
                "PL",
                phasesJson,
                seasonId);

        jdbc.update(
                "INSERT INTO t_season (pk_id, c_client_id, fk_competition_id, c_name, c_slug, c_start_date, c_end_date, c_max_rounds, c_total_teams, c_initial_rankings, c_completed, fk_current_round_id, c_current_match_day) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
                seasonId,
                1,
                competitionId,
                "2024/25",
                "2024-25",
                LocalDate.of(2024, 8, 1),
                LocalDate.of(2025, 5, 31),
                38,
                12,
                "[]",
                false,
                null,
                1);

        jdbc.update(
                "INSERT INTO t_contest (pk_id, fk_season_id, c_name, c_is_private, c_join_code, c_from_round_position, c_to_round_position, c_max_entries) VALUES (?,?,?,?,?,?,?,?)",
                contestId,
                seasonId,
                "Main League",
                false,
                null,
                1,
                38,
                null);

        jdbc.update("UPDATE t_season SET fk_main_contest_id = ? WHERE pk_id = ?", contestId, seasonId);
    }

    private UUID insertUser(String email, String displayName) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_user (pk_id, c_email, c_password_hash, c_display_name, c_public_id, c_email_verified) VALUES (?,?,?,?,?,?)",
                id,
                email,
                "test-password-hash",
                displayName,
                randomPublicId(),
                true);
        jdbc.update("INSERT INTO t_user_role (fk_user_id, c_role) VALUES (?, ?)", id, "PLAYER");
        return id;
    }

    private UUID createPrediction(UUID userId) {
        SeasonPrediction prediction = SeasonPrediction.builder()
                .id(UUID.randomUUID())
                .userId(userId)
                .seasonId(seasonId)
                .initialRankings(List.of())
                .currentRankings(List.of())
                .swaps(List.of())
                .atRoundNumber(1)
                .build();

        seasonPredictionRepo.save(prediction);
        return prediction.getId();
    }

    private void createResults(UUID userId, UUID predictionId, int fromRound, int toRound, int scorePerRound) {
        for (int roundPosition = fromRound; roundPosition <= toRound; roundPosition++) {
            createResult(userId, predictionId, roundPosition, scorePerRound, 0, 0);
        }
    }

    private void createResult(UUID userId, UUID predictionId, int roundPosition, int score, int zeroes, int swaps) {
        ensureAdvancedRound(roundPosition);
        RoundSubmission submission = RoundSubmission.builder()
                .userId(userId)
                .seasonId(seasonId)
                .roundPosition(roundPosition)
                .rankings(List.<TeamRank>of())
                .seasonPredictionId(predictionId)
                .build();

        RoundSubmission savedSubmission = roundSubmissionRepo.save(submission);

        RoundResult result = RoundResult.builder()
                .id(UUID.randomUUID())
                .roundSubmissionId(savedSubmission.getId())
                .rankings(List.<ResultTeamRank>of())
                .totalScore(score)
                .zeroesCount(zeroes)
                .swapCount(swaps)
                .userViewed(false)
                .build();

        roundResultRepo.save(result);
    }
}
