package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.LOCKED;
import static com.ligitabl.api.ui.pages.components.BannerKey.NEXT_SWAP;
import static com.ligitabl.api.ui.pages.components.BannerKey.SWAP_AVAILABLE;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.AVL;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
import static com.ligitabl.api.ui.testdata.Teams.EVE;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;
import static com.ligitabl.api.ui.testdata.Teams.NEW;
import static com.ligitabl.api.ui.testdata.Teams.TOT;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.pages.components.EditorFlags;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.api.ui.testdata.PredictionBuilder;
import com.ligitabl.api.ui.testdata.RoundBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: round locked")
class LockedRoundUiIT extends AbstractUiIT {

    @Test
    @DisplayName("matches under way: swaps can be tried but not submitted")
    void lockedOnceMatchesAreUnderWay() {
        assertSwapsAreLocked(a.round().locked());
    }

    @Test
    @DisplayName("kickoff has passed but the feed still says scheduled: locked just the same")
    void lockedAtKickOffWhileTheFeedLags() {
        assertSwapsAreLocked(a.round().kickedOff());
    }

    @Test
    @DisplayName("never swapped: the banner still offers a swap the round won't take")
    void neverSwapped() {
        MyTablePage myTable = openLockedAs(a.prediction().withJoinRound(2));

        // Pins current code: "Next Swap Available!" hides the locked banner.
        myTable.banners().assertShowing(NEXT_SWAP);
        myTable.banners().assertText(NEXT_SWAP, "Next Swap Available!");
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").canInteract(true));
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitDisabled();
    }

    @Test
    @DisplayName("joined for the next round, never swapped: the free swap still works")
    void nextRoundPlayerSwapsFreely() {
        MyTablePage myTable = openLockedAs(a.prediction().withNextRoundTarget());

        myTable.banners().assertShowing(NEXT_SWAP);
        myTable.banners().assertText(NEXT_SWAP, "Your prediction will be scored next round.");
        myTable.editor().assertFlags(nextRoundPlayer("EDITABLE").canSwap(true));
        myTable.table().swap(ARS, LIV);
        myTable.actions().submitAndAwaitReload();
        myTable.statusIndicator().assertCooldown("24h");
    }

    @Test
    @DisplayName("joined for the next round, on cooldown: wait it out")
    void nextRoundPlayerOnCooldown() {
        MyTablePage myTable = openLockedAs(a.prediction().withNextRoundTarget().withLastSwapAgo(Duration.ofHours(1)));

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.statusIndicator().assertCooldown("23h");
        myTable.editor().assertFlags(nextRoundPlayer("READONLY"));
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitDisabled();
    }

    @Test
    @DisplayName("joined for the next round, cooldown over: a swap is available")
    void nextRoundPlayerAfterCooldown() {
        MyTablePage myTable = openLockedAs(a.prediction().withNextRoundTarget().withLastSwapAgo(Duration.ofHours(25)));

        myTable.banners().assertShowing(LOCKED, SWAP_AVAILABLE);
        myTable.banners().assertVariant(LOCKED, "futureRoundSwap");
        myTable.statusIndicator().assertHidden();
        myTable.editor().assertFlags(nextRoundPlayer("EDITABLE").canSwap(true));
    }

    @Test
    @DisplayName("last round: the season is completing and the table is fixed")
    void lastRound() {
        Season season =
                a.season().onLastRound(a.round().setPosition(5).locked()).build();
        MyTablePage myTable = openAs(a.prediction().withLastSwapAgo(Duration.ofDays(3)), season);

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "seasonCompleting");
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").lastRound(true));
        myTable.actions().assertAbsent();
        myTable.table().assertIgnoresSwap(ARS, LIV);
    }

    private MyTablePage openLockedAs(PredictionBuilder prediction) {
        return openAs(
                prediction,
                a.season().withCurrentRound(a.round().setPosition(5).locked()).build());
    }

    private MyTablePage openAs(PredictionBuilder prediction, Season season) {
        User player = a.player().build();
        prediction.with(player).with(season).build();
        return app.loginAs(player).myTable().open();
    }

    private static EditorFlags.EditorFlagsBuilder nextRoundPlayer(String accessMode) {
        return EditorFlags.builder().accessMode(accessMode).roundOpen(true).canInteract(true);
    }

    private void assertSwapsAreLocked(RoundBuilder currentRound) {
        Season season = a.season().withCurrentRound(currentRound.setPosition(5)).build();
        User player = a.player().build();
        a.prediction()
                .with(player)
                .with(season)
                .withJoinRound(2)
                .withLastSwapAgo(Duration.ofDays(3))
                .build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(LOCKED);
        myTable.banners().assertVariant(LOCKED, "locked");
        myTable.statusIndicator().assertHidden();
        myTable.editor()
                .assertFlags(EditorFlags.builder().accessMode("READONLY").canInteract(true));

        // Pins current code: the table still takes swaps while locked, and only submitting is blocked.
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitDisabled();

        assertThat(app.session().postSwap(ARS, LIV).status()).isEqualTo(409);
        assertThat(the.savedOrderFor(player, season)).containsExactly(MCI, ARS, LIV, CHE, TOT, NEW, AVL, EVE);
    }
}
