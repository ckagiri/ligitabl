package com.ligitabl.app.ui.contests;

import static com.ligitabl.app.ui.pages.components.LeaderboardTable.row;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.ContestPage;
import com.ligitabl.app.ui.pages.CreateContestPage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.app.ui.testdata.ContestBuilder;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

/** Contests from Sprint 2, whose Quarter 1 is only half covered, so the sprint sits directly under Overall. */
@DisplayName("A contest that starts partway through a quarter")
class MidQuarterStartUiIT extends AbstractUiIT {

    private Season season;
    private User ada;
    private User ben;
    private SeasonPrediction adasTable;
    private SeasonPrediction bensTable;

    @Test
    @DisplayName("in Sprint 1: create one for the rest of the season")
    void createForTheRestOfTheSeason() {
        inRound(3);
        CreateContestPage form = app.loginAs(ada).createContest().open();
        form.enterName("Office Mates");

        form.from().open().pick("Sprint 2");
        form.to().open().assertOptions("Sprint 2", "Sprint 4", "Sprint 6", "Sprint 8");
        form.to().pick("Sprint 8");
        form.assertStructure(
                "Overall",
                "├── Sprint 2",
                "├── Quarter 2",
                "│   ├── Sprint 3",
                "│   └── Sprint 4",
                "├── Quarter 3",
                "│   ├── Sprint 5",
                "│   └── Sprint 6",
                "└── Quarter 4",
                "    ├── Sprint 7",
                "    └── Sprint 8");
        ContestPage contest = form.create();

        contest.assertContest("Office Mates", "GW 5–38");
        contest.menu().assertCurrent("Sprint 2");
        contest.menu().open().assertItems("Overall", "Sprint 2", "Quarter 2", "Quarter 3", "Quarter 4");
    }

    @Test
    @DisplayName("in its first sprint: the sprint is a plain row in the menu, with O and S shortcuts")
    void firstSprintUnderOverall() {
        assertFirstSprintUnderOverall();
    }

    @Test
    @DisplayName("on a phone: the same menu, in the bottom sheet")
    void firstSprintUnderOverallOnAPhone() {
        app.onPhone();
        assertFirstSprintUnderOverall();
    }

    @Test
    @DisplayName("with one whole quarter: still has an Overall board, and reopens on it")
    void remembersOverall() {
        inRound(12);
        score(7, 30, 10);
        score(11, 5, 28);
        Contest sprint2ToSprint4 = contestOfBoth().withWindow("S2", "S4").build();
        ContestPage contest = app.loginAs(ada).contest().open(sprint2ToSprint4);
        contest.assertShowing("Sprint 3", row("Ben", 28), row("Ada", 5));

        contest.shortcuts().assertKeys("O", "Q", "S");
        contest.menu().open().assertItems("Overall", "Quarter 2", "Sprint 3", "Sprint 4", "Sprint 2");
        contest.menu().pick("S2");
        contest.assertShowing("Sprint 2", row("Ada", 30), row("Ben", 10));

        contest.shortcuts().pick("O");
        contest.assertShowing("Overall", row("Ben", 38), row("Ada", 35));
        contest.open(sprint2ToSprint4);
        contest.assertShowing("Overall", row("Ben", 38), row("Ada", 35));
    }

    @Test
    @DisplayName("before its first whole quarter: a remembered quarter reopens on the current sprint")
    void rememberedQuarterFallsBackToTheSprint() {
        inRound(7);
        score(6, 30, 10);
        Contest restOfTheSeason = contestOfBoth().withWindow("S2", "S8").build();
        ContestPage contest = app.loginAs(ada).contest().open(restOfTheSeason);

        contest.menu().open().pick("Q2");
        contest.menu().assertCurrent("Quarter 2");
        contest.open(restOfTheSeason);

        contest.assertShowing("Sprint 2", row("Ada", 30), row("Ben", 10));
    }

    /** GW 5 isn't finalized, so the page still counts the contest as not started. */
    @Test
    @DisplayName("in its opening round: a remembered quarter reopens on the first sprint")
    void rememberedQuarterInTheOpeningRound() {
        inRound(5);
        Contest restOfTheSeason = contestOfBoth().withWindow("S2", "S8").build();
        ContestPage contest = app.loginAs(ada).contest().open(restOfTheSeason);

        contest.menu().open().pick("Q2");
        contest.menu().assertCurrent("Quarter 2");
        contest.open(restOfTheSeason);

        contest.menu().assertCurrent("Sprint 2");
    }

    private void assertFirstSprintUnderOverall() {
        inRound(7);
        score(3, 10, 50);
        score(6, 30, 10);
        ContestPage contest = app.loginAs(ada)
                .contest()
                .open(contestOfBoth().withWindow("S2", "S8").build());

        contest.shortcuts().assertKeys("O", "S");
        contest.menu().open().assertItems("Overall", "Sprint 2", "Quarter 2", "Quarter 3", "Quarter 4");
        contest.menu().assertNotExpandable("S2");
        contest.menu().pick("overall");
        contest.assertShowing("Overall", row("Ada", 30), row("Ben", 10));

        contest.menu().open().pick("S2");
        contest.assertShowing("Sprint 2", row("Ada", 30), row("Ben", 10));
        contest.shortcuts().pick("O");
        contest.assertShowing("Overall", row("Ada", 30), row("Ben", 10));
        contest.shortcuts().pick("S");
        contest.assertShowing("Sprint 2", row("Ada", 30), row("Ben", 10));
    }

    private void inRound(int round) {
        season = a.season().withCurrentRound(round).build();
        ada = a.player().setDisplayName("Ada").build();
        ben = a.player().setDisplayName("Ben").build();
        adasTable = a.prediction().with(ada).with(season).withJoinRound(1).build();
        bensTable = a.prediction().with(ben).with(season).withJoinRound(1).build();
    }

    private ContestBuilder contestOfBoth() {
        return a.contest().with(season).withOwner(ada).withMember(ben);
    }

    private void score(int round, int adaPoints, int benPoints) {
        a.roundResult()
                .with(adasTable)
                .withRound(round)
                .setTotalScore(adaPoints)
                .build();
        a.roundResult()
                .with(bensTable)
                .withRound(round)
                .setTotalScore(benPoints)
                .build();
    }
}
