package com.ligitabl.app.scheduling.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.testsupport.AbstractPostgresIT;
import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.app.testsupport.TestCalendar;
import com.ligitabl.app.testsupport.TestIds;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.repo.UserRepo;

/**
 * Who gets the season-welcome email: round-0 holders of this season who can be emailed.
 */
@SpringBootTest
@DisplayName("Season welcome recipients (real Postgres)")
class SeasonWelcomeRecipientsIT extends AbstractPostgresIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    UserRepo userRepo;

    private static final OffsetDateTime PRE_SEASON_OPENED = OffsetDateTime.now().minusDays(30);

    private UUID seasonId;
    private UUID otherSeasonId;

    private UUID noPrediction;
    private UUID roundZeroVerified;
    private UUID roundZeroOptedOut;
    private UUID roundZeroUnverified;
    private UUID roundOneVerified;
    /**
     * Played last season, never joined this one, still logging in.
     */
    private UUID returningPlayerFromLastSeason;

    @BeforeEach
    void setup() {
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);

        UUID competitionId = UUID.randomUUID();
        seasonId = UUID.randomUUID();
        otherSeasonId = UUID.randomUUID();
        insertCompetition(competitionId);
        insertSeason(seasonId, competitionId, TestCalendar.SEASON_SLUG, PRE_SEASON_OPENED);
        insertSeason(otherSeasonId, competitionId, TestCalendar.PREVIOUS_SEASON_SLUG, PRE_SEASON_OPENED.minusYears(1));

        OffsetDateTime now = OffsetDateTime.now();

        noPrediction = insertUser("none@x.com", now.minusDays(5), true, false);
        roundZeroVerified = insertUser("r0-verified@x.com", now.minusDays(5), true, false);
        roundZeroOptedOut = insertUser("r0-optout@x.com", now.minusDays(5), true, true);
        roundZeroUnverified = insertUser("r0-unverified@x.com", now.minusDays(5), false, false);
        roundOneVerified = insertUser("r1-verified@x.com", now.minusDays(5), true, false);
        returningPlayerFromLastSeason = insertUser("returning-player@x.com", now.minusDays(5), true, false);

        insertPrediction(roundZeroVerified, seasonId, 0);
        insertPrediction(roundZeroOptedOut, seasonId, 0);
        insertPrediction(roundZeroUnverified, seasonId, 0);
        insertPrediction(roundOneVerified, seasonId, 1);
        insertPrediction(returningPlayerFromLastSeason, otherSeasonId, 0);
    }

    @Test
    @DisplayName("round-0 and mailable only")
    void mailablePreSeasonRegistrationsAreRoundZeroAndMailable() {
        var users = userRepo.findMailableUsersWithPreSeasonRegistration(seasonId);

        assertThat(users.stream().map(User::getId))
                .containsExactly(roundZeroVerified)
                .as("opted-out and unverified are excluded; round 1 is already committed; "
                        + "another season's round-0 row is irrelevant")
                .doesNotContain(
                        noPrediction,
                        roundZeroOptedOut,
                        roundZeroUnverified,
                        roundOneVerified,
                        returningPlayerFromLastSeason);
    }

    @Test
    @DisplayName("last-seen is ignored entirely")
    void mailablePreSeasonRegistrationsIgnoreDormancy() {
        // A user who registered in pre-season and then vanished still gets welcomed — they
        // have a table in play and an unspent swap allowance.
        UUID longDormantRegistrant = insertUser(
                "r0-dormant@x.com",
                OffsetDateTime.now().minusDays(200),
                true,
                false,
                OffsetDateTime.now().minusDays(200));
        insertPrediction(longDormantRegistrant, seasonId, 0);

        assertThat(userRepo.findMailableUsersWithPreSeasonRegistration(seasonId).stream()
                        .map(User::getId))
                .containsExactlyInAnyOrder(roundZeroVerified, longDormantRegistrant);
    }

    private void insertCompetition(UUID id) {
        jdbc.update(
                "INSERT INTO t_competition (pk_id, c_name, c_slug, c_code, c_phases) VALUES (?,?,?,?, '[]'::jsonb)",
                id,
                "Premier League",
                "epl-queries-it",
                "PL");
    }

    private void insertSeason(UUID id, UUID competitionId, String slug, OffsetDateTime preSeasonOpensAt) {
        jdbc.update(
                "INSERT INTO t_season (pk_id, c_client_id, fk_competition_id, c_name, c_slug, c_start_date,"
                        + " c_end_date, c_max_rounds, c_total_teams, c_initial_rankings, c_completed,"
                        + " c_current_match_day, c_pre_season_opens_at) VALUES (?,?,?,?,?,?,?,?,?,?::jsonb,?,?,?)",
                id,
                1,
                competitionId,
                slug,
                slug,
                TestCalendar.SEASON_START,
                TestCalendar.SEASON_END,
                38,
                2,
                "[{\"code\":\"MCI\",\"position\":1},{\"code\":\"ARS\",\"position\":2}]",
                false,
                1,
                preSeasonOpensAt);
    }

    private UUID insertUser(String email, OffsetDateTime lastLoginAt, boolean verified, boolean optedOut) {
        return insertUser(email, lastLoginAt, verified, optedOut, OffsetDateTime.now());
    }

    /** Sets c_update_date on INSERT: the BEFORE UPDATE trigger {@code trg_t_user_update_ts} overwrites any back-dating UPDATE. */
    private UUID insertUser(
            String email, OffsetDateTime lastLoginAt, boolean verified, boolean optedOut, OffsetDateTime updateDate) {
        UUID id = UUID.randomUUID();
        jdbc.update(
                "INSERT INTO t_user (pk_id, c_email, c_password_hash, c_display_name, c_public_id,"
                        + " c_email_verified, c_results_email_opt_out, c_last_login_at, c_update_date)"
                        + " VALUES (?,?,?,?,?,?,?,?,?)",
                id,
                email,
                "hash",
                "User",
                TestIds.randomPublicId(),
                verified,
                optedOut,
                lastLoginAt,
                updateDate);
        jdbc.update("INSERT INTO t_user_role (fk_user_id, c_role) VALUES (?, ?)", id, "PLAYER");
        return id;
    }

    private void insertPrediction(UUID userId, UUID seasonId, int rankingsRound) {
        jdbc.update(
                "INSERT INTO t_season_prediction (pk_id, fk_user_id, fk_season_id, c_current_rankings, c_swaps,"
                        + " c_at_round_number) VALUES (?,?,?,?::jsonb,?::jsonb,?)",
                UUID.randomUUID(),
                userId,
                seasonId,
                "[{\"code\":\"MCI\",\"position\":1},{\"code\":\"ARS\",\"position\":2}]",
                "[]",
                rankingsRound);
    }
}
