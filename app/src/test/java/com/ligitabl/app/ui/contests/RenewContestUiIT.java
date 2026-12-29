package com.ligitabl.app.ui.contests;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.ContestPage;
import com.ligitabl.app.ui.pages.components.RenewModal;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.contest.Contest;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("Renew a contest")
class RenewContestUiIT extends AbstractUiIT {

    @Test
    @DisplayName("a one-quarter contest renews into the next quarter by default")
    void renewsIntoTheNextQuarter() {
        Season season = a.season().withCurrentRound(17).build();
        User owner = a.player().build();
        a.prediction().with(owner).with(season).withJoinRound(1).build();
        Contest quarter2 = a.contest()
                .with(season)
                .withOwner(owner)
                .setName("Office Mates")
                .withWindow("S3", "S4")
                .build();
        ContestPage contest = app.loginAs(owner).contest().open(quarter2);

        RenewModal renewal = contest.openRenewModal();
        renewal.assertEnds("Sprint 5", "Sprint 6", "Sprint 8");
        renewal.assertSelectedEnd("Sprint 6");
        renewal.confirm();

        contest.assertContest("Office Mates", "GW 20–29");
    }

    @Test
    @DisplayName("a three-sprint contest renews to the end of a quarter by default")
    void roundsUpToTheEndOfAQuarter() {
        Season season = a.season().withCurrentRound(17).build();
        User owner = a.player().build();
        a.prediction().with(owner).with(season).withJoinRound(1).build();
        Contest fromSprint2 = a.contest()
                .with(season)
                .withOwner(owner)
                .setName("Office Mates")
                .withWindow("S2", "S4")
                .build();
        ContestPage contest = app.loginAs(owner).contest().open(fromSprint2);

        RenewModal renewal = contest.openRenewModal();
        renewal.assertEnds("Sprint 5", "Sprint 6", "Sprint 8");
        renewal.assertSelectedEnd("Sprint 8");
        renewal.confirm();

        contest.assertContest("Office Mates", "GW 20–38");
    }
}
