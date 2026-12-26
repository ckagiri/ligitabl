package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.GUEST;
import static com.ligitabl.api.ui.pages.components.BannerKey.HISTORICAL;
import static com.ligitabl.api.ui.pages.components.BannerKey.INACTIVE;
import static com.ligitabl.api.ui.pages.components.BannerKey.OFF_SEASON;
import static com.ligitabl.api.ui.pages.components.BannerKey.SETUP_MODE;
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

import com.ligitabl.api.ui.pages.GuestTablePage;
import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.pages.components.EditorFlags;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.domain.prediction.SeasonPrediction;

@DisplayName("My Table: season not in play")
class SeasonStateUiIT extends AbstractUiIT {

    @Test
    @DisplayName("setup mode: nothing can be edited")
    void setupMode() {
        Season season = a.season().withCurrentRound(5).inSetupMode().build();
        User player = a.player().build();
        a.prediction()
                .with(player)
                .with(season)
                .withRankings(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE)
                .build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(SETUP_MODE);
        // Pins current code: a player who has joined sees the baseline and not their own table.
        myTable.assertSource("Last Season Baseline");
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.editor()
                .assertFlags(
                        EditorFlags.builder().accessMode("CAN_CREATE_ENTRY").roundOpen(true));
        myTable.actions().assertAbsent();
        myTable.table().assertIgnoresSwap(ARS, LIV);
    }

    @Test
    @DisplayName("setup mode, guest: business as usual")
    void setupModeGuest() {
        a.season().withCurrentRound(5).inSetupMode().build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(GUEST);
        guestTable.table().swap(ARS, LIV);
    }

    @Test
    @DisplayName("inactive season: nothing can be edited")
    void inactive() {
        Season season = a.season().withCurrentRound(5).inactive().build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(INACTIVE);
        myTable.roundState().assertHidden();
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("EDITABLE").roundOpen(true));
        myTable.actions().assertAbsent();
    }

    @Test
    @DisplayName("off-season with a date: the last result and a countdown to pre-season")
    void offSeasonWithADate() {
        Season season = a.season()
                .offSeason()
                .withPreSeasonOpeningIn(Duration.ofDays(10))
                .build();
        User player = a.player().build();
        SeasonPrediction prediction =
                a.prediction().with(player).with(season).withJoinRound(2).build();
        a.roundResult().with(prediction).withRound(5).build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(HISTORICAL, OFF_SEASON);
        myTable.banners().assertText(HISTORICAL, "You scored 32 points");
        myTable.banners().assertText(OFF_SEASON, "Pre-season opens in 10 days");
        myTable.roundState().assertShows("Finalized");
        myTable.historicalTable().assertScored();
    }

    @Test
    @DisplayName("off-season without a date, not joined: check back soon")
    void offSeasonWithoutADate() {
        a.season().offSeason().build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(HISTORICAL, OFF_SEASON);
        myTable.banners().assertText(OFF_SEASON, "dates haven't been announced yet");
        myTable.historicalTable().assertNotScored();
        myTable.actions().assertAbsent();
    }
}
