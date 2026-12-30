package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.pages.components.BannerKey.NEXT_SWAP;
import static com.ligitabl.app.ui.pages.components.BannerKey.OPENING_SWAP;
import static com.ligitabl.app.ui.pages.components.BannerKey.SWAP_AVAILABLE;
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

import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: swap allowances across two rounds")
class SwapAllowanceJourneyUiIT extends AbstractUiIT {

    @Test
    @DisplayName("free first swap, cooldown, opening swaps next round, cooldown, swap available")
    void swapAllowancesAcrossRounds() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(NEXT_SWAP);
        // Taps that cancel out leave one net swap, which is the one to send.
        myTable.table().swap(MCI, EVE).swap(MCI, EVE).swap(ARS, LIV);
        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing();
        myTable.statusIndicator().assertCooldown("24h");
        myTable.table().assertOrder(MCI, LIV, ARS, CHE, TOT, NEW, AVL, EVE);

        seasonProgress.advanceToNextRound(season);
        myTable.reload();

        myTable.banners().assertShowing(OPENING_SWAP);
        myTable.statusIndicator().assertHidden();
        myTable.table().swap(MCI, NEW).swap(CHE, TOT);
        myTable.actions().submitAndAwaitReload();

        myTable.banners().assertShowing();
        myTable.statusIndicator().assertCooldown("24h");

        clock.advance(Duration.ofHours(24).plusMinutes(1));
        myTable.reload();

        myTable.banners().assertShowing(SWAP_AVAILABLE);
        myTable.statusIndicator().assertHidden();
        assertThat(the.savedOrderFor(player, season)).containsExactly(NEW, LIV, ARS, TOT, CHE, MCI, AVL, EVE);
    }
}
