package com.ligitabl.app.ui.leaderboard;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.FULL_SEASON;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.HALVES;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.QUARTERS;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.SPRINTS;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.ligitabl.app.testsupport.PostgresTestDbCleaner;
import com.ligitabl.app.ui.pages.LeaderboardPage;
import com.ligitabl.app.ui.pages.components.LeaderboardTable.Row;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.app.ui.testdata.RoundBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/** H1 is GW 1–19 and H2 is GW 20–38. Ada leads the first half and Ben the second. */
@DisplayName("Leaderboard: halves")
class HalvesUiIT extends AbstractUiIT {

    private static final Row[] HALF_1 = {row("Ada", 30), row("Ben", 10)};
    private static final Row[] HALF_2 = {row("Ben", 25), row("Ada", 5)};

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("GW 19 under way: no Halves tab")
    void hiddenWhileRound19IsUnderWay() {
        firstHalfEnding(a.round().setPosition(19).locked());

        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().assertGroups(FULL_SEASON, QUARTERS, SPRINTS);
    }

    @Test
    @DisplayName("GW 19 finalized but the season not moved on: still no Halves tab")
    void hiddenOnceRound19IsFinalized() {
        firstHalfEnding(a.round().setPosition(19).finalized());

        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().assertGroups(FULL_SEASON, QUARTERS, SPRINTS);
    }

    @Test
    @DisplayName("moving on to GW 20 adds the tab, with H1 current and H2 next")
    void appearsWhenRound20Begins() {
        Season season = firstHalfEnding(a.round().setPosition(19).locked());
        seasonProgress.advanceToNextRound(season);

        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().assertGroups(FULL_SEASON, HALVES, QUARTERS, SPRINTS);
        leaderboard.phases().assertOpen(SPRINTS);

        leaderboard.phases().open(HALVES);

        leaderboard.phases().assertOpen(HALVES);
        leaderboard.phases().assertChips("H1", "H2");
        leaderboard.phases().assertNext("H2");
        assertHalfShowing(leaderboard, "H1", HALF_1);
    }

    @Test
    @DisplayName("each half has its own leader, and back and forward move between them")
    void backAndForward() {
        secondHalfUnderWay();
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().open(HALVES);
        assertHalfShowing(leaderboard, "H2", HALF_2);
        leaderboard.phases().pick("H1");
        assertHalfShowing(leaderboard, "H1", HALF_1);

        leaderboard.goBack();
        assertHalfShowing(leaderboard, "H2", HALF_2);

        leaderboard.goBack();
        leaderboard.phases().assertOpen(SPRINTS);
        leaderboard.phases().assertSelected("S5");

        leaderboard.goForward();
        assertHalfShowing(leaderboard, "H2", HALF_2);

        leaderboard.goForward();
        assertHalfShowing(leaderboard, "H1", HALF_1);
    }

    @Test
    @DisplayName("a remembered Halves opens on the current half, and on the sprint in the next season")
    void remembersHalves() {
        secondHalfUnderWay();
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().open(HALVES);
        leaderboard.phases().pick("H1");
        assertHalfShowing(leaderboard, "H1", HALF_1);

        leaderboard.open();
        leaderboard.phases().assertOpen(HALVES);
        leaderboard.phases().assertSelected("H2");
        leaderboard.table().assertRows(HALF_2);

        // Only the browser, and so its cookie, carries over into the new season.
        PostgresTestDbCleaner.truncateAllDomainTables(jdbc);
        a.season().withCurrentRound(3).build();

        leaderboard.open();
        leaderboard.phases().assertGroups(FULL_SEASON, QUARTERS, SPRINTS);
        leaderboard.phases().assertOpen(SPRINTS);
        leaderboard.phases().assertSelected("S1");
    }

    @Test
    @DisplayName("the four tabs fit on a narrow phone")
    void fitsOnAPhone() {
        secondHalfUnderWay();

        LeaderboardPage leaderboard = app.onPhone().leaderboard().open();

        leaderboard.phases().assertGroups(FULL_SEASON, HALVES, QUARTERS, SPRINTS);
        leaderboard.phases().assertGroupsOnOneLine();
        leaderboard.assertNoSidewaysScroll();
    }

    /** GW 21, with GW 20 scored, so H2 is current. */
    private void secondHalfUnderWay() {
        Season season = a.season().withCurrentRound(21).build();
        SeasonPrediction ada = joinedFromTheStart("Ada", season);
        SeasonPrediction ben = joinedFromTheStart("Ben", season);
        score(3, ada, 30, ben, 10);
        score(20, ada, 5, ben, 25);
    }

    /** GW 19 as given, with only the first half scored. */
    private Season firstHalfEnding(RoundBuilder round19) {
        Season season = a.season().withCurrentRound(round19).build();
        score(3, joinedFromTheStart("Ada", season), 30, joinedFromTheStart("Ben", season), 10);
        return season;
    }

    private static void assertHalfShowing(LeaderboardPage leaderboard, String code, Row... rows) {
        leaderboard.phases().assertOpen(HALVES);
        leaderboard.phases().assertSelected(code);
        leaderboard.table().assertRows(rows);
        leaderboard.assertPhaseInUrl(code);
    }

    private SeasonPrediction joinedFromTheStart(String name, Season season) {
        User player = a.player().setDisplayName(name).build();
        return a.prediction().with(player).with(season).withJoinRound(1).build();
    }

    private void score(int round, SeasonPrediction ada, int adaPoints, SeasonPrediction ben, int benPoints) {
        a.roundResult().with(ada).withRound(round).setTotalScore(adaPoints).build();
        a.roundResult().with(ben).withRound(round).setTotalScore(benPoints).build();
    }
}
