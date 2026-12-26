package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.GUEST;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.AVL;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
import static com.ligitabl.api.ui.testdata.Teams.EVE;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;
import static com.ligitabl.api.ui.testdata.Teams.NEW;
import static com.ligitabl.api.ui.testdata.Teams.TOT;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.GuestTablePage;
import com.ligitabl.api.ui.support.AbstractUiIT;

@DisplayName("My Table: guests")
class GuestTableUiIT extends AbstractUiIT {

    @Test
    @DisplayName("open round: a playable baseline table and a call to sign up")
    void openRound() {
        a.season().withCurrentRound(5).build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(GUEST);
        guestTable.banners().assertText(GUEST, "up to 5 swaps");
        guestTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        guestTable.assertSignUpOffered("Sign Up to Save Prediction");
        guestTable.assertNoRoundNavOrSubmit();
    }

    @Test
    @DisplayName("a sixth swap is over the limit")
    void sixthSwapIsOverTheLimit() {
        a.season().withCurrentRound(5).build();
        GuestTablePage guestTable = app.guestTable().open();

        guestTable.table().moveDown(MCI, 5);
        guestTable.changes().assertWithinLimit(5);
        guestTable.assertSignUpOffered("Sign Up to Save Prediction (5)");

        guestTable.table().moveDown(MCI, 1);
        guestTable.changes().assertOverLimit(5, "Max 5 swaps allowed");
    }

    @Test
    @DisplayName("locked round: the table stays playable")
    void lockedRound() {
        a.season().withCurrentRound(a.round().setPosition(5).locked()).build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(GUEST);
        guestTable.banners().assertText(GUEST, "Matches In Progress");
        guestTable.table().swap(ARS, LIV);
    }

    @Test
    @DisplayName("last round locked: signing up is for future competitions")
    void lastRoundLocked() {
        a.season().onLastRound(a.round().setPosition(5).locked()).build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(GUEST);
        guestTable.banners().assertText(GUEST, "This is the final round.");
        guestTable.banners().assertText(GUEST, "to join future competitions");
    }

    @Test
    @DisplayName("last round over: the banner says the season has completed")
    void seasonCompleted() {
        a.season().onLastRound(a.round().setPosition(5).advanced()).build();

        GuestTablePage guestTable = app.guestTable().open();

        guestTable.banners().assertShowing(GUEST);
        guestTable.banners().assertText(GUEST, "This season has completed.");
        // Pins current code: guests keep a playable table after the season ends.
        guestTable.table().swap(ARS, LIV);
    }

    @Test
    @DisplayName("the draft survives a reload")
    void draftSurvivesReload() {
        a.season().withCurrentRound(5).build();
        GuestTablePage guestTable = app.guestTable().open();
        guestTable.table().swap(MCI, ARS);
        guestTable.awaitDraftSaved(1);

        guestTable.reload();

        guestTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
    }
}
