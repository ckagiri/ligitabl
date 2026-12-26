package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.HISTORICAL;
import static com.ligitabl.api.ui.pages.components.BannerKey.SWAP_AVAILABLE;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.api.ui.testdata.PredictionBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("My Table: round navigation")
class RoundNavUiIT extends AbstractUiIT {

    @Test
    @DisplayName("not joined: only the current round")
    void notJoined() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        assertOnlyTheCurrentRound(myTable);
    }

    @Test
    @DisplayName("joined in round 2: back to round 2, whatever round the last swap was in")
    void startsAtTheRoundTheyJoined() {
        MyTablePage myTable = openAs(a.prediction().withJoinRound(2).withLastSwapAgo(Duration.ofDays(3)));

        myTable.roundNav().assertRounds("GW 2", "GW 3", "GW 4", "GW 5 (Current)");
        myTable.roundNav().assertNextDisabled();
        myTable.roundNav().assertNoJumpToCurrent();
    }

    @Test
    @DisplayName("registered in pre-season: back to round 1, not round 0")
    void preSeasonRegistrationStartsAtRound1() {
        MyTablePage myTable = openAs(a.prediction().withJoinRound(0).withLastSwapAgo(Duration.ofDays(3)));

        myTable.roundNav().assertRounds("GW 1", "GW 2", "GW 3", "GW 4", "GW 5 (Current)");
    }

    @Test
    @DisplayName("joined for the next round: only the current round")
    void joinedForTheNextRound() {
        Season season =
                a.season().withCurrentRound(a.round().setPosition(5).locked()).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withNextRoundTarget().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        assertOnlyTheCurrentRound(myTable);
    }

    @Test
    @DisplayName("previous, dropdown, next and jump to current each load their round")
    void movingBetweenRounds() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        SeasonPrediction prediction = a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(2)
                .withLastSwapAgo(Duration.ofDays(3))
                .build();
        for (int round = 2; round <= 4; round++) {
            a.roundResult().with(prediction).withRound(round).build();
        }
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.roundNav().previousTo(4);
        myTable.banners().assertShowing(HISTORICAL);
        myTable.roundNav().select(2);
        myTable.roundNav().assertPreviousDisabled();
        myTable.roundNav().nextTo(3);
        myTable.assertExactlyOneTable();
        myTable.roundNav().jumpToCurrent(5);

        myTable.banners().assertShowing(SWAP_AVAILABLE);
        myTable.assertAtCurrentRoundUrl();
    }

    @Test
    @DisplayName("asking for the current or a future round by number lands on the bare URL")
    void currentRoundHasOneUrl() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable();

        for (int round : new int[] {5, 9}) {
            myTable.open(round);
            myTable.assertViewingRound(5);
            myTable.assertAtCurrentRoundUrl();
        }
    }

    private MyTablePage openAs(PredictionBuilder prediction) {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        prediction.with(player).with(season).build();
        return app.loginAs(player).myTable().open();
    }

    private static void assertOnlyTheCurrentRound(MyTablePage myTable) {
        myTable.roundNav().assertRounds("GW 5 (Current)");
        myTable.roundNav().assertPreviousDisabled();
        myTable.roundNav().assertNextDisabled();
    }
}
