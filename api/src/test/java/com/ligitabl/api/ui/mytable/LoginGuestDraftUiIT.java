package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.CREATE_ENTRY;
import static com.ligitabl.api.ui.pages.components.BannerKey.GUEST;
import static com.ligitabl.api.ui.pages.components.BannerKey.NEXT_SWAP;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.AVL;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
import static com.ligitabl.api.ui.testdata.Teams.EVE;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;
import static com.ligitabl.api.ui.testdata.Teams.NEW;
import static com.ligitabl.api.ui.testdata.Teams.TOT;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.GuestTablePage;
import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: a guest's draft after login")
class LoginGuestDraftUiIT extends AbstractUiIT {

    @Test
    @DisplayName("a player who hasn't joined keeps the draft and can submit it")
    void draftSurvivesLoginAndIsSubmitted() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();

        GuestTablePage guestTable = app.guestTable().open();
        guestTable.banners().assertShowing(GUEST);
        guestTable.table().swap(MCI, ARS).swap(CHE, NEW);
        guestTable.awaitDraftSaved(2);

        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.banners().assertShowing(CREATE_ENTRY);
        myTable.banners().assertText(CREATE_ENTRY, "Your Guest Prediction Imported!");
        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Submit Prediction to Join (2)");

        myTable.actions().submitAndAwaitReload();

        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(5);
    }

    @Test
    @DisplayName("a player who has joined keeps their own table and the draft is dropped")
    void draftDroppedForAJoinedPlayer() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();
        draftAsGuest();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(NEXT_SWAP);
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.assertGuestDraftCleared();
    }

    @Test
    @DisplayName("a draft from an earlier round is dropped")
    void draftFromAnEarlierRoundIsDropped() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        draftAsGuest();
        seasonProgress.advanceToNextRound(season);

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(CREATE_ENTRY);
        myTable.banners().assertText(CREATE_ENTRY, "Ready to Predict!");
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.assertGuestDraftCleared();
    }

    private void draftAsGuest() {
        GuestTablePage guestTable = app.guestTable().open();
        guestTable.table().swap(MCI, ARS);
        guestTable.awaitDraftSaved(1);
    }
}
