package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.pages.components.BannerKey.CREATE_ENTRY;
import static com.ligitabl.app.ui.pages.components.BannerKey.LOCKED;
import static com.ligitabl.app.ui.pages.components.BannerKey.OPENING_SWAP;
import static com.ligitabl.app.ui.testdata.Teams.ARS;
import static com.ligitabl.app.ui.testdata.Teams.AVL;
import static com.ligitabl.app.ui.testdata.Teams.CHE;
import static com.ligitabl.app.ui.testdata.Teams.EVE;
import static com.ligitabl.app.ui.testdata.Teams.LIV;
import static com.ligitabl.app.ui.testdata.Teams.MCI;
import static com.ligitabl.app.ui.testdata.Teams.NEW;
import static com.ligitabl.app.ui.testdata.Teams.TOT;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.pages.components.EditorFlags;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: joining")
class JoiningUiIT extends AbstractUiIT {

    @Test
    @DisplayName("open round: signing in enters them, with the baseline table ready to set up")
    void signingInEntersAnOpenRound() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(5);
        assertThat(the.predictionFor(player, season).isSetupAvailable()).isTrue();
        myTable.banners().assertShowing(CREATE_ENTRY);
        myTable.banners().assertText(CREATE_ENTRY, "Ready to Predict!");
        myTable.statusIndicator().assertHidden();
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("CAN_CREATE_ENTRY")
                        .roundOpen(true)
                        .canSwap(true)
                        .canInteract(true)
                        .initialPrediction(true));
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Submit Prediction to Join");
    }

    @Test
    @DisplayName("a sixth swap blocks the submit")
    void sixthSwapIsOverTheLimit() {
        a.season().withCurrentRound(5).build();
        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        myTable.table().moveDown(MCI, 5);
        myTable.changes().assertWithinLimit(5);
        myTable.actions().assertSubmitEnabled("Submit Prediction to Join (5)");

        myTable.table().moveDown(MCI, 1);
        myTable.changes().assertOverLimit(5, "Max 5 swaps allowed");
        myTable.actions().assertSubmitDisabled("Submit Prediction to Join (6)");
    }

    @Test
    @DisplayName("saving the table as it is uses the setup and starts the cooldown")
    void saveWithoutSwaps() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing();
        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.predictionFor(player, season).isSetupAvailable()).isFalse();
    }

    @Test
    @DisplayName("saving the setup with swaps starts the cooldown")
    void saveWithSwaps() {
        a.season().withCurrentRound(5).build();
        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        myTable.table().swap(MCI, ARS).swap(CHE, NEW);
        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing();
        myTable.statusIndicator().assertCooldown("24h");
        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
    }

    @Test
    @DisplayName("signing in while the round is locked counts from the next round")
    void joinWhileLocked() {
        Season season =
                a.season().withCurrentRound(a.round().setPosition(5).locked()).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "initialPrediction");
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("CAN_CREATE_ENTRY")
                        .roundOpen(true)
                        .canSwap(true)
                        .canInteract(true)
                        .initialPrediction(true));
        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(6);
    }

    @Test
    @DisplayName("last round locked: too late to join")
    void tooLateInTheLastRound() {
        a.season().onLastRound(a.round().setPosition(5).locked()).build();

        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "seasonCompleting");
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").lastRound(true));
        myTable.actions().assertAbsent();
    }

    @Test
    @DisplayName("locked round they are already playing: the setup waits for the next one")
    void setupWaitsWhileLocked() {
        Season season =
                a.season().withCurrentRound(a.round().setPosition(5).locked()).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withSetupAvailable().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "locked");
        myTable.actions().assertAbsent();
        myTable.table().assertIgnoresSwap(ARS, LIV);
    }

    @Test
    @DisplayName("registered in pre-season without a setup: saving it starts them in the current round")
    void setupCarriedOverFromPreSeason() {
        Season season = a.season().withCurrentRound(1).build();
        User player = a.player().build();
        a.prediction()
                .with(player)
                .with(season)
                .withPreSeasonRegistration()
                .withRankings(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE)
                .build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(CREATE_ENTRY);
        myTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.table().swap(LIV, CHE);
        myTable.actions().submitAndAwaitReload();

        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.predictionFor(player, season).getAtRoundNumber()).isEqualTo(1);
        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, MCI, CHE, LIV, TOT, NEW, AVL, EVE);
    }

    @Test
    @DisplayName("set up in pre-season: the first gameweek opens with opening swaps")
    void setUpInPreSeasonGetsOpeningSwaps() {
        Season season = a.season().withCurrentRound(1).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withPreSeasonSetup().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(OPENING_SWAP);
        myTable.table().swap(ARS, LIV).swap(CHE, NEW);
        myTable.actions().submitAndAwaitReload();

        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.predictionFor(player, season).getAtRoundNumber()).isEqualTo(1);
    }
}
