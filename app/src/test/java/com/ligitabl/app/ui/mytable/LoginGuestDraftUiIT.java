package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.pages.components.BannerKey.GUEST;
import static com.ligitabl.app.ui.pages.components.BannerKey.NEXT_SWAP;
import static com.ligitabl.app.ui.pages.components.BannerKey.SETUP;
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
import org.springframework.beans.factory.annotation.Autowired;

import com.ligitabl.app.ui.pages.GuestTablePage;
import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.Email;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;
import com.ligitabl.model.repo.UserRepo;

@DisplayName("My Table: a guest's draft after login")
class LoginGuestDraftUiIT extends AbstractUiIT {

    @Autowired
    private UserRepo userRepo;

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
        myTable.banners().assertShowing(SETUP);
        myTable.banners().assertText(SETUP, "We've brought over the table you made as a guest.");
        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Save My Setup (2)");

        myTable.reload();
        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);

        myTable.actions().saveSetupAndAwaitReload();

        myTable.table().assertOrder(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, MCI, LIV, NEW, TOT, CHE, AVL, EVE);
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(5);
    }

    @Test
    @DisplayName("a new player keeps the draft through sign-up and is entered straight away")
    void draftSurvivesSignUp() {
        Season season = a.season().withCurrentRound(5).build();
        draftAsGuest();

        app.session().signUp("new-player@example.com");
        MyTablePage myTable = app.myTable().open();

        User player =
                userRepo.findByEmail(Email.create("new-player@example.com")).orElseThrow();
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(5);
        assertThat(the.predictionFor(player, season).isSetupAvailable()).isTrue();
        myTable.banners().assertText(SETUP, "We've brought over the table you made as a guest.");
        myTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Save My Setup (1)");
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

        myTable.banners().assertShowing(SETUP);
        myTable.banners().assertText(SETUP, "You're in from Gameweek 6!");
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.assertGuestDraftCleared();
    }

    @Test
    @DisplayName("a table made as a guest replaces an older unsaved draft")
    void guestDraftBeatsAnOlderDraft() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();
        app.loginAs(player).myTable().open().table().swap(AVL, EVE);
        app.expireSession();
        draftAsGuest();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Save My Setup (1)");
    }

    @Test
    @DisplayName("logging out drops an unsaved draft")
    void loggingOutDropsTheDraft() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.table().swap(AVL, EVE);
        myTable.reload();
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, EVE, AVL);

        app.logOut().loginAs(player).myTable().open();

        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
    }

    private void draftAsGuest() {
        GuestTablePage guestTable = app.guestTable().open();
        guestTable.table().swap(MCI, ARS);
        guestTable.awaitDraftSaved(1);
    }
}
