package com.ligitabl.app.ui.leaderboard;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.FULL_SEASON;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.QUARTERS;
import static com.ligitabl.app.ui.pages.components.PhaseGroup.SPRINTS;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.LeaderboardPage;
import com.ligitabl.app.ui.pages.components.LeaderboardTable.Row;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/**
 * GW 17 of 38, so Sprint 4 and Quarter 2 are current. Each finished sprint has one scored round,
 * and no two boards show the same points.
 */
@DisplayName("Leaderboard: tabs and chips")
class PhasesUiIT extends AbstractUiIT {

    private static final Row[] SPRINT_1 = {row("Ben", 15), row("Ada", 10)};
    private static final Row[] SPRINT_2 = {row("Ada", 30), row("Ben", 10)};
    private static final Row[] SPRINT_4 = {row("Ada", 20), row("Ben", 12)};
    private static final Row[] QUARTER_1 = {row("Ada", 40), row("Ben", 25)};
    private static final Row[] QUARTER_2 = {row("Ben", 37), row("Ada", 25)};
    private static final Row[] SEASON = {row("Ada", 65), row("Ben", 62)};

    @BeforeEach
    void twoPlayersWithScores() {
        Season season = a.season().withCurrentRound(17).build();
        SeasonPrediction ada = joinedFromTheStart("Ada", season);
        SeasonPrediction ben = joinedFromTheStart("Ben", season);
        score(3, ada, 10, ben, 15);
        score(7, ada, 30, ben, 10);
        score(12, ada, 5, ben, 25);
        score(16, ada, 20, ben, 12);
    }

    @Test
    @DisplayName("opens on the current sprint, with the next one marked and later ones disabled")
    void opensOnTheCurrentSprint() {
        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().assertOpen(SPRINTS);
        leaderboard.phases().assertChips("S1", "S2", "S3", "S4", "S5", "S6", "S7", "S8");
        leaderboard.phases().assertSelected("S4");
        leaderboard.phases().assertNext("S5");
        leaderboard.phases().assertDisabled("S6", "S7", "S8");
        leaderboard.table().assertRows(SPRINT_4);
        leaderboard.assertNoPhaseInUrl();
    }

    @Test
    @DisplayName("Quarters opens on the current quarter, with the next one marked and later ones disabled")
    void quartersOpenOnTheCurrentQuarter() {
        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().open(QUARTERS);

        leaderboard.phases().assertOpen(QUARTERS);
        leaderboard.phases().assertChips("Q1", "Q2", "Q3", "Q4");
        leaderboard.phases().assertSelected("Q2");
        leaderboard.phases().assertNext("Q3");
        leaderboard.phases().assertDisabled("Q4");
        leaderboard.table().assertRows(QUARTER_2);
        leaderboard.assertPhaseInUrl("Q2");
    }

    @Test
    @DisplayName("picking a chip or a tab loads that board and puts it in the URL")
    void pickingLoadsTheBoard() {
        LeaderboardPage leaderboard = app.leaderboard().open();

        leaderboard.phases().pick("S1");
        assertChipShowing(leaderboard, "S1", SPRINT_1);

        leaderboard.phases().pick("S5");
        leaderboard.phases().assertSelected("S5");
        leaderboard.table().assertNobodyScored(2);
        leaderboard.assertPhaseInUrl("S5");

        leaderboard.phases().open(QUARTERS);
        leaderboard.phases().pick("Q1");
        assertChipShowing(leaderboard, "Q1", QUARTER_1);

        leaderboard.phases().open(FULL_SEASON);
        assertFullSeasonShowing(leaderboard);
    }

    @Test
    @DisplayName("back and forward restore the tab, the chip and the table")
    void backAndForward() {
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().pick("S2");
        assertChipShowing(leaderboard, "S2", SPRINT_2);
        leaderboard.phases().open(QUARTERS);
        assertChipShowing(leaderboard, "Q2", QUARTER_2);
        leaderboard.phases().open(FULL_SEASON);
        assertFullSeasonShowing(leaderboard);

        leaderboard.goBack();
        leaderboard.phases().assertOpen(QUARTERS);
        assertChipShowing(leaderboard, "Q2", QUARTER_2);

        leaderboard.goBack();
        leaderboard.phases().assertOpen(SPRINTS);
        assertChipShowing(leaderboard, "S2", SPRINT_2);

        leaderboard.goForward();
        leaderboard.phases().assertOpen(QUARTERS);
        assertChipShowing(leaderboard, "Q2", QUARTER_2);

        leaderboard.goForward();
        assertFullSeasonShowing(leaderboard);
    }

    @Test
    @DisplayName("back to the plain URL restores the board the visit opened on, even after a reload")
    void backToTheBareUrl() {
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().open(QUARTERS);
        assertChipShowing(leaderboard, "Q2", QUARTER_2);

        leaderboard.goBack();
        assertOpeningBoardShowing(leaderboard);

        leaderboard.goForward();
        assertChipShowing(leaderboard, "Q2", QUARTER_2);
        leaderboard.reload();
        leaderboard.goBack();
        assertOpeningBoardShowing(leaderboard);
    }

    @Test
    @DisplayName("going back again while a board is still loading shows the one gone back to")
    void backWhileLoading() {
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().pick("S1");
        assertChipShowing(leaderboard, "S1", SPRINT_1);
        leaderboard.phases().pick("S2");
        assertChipShowing(leaderboard, "S2", SPRINT_2);
        Runnable releaseSprint1 = leaderboard.holdBoard("S1");

        leaderboard.goBack();
        leaderboard.phases().assertSelected("S1");
        leaderboard.goBack();
        leaderboard.phases().assertSelected("S4");
        releaseSprint1.run();

        assertOpeningBoardShowing(leaderboard);
    }

    @Test
    @DisplayName("the next visit opens on the current board of the group last picked")
    void remembersTheGroup() {
        LeaderboardPage leaderboard = app.leaderboard().open();
        leaderboard.phases().open(QUARTERS);
        leaderboard.phases().pick("Q1");
        assertChipShowing(leaderboard, "Q1", QUARTER_1);

        leaderboard.open();

        leaderboard.phases().assertOpen(QUARTERS);
        leaderboard.phases().assertSelected("Q2");
        leaderboard.table().assertRows(QUARTER_2);
        leaderboard.assertNoPhaseInUrl();
    }

    private static void assertChipShowing(LeaderboardPage leaderboard, String code, Row... rows) {
        leaderboard.phases().assertSelected(code);
        leaderboard.table().assertRows(rows);
        leaderboard.assertPhaseInUrl(code);
    }

    private static void assertOpeningBoardShowing(LeaderboardPage leaderboard) {
        leaderboard.assertNoPhaseInUrl();
        leaderboard.phases().assertOpen(SPRINTS);
        leaderboard.phases().assertSelected("S4");
        leaderboard.table().assertRows(SPRINT_4);
    }

    private static void assertFullSeasonShowing(LeaderboardPage leaderboard) {
        leaderboard.phases().assertOpen(FULL_SEASON);
        leaderboard.phases().assertNoChips();
        leaderboard.table().assertRows(SEASON);
        leaderboard.assertPhaseInUrl("FS");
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
