package com.ligitabl.app.ui.contests;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.ContestPage;
import com.ligitabl.app.ui.pages.CreateContestPage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

/** GW 10 of 38, still open, so Sprint 3 can be picked on its first round. */
@DisplayName("Create a contest")
class CreateContestUiIT extends AbstractUiIT {

    private CreateContestPage form;

    @BeforeEach
    void openTheForm() {
        Season season = a.season().withCurrentRound(10).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();
        form = app.loginAs(player).createContest().open();
    }

    @Test
    @DisplayName("starts at any sprint still open, and ends at that sprint or the end of a quarter")
    void offersStartsAndEnds() {
        form.from().open();
        form.from().assertOptions("Sprint 3", "Sprint 4", "Sprint 5", "Sprint 6", "Sprint 7", "Sprint 8");
        form.from().assertLocked("Sprint 2", "Sprint 1");

        form.from().pick("Sprint 3");
        form.to().open();
        form.to().assertOptions("Sprint 3", "Sprint 4", "Sprint 6", "Sprint 8");
    }

    @Test
    @DisplayName("a start partway through a quarter can still run to the end of a later one")
    void midQuarterStart() {
        form.from().open().pick("Sprint 4");

        form.to().open().assertOptions("Sprint 4", "Sprint 6", "Sprint 8");
    }

    @Test
    @DisplayName("previews the quarters and sprints covered, then opens the new contest")
    void previewsAndCreates() {
        form.enterName("Office Mates");
        form.from().open().pick("Sprint 3");
        form.to().open().pick("Sprint 6");
        form.assertStructure(
                "Overall",
                "├── Quarter 2",
                "│   ├── Sprint 3",
                "│   └── Sprint 4",
                "└── Quarter 3",
                "    ├── Sprint 5",
                "    └── Sprint 6");

        ContestPage contest = form.create();

        contest.assertContest("Office Mates", "GW 10–29");
        contest.menu().assertCurrent("Sprint 3");
    }
}
