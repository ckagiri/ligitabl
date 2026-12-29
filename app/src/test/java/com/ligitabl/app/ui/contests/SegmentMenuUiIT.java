package com.ligitabl.app.ui.contests;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.ContestPage;
import com.ligitabl.app.ui.pages.components.LeaderboardTable.Row;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.app.ui.testdata.ContestBuilder;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/**
 * GW 17 of 38, so Sprint 4 and Quarter 2 are current. Each finished sprint has one scored round,
 * and no two boards show the same points.
 */
@DisplayName("Contest page: segment menu and shortcuts")
class SegmentMenuUiIT extends AbstractUiIT {

    private static final Row[] SPRINT_1 = {row("Ben", 15), row("Ada", 10)};
    private static final Row[] SPRINT_3 = {row("Ben", 25), row("Ada", 5)};
    private static final Row[] SPRINT_4 = {row("Ada", 20), row("Ben", 12)};
    private static final Row[] QUARTER_1 = {row("Ada", 40), row("Ben", 25)};
    private static final Row[] QUARTER_2 = {row("Ben", 37), row("Ada", 25)};
    private static final Row[] OVERALL = {row("Ada", 65), row("Ben", 62)};

    private Season season;
    private User ada;
    private User ben;

    @BeforeEach
    void twoPlayersWithScores() {
        season = a.season().withCurrentRound(17).build();
        ada = a.player().setDisplayName("Ada").build();
        ben = a.player().setDisplayName("Ben").build();
        SeasonPrediction adasTable = joinedFromTheStart(ada);
        SeasonPrediction bensTable = joinedFromTheStart(ben);
        score(3, adasTable, 10, bensTable, 15);
        score(7, adasTable, 30, bensTable, 10);
        score(12, adasTable, 5, bensTable, 25);
        score(16, adasTable, 20, bensTable, 12);
    }

    @Test
    @DisplayName("one sprint: the menu only names it, and there are no shortcuts")
    void oneSprint() {
        ContestPage contest = open(contestOfBoth().withWindow("S4").build());

        contest.assertShowing("Sprint 4", SPRINT_4);
        contest.shortcuts().assertNone();
        contest.menu().open().assertItems("Sprint 4");
    }

    @Test
    @DisplayName("one quarter: the quarter and its sprints, scored from the round each member joined")
    void oneQuarter() {
        ContestPage contest = open(a.contest()
                .with(season)
                .withOwner(ada)
                .withMember(ben, 15)
                .withWindow("S3", "S4")
                .build());

        contest.assertShowing("Sprint 4", SPRINT_4);
        contest.shortcuts().assertKeys("Q", "S");
        contest.menu().open().assertItems("Quarter 2", "Sprint 4", "Sprint 3");

        contest.menu().pick("Q2");
        contest.assertShowing("Quarter 2", row("Ada", 25), row("Ben", 12));
        contest.shortcuts().pick("S");
        contest.assertShowing("Sprint 4", SPRINT_4);
    }

    @Test
    @DisplayName("GW 1-19: Overall and two quarters, with no board for the half")
    void firstHalfOfTheSeason() {
        ContestPage contest = open(contestOfBoth().withWindow("S1", "S4").build());

        contest.shortcuts().assertKeys("O", "Q", "S");
        contest.menu().open().assertItems("Overall", "Quarter 2", "Sprint 4", "Sprint 3", "Quarter 1");
        contest.menu().toggle("Q1");
        contest.menu().assertItems("Overall", "Quarter 2", "Sprint 4", "Sprint 3", "Quarter 1", "Sprint 2", "Sprint 1");

        contest.menu().pick("S1");
        contest.assertShowing("Sprint 1", SPRINT_1);
        contest.menu().open().pick("overall");
        contest.assertShowing("Overall", OVERALL);
    }

    @Test
    @DisplayName("full season: the current quarter first, then later ones, then past ones")
    void fullSeason() {
        ContestPage contest = open(contestOfBoth().withWindow("S1", "S8").build());

        contest.menu()
                .open()
                .assertItems("Overall", "Quarter 2", "Sprint 4", "Sprint 3", "Quarter 3", "Quarter 4", "Quarter 1");
        contest.menu().pick("S3");
        contest.assertShowing("Sprint 3", SPRINT_3);

        contest.shortcuts().assertKeys("O", "Q", "S");
        contest.shortcuts().pick("O");
        contest.assertShowing("Overall", OVERALL);
        contest.shortcuts().pick("Q");
        contest.assertShowing("Quarter 2", QUARTER_2);
        contest.shortcuts().pick("S");
        contest.assertShowing("Sprint 4", SPRINT_4);
    }

    @Test
    @DisplayName("reopening returns to the level last picked, on its current quarter or sprint")
    void remembersTheLevel() {
        Contest fullSeason = contestOfBoth().withWindow("S1", "S8").build();
        ContestPage contest = open(fullSeason);
        contest.assertShowing("Sprint 4", SPRINT_4);

        contest.menu().open().pick("Q1");
        contest.assertShowing("Quarter 1", QUARTER_1);
        contest.open(fullSeason);
        contest.assertShowing("Quarter 2", QUARTER_2);

        contest.shortcuts().pick("O");
        contest.assertShowing("Overall", OVERALL);
        contest.open(fullSeason);
        contest.assertShowing("Overall", OVERALL);
    }

    private ContestPage open(Contest contest) {
        return app.loginAs(ada).contest().open(contest);
    }

    private ContestBuilder contestOfBoth() {
        return a.contest().with(season).withOwner(ada).withMember(ben);
    }

    private SeasonPrediction joinedFromTheStart(User player) {
        return a.prediction().with(player).with(season).withJoinRound(1).build();
    }

    private void score(int round, SeasonPrediction ada, int adaPoints, SeasonPrediction ben, int benPoints) {
        a.roundResult().with(ada).withRound(round).setTotalScore(adaPoints).build();
        a.roundResult().with(ben).withRound(round).setTotalScore(benPoints).build();
    }
}
