package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.CREATE_ENTRY;
import static com.ligitabl.api.ui.pages.components.BannerKey.HISTORICAL;
import static com.ligitabl.api.ui.pages.components.BannerKey.SCORING;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.AVL;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
import static com.ligitabl.api.ui.testdata.Teams.EVE;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;
import static com.ligitabl.api.ui.testdata.Teams.NEW;
import static com.ligitabl.api.ui.testdata.Teams.TOT;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.pages.components.EditorFlags;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.api.ui.testdata.RoundBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("My Table: scoring and past rounds")
class ScoringAndHistoryUiIT extends AbstractUiIT {

    @Test
    @DisplayName("matches finished: scoring is under way")
    void roundCompleted() {
        assertScoring(a.round().completed(), "Locked");
    }

    @Test
    @DisplayName("round finalized: still scoring until the season moves on")
    void roundFinalized() {
        assertScoring(a.round().finalized(), "Finalizing");
    }

    @Test
    @DisplayName("matches finished, not joined: ready to join for the next round")
    void notJoinedWhileScoring() {
        a.season().withCurrentRound(a.round().setPosition(5).completed()).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        // Pins current code: both banners show, and they say much the same thing.
        myTable.banners().assertShowing(CREATE_ENTRY, SCORING);
        myTable.banners().assertText(SCORING, "Your table's ready for next round");
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("CAN_CREATE_ENTRY")
                        .roundOpen(true)
                        .canSwap(true)
                        .canInteract(true)
                        .initialPrediction(true));
        myTable.actions().assertSubmitEnabled("Submit Prediction to Join");
    }

    @Test
    @DisplayName("last round over: the final result replaces the playable table")
    void seasonCompleted() {
        Season season =
                a.season().onLastRound(a.round().setPosition(5).advanced()).build();
        User player = a.player().build();
        a.roundResult().with(playedFromRound2(player, season)).withRound(5).build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(HISTORICAL);
        myTable.banners().assertText(HISTORICAL, "Gameweek 5 — You scored 30 points");
        myTable.roundState().assertShows("Finalized");
        myTable.historicalTable().assertScored();
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").lastRound(true));
        myTable.actions().assertAbsent();
    }

    @Test
    @DisplayName("past round: the table as it was scored")
    void pastRound() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        a.roundResult().with(playedFromRound2(player, season)).withRound(2).build();

        MyTablePage myTable = app.loginAs(player).myTable().open(2);

        myTable.assertViewingRound(2);
        myTable.banners().assertShowing(HISTORICAL);
        myTable.banners().assertText(HISTORICAL, "Gameweek 2 — You scored 30 points");
        myTable.roundState().assertHidden();
        myTable.historicalTable().assertScored();
        myTable.historicalTable().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertAbsent();
    }

    @Test
    @DisplayName("past round, not joined: the baseline table with no score")
    void pastRoundNotJoined() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open(2);

        // Pins current code: the results are never coming, since this player wasn't in the round.
        myTable.banners().assertShowing(HISTORICAL);
        myTable.banners().assertText(HISTORICAL, "Gameweek 2 — Results pending.");
        myTable.historicalTable().assertNotScored();
        myTable.historicalTable().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
    }

    @Test
    @DisplayName("past round with no result for the player: not found")
    void pastRoundWithoutAResult() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        playedFromRound2(player, season);

        app.loginAs(player).myTable().openRefused(3).assertShowing(404, "You have no result for round 3");
    }

    private void assertScoring(RoundBuilder currentRound, String roundState) {
        Season season = a.season().withCurrentRound(currentRound.setPosition(5)).build();
        User player = a.player().build();
        playedFromRound2(player, season);

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(SCORING);
        myTable.banners().assertText(SCORING, "Points will be available shortly.");
        myTable.roundState().assertShows(roundState);
        myTable.statusIndicator().assertHidden();
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").canInteract(true));
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitDisabled();
    }

    /** One swap away from the baseline, so a scored round costs two hits. */
    private SeasonPrediction playedFromRound2(User player, Season season) {
        return a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(2)
                .withLastSwapAgo(Duration.ofDays(3))
                .withRankings(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE)
                .build();
    }
}
