package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.pages.components.BannerKey.LOCKED;
import static com.ligitabl.app.ui.pages.components.BannerKey.OPENING_SWAP;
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
        myTable.banners().assertShowing(SETUP);
        myTable.banners().assertText(SETUP, "You're in from Gameweek 5!");
        myTable.statusIndicator().assertHidden();
        myTable.editor()
                .assertFlags(
                        EditorFlags.builder().editMode("SETUP").roundOpen(true).canInteract(true));
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Save My Setup");
    }

    @Test
    @DisplayName("saving the setup on the way to another page: only a page of this site is followed")
    void savingOnTheWayToAnotherPage() {
        Season season = a.season().withCurrentRound(5).build();
        User invited = a.player().build();
        app.loginAs(invited).myTable().openWithNext("/faq").actions().saveSetupAndAwaitPage("/faq");

        User misled = a.player().build();
        MyTablePage myTable = app.loginAs(misled).myTable().openWithNext("//other.example/");
        myTable.actions().saveSetupAndAwaitReload();

        myTable.editor()
                .assertFlags(
                        EditorFlags.builder().editMode("NONE").roundOpen(true).canInteract(true));
        assertThat(the.predictionFor(misled, season).isSetupAvailable()).isFalse();
    }

    @Test
    @DisplayName("the setup takes as many swaps as they like")
    void setupHasNoSwapLimit() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.table().moveDown(MCI, 7);
        myTable.changes().assertNoLimit();
        myTable.actions().assertSubmitEnabled("Save My Setup (7)");
        myTable.actions().saveSetupAndAwaitReload();

        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, LIV, CHE, TOT, NEW, AVL, EVE, MCI);
    }

    @Test
    @DisplayName("once the last round locks, an unsaved setup gives way to the table being scored")
    void unsavedSetupIsNotShownAsTheirTable() {
        Season season = a.season().onLastRound(a.round().setPosition(5)).build();
        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();
        myTable.table().swap(MCI, ARS);
        seasonProgress.lockCurrentRound(season);

        myTable.reload();

        myTable.banners().assertVariant(LOCKED, "seasonCompleting");
        myTable.actions().assertAbsent();
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
    }

    @Test
    @DisplayName("the round locks while they build: the setup still saves, for the next round")
    void roundLocksBeforeTheySave() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.table().swap(MCI, ARS);
        seasonProgress.lockCurrentRound(season);

        myTable.actions().saveSetupAndAwaitReload();

        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.banners().assertText(LOCKED, "Gameweek 5 keeps the table you had before.");
        assertThat(the.predictionFor(player, season).getRankingsRound()).isEqualTo(6);
        assertThat(the.savedOrderFor(player, season)).containsExactly(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
    }

    @Test
    @DisplayName("backing out of the confirmation keeps the changes and the setup")
    void backOutOfSaving() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.table().swap(MCI, ARS);

        myTable.actions().backOutOfSavingSetup();

        myTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.actions().assertSubmitEnabled("Save My Setup (1)");
        assertThat(the.predictionFor(player, season).isSetupAvailable()).isTrue();
    }

    @Test
    @DisplayName("an older table can start again from newer standings, and go back")
    void startFromLatestStandings() {
        Season season = a.season()
                .withCurrentRound(5)
                .withStandings(3, EVE, AVL, NEW, TOT, CHE, LIV, ARS, MCI)
                .build();
        User player = a.player().build();
        a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(2)
                .withSetupAvailable()
                .build();
        MyTablePage myTable = app.loginAs(player).myTable().open();
        myTable.banners().assertText(SETUP, "✨ One-Time Setup Make as many swaps as you like");
        myTable.assertLatestOffered("GW3");

        myTable.startFromLatest();
        myTable.table().assertOrder(EVE, AVL, NEW, TOT, CHE, LIV, ARS, MCI);

        myTable.changes().resetAll();
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.assertLatestOffered("GW3");

        myTable.startFromLatest();
        myTable.table().swap(EVE, AVL);
        myTable.actions().saveSetupAndAwaitReload();

        assertThat(the.savedOrderFor(player, season)).containsExactly(AVL, EVE, NEW, TOT, CHE, LIV, ARS, MCI);
    }

    @Test
    @DisplayName("a new player already starts from the newer standings, so they aren't offered")
    void latestNotOfferedToANewPlayer() {
        a.season()
                .withCurrentRound(5)
                .withStandings(3, EVE, AVL, NEW, TOT, CHE, LIV, ARS, MCI)
                .build();

        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        myTable.table().assertOrder(EVE, AVL, NEW, TOT, CHE, LIV, ARS, MCI);
        myTable.assertLatestNotOffered();
    }

    @Test
    @DisplayName("saving the table as it is uses the setup and starts the cooldown")
    void saveWithoutSwaps() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.actions().saveSetupAndAwaitReload();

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
        myTable.actions().saveSetupAndAwaitReload();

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
        myTable.banners().assertVariant(LOCKED, "setup");
        myTable.editor()
                .assertFlags(
                        EditorFlags.builder().editMode("SETUP").roundOpen(true).canInteract(true));
        myTable.actions().saveSetupAndAwaitReload();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.entryFor(player, season).getJoinedAtRound()).isEqualTo(6);
    }

    @Test
    @DisplayName("the last round locks before they save: the reason stays until they try again")
    void refusedSaveSaysWhy() {
        Season season = a.season().onLastRound(a.round().setPosition(5)).build();
        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        seasonProgress.lockCurrentRound(season);

        myTable.actions().saveSetupExpectingRefusal("The final gameweek has locked, so it's too late to save a table.");
        myTable.actions().assertSavingAgainClearsTheReason();
    }

    @Test
    @DisplayName("last round locked: too late to join")
    void tooLateInTheLastRound() {
        a.season().onLastRound(a.round().setPosition(5).locked()).build();

        MyTablePage myTable = app.loginAs(a.player().build()).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "seasonCompleting");
        myTable.editor().assertFlags(EditorFlags.builder().editMode("NONE").lastRound(true));
        myTable.actions().assertAbsent();
    }

    @Test
    @DisplayName("locked round they are already playing: the setup counts from the next one")
    void setupWhileLocked() {
        Season season =
                a.season().withCurrentRound(a.round().setPosition(5).locked()).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).withSetupAvailable().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "setup");
        myTable.banners().assertText(LOCKED, "It's scored from Gameweek 6. Gameweek 5 keeps the table you have now.");
        myTable.table().swap(ARS, LIV);
        myTable.actions().saveSetupAndAwaitReload();

        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.statusIndicator().assertCooldown("24h");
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

        myTable.banners().assertShowing(SETUP);
        myTable.table().assertOrder(ARS, MCI, LIV, CHE, TOT, NEW, AVL, EVE);
        myTable.table().swap(LIV, CHE);
        myTable.actions().saveSetupAndAwaitReload();

        myTable.statusIndicator().assertCooldown("24h");
        assertThat(the.predictionFor(player, season).getRankingsRound()).isEqualTo(1);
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
        assertThat(the.predictionFor(player, season).getRankingsRound()).isEqualTo(1);
    }
}
