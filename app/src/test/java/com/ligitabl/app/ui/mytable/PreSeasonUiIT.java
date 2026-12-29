package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.pages.components.BannerKey.PRE_SEASON_CTA;
import static com.ligitabl.app.ui.pages.components.BannerKey.REGISTERED;
import static com.ligitabl.app.ui.testdata.Teams.ARS;
import static com.ligitabl.app.ui.testdata.Teams.AVL;
import static com.ligitabl.app.ui.testdata.Teams.CHE;
import static com.ligitabl.app.ui.testdata.Teams.EVE;
import static com.ligitabl.app.ui.testdata.Teams.LIV;
import static com.ligitabl.app.ui.testdata.Teams.MCI;
import static com.ligitabl.app.ui.testdata.Teams.NEW;
import static com.ligitabl.app.ui.testdata.Teams.TOT;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.GuestTablePage;
import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.pages.components.EditorFlags;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: pre-season")
class PreSeasonUiIT extends AbstractUiIT {

    @Test
    @DisplayName("guest: the call to action counts down to the start")
    void guestSeesTheCountdown() {
        a.season().preSeason(Duration.ofDays(12)).build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(PRE_SEASON_CTA);
        guestTable.banners().assertText(PRE_SEASON_CTA, "Competition starts in 12 days");
    }

    @Test
    @DisplayName("signing in registers them, with the baseline table ready to set up")
    void signingInRegisters() {
        Season season = a.season().preSeason(Duration.ofDays(12)).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        assertThat(the.entryFor(player, season).getJoinedAtRound()).isZero();
        myTable.banners().assertShowing(PRE_SEASON_CTA);
        myTable.roundState().assertHidden();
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
    @DisplayName("saving the setup keeps the table under round 0")
    void saveTheSetup() {
        Season season = a.season().preSeason(Duration.ofDays(12)).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.table().swap(MCI, ARS).swap(CHE, NEW);
        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing(REGISTERED);
        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.predictionFor(player, season).isPreSeasonRegistration()).isTrue();
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isZero();
    }

    @Test
    @DisplayName("setup saved: the table is fixed until predictions open")
    void setupSaved() {
        Season season = a.season().preSeason(Duration.ofDays(12)).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withPreSeasonSetup().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(REGISTERED);
        myTable.banners().assertText(REGISTERED, "12 days to go");
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("EDITABLE")
                        .roundOpen(true)
                        .preSeasonRegistration(true));
        myTable.actions().assertAbsent();
        myTable.table().assertIgnoresSwap(ARS, LIV);
    }

    @Test
    @DisplayName("less than a day to go: starting soon instead of a count")
    void startingSoon() {
        Season season = a.season().preSeason(Duration.ofHours(12)).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withPreSeasonSetup().build();

        GuestTablePage guestTable = app.guestTable().open();
        guestTable.banners().assertText(PRE_SEASON_CTA, "Competition is about to start");

        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.banners().assertText(REGISTERED, "Starting soon");
    }
}
