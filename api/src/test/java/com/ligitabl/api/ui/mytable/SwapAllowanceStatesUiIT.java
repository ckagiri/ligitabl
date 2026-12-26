package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.NEXT_SWAP;
import static com.ligitabl.api.ui.pages.components.BannerKey.OPENING_SWAP;
import static com.ligitabl.api.ui.pages.components.BannerKey.SWAP_AVAILABLE;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;

import java.time.Duration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.pages.components.EditorFlags;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.api.ui.testdata.PredictionBuilder;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: swap allowance in an open round")
class SwapAllowanceStatesUiIT extends AbstractUiIT {

    @Test
    @DisplayName("never swapped: one swap, with no wait")
    void firstSwapIsFree() {
        MyTablePage myTable = openAs(a.prediction());

        myTable.banners().assertShowing(NEXT_SWAP);
        myTable.statusIndicator().assertHidden();
        myTable.editor().assertFlags(editable());
        myTable.table().moveDown(MCI, 1);
        myTable.changes().assertWithinLimit(1);
        myTable.actions().assertSubmitEnabled("Update Prediction (1)");

        myTable.table().moveDown(MCI, 1);
        myTable.changes().assertOverLimit(1, "Only 1 swap allowed per 24h");
        myTable.actions().assertSubmitDisabled("Update Prediction (2)");
    }

    @Test
    @DisplayName("on cooldown: swaps can be tried but not submitted")
    void onCooldown() {
        MyTablePage myTable = openAs(a.prediction().withLastSwapAgo(Duration.ofHours(1)));

        myTable.banners().assertShowing();
        myTable.statusIndicator().assertCooldown("23h");
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("READONLY")
                        .roundOpen(true)
                        .canInteract(true));
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitDisabled("Update Prediction (1)");
    }

    @Test
    @DisplayName("opening window: two swaps, and a third is over the limit")
    void openingWindow() {
        MyTablePage myTable = openAs(a.prediction().withOpeningWindowOpen());

        myTable.banners().assertShowing(OPENING_SWAP);
        myTable.editor().assertFlags(editable().openingRound(true));
        myTable.table().moveDown(MCI, 2);
        myTable.changes().assertWithinLimit(2);
        myTable.actions().assertSubmitEnabled("Update Prediction (2)");

        myTable.table().moveDown(MCI, 1);
        myTable.changes().assertOverLimit(2, "Max 2 swaps allowed");
        myTable.actions().assertSubmitDisabled("Update Prediction (3)");
    }

    @Test
    @DisplayName("opening window: a cooldown from the last round doesn't hold it back")
    void openingWindowIgnoresARunningCooldown() {
        MyTablePage myTable = openAs(a.prediction().withOpeningWindowOpen().withLastSwapAgo(Duration.ofHours(1)));

        myTable.banners().assertShowing(OPENING_SWAP);
        myTable.statusIndicator().assertHidden();
        myTable.editor().assertFlags(editable().openingRound(true));
        myTable.table().swap(ARS, LIV);
        myTable.actions().submitAndAwaitReload();
        myTable.statusIndicator().assertCooldown("24h");
    }

    @Test
    @DisplayName("cooldown over: one swap available")
    void cooldownOver() {
        MyTablePage myTable = openAs(a.prediction().withLastSwapAgo(Duration.ofHours(25)));

        myTable.banners().assertShowing(SWAP_AVAILABLE);
        myTable.statusIndicator().assertHidden();
        myTable.editor().assertFlags(editable());
        myTable.actions().assertSubmitDisabled("Update Prediction");
    }

    private MyTablePage openAs(PredictionBuilder prediction) {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        prediction.with(player).with(season).build();
        return app.loginAs(player).myTable().open();
    }

    private static EditorFlags.EditorFlagsBuilder editable() {
        return EditorFlags.builder()
                .accessMode("EDITABLE")
                .roundOpen(true)
                .canSwap(true)
                .canInteract(true);
    }
}
