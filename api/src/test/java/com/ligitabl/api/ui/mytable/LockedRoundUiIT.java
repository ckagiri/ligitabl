package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.LOCKED;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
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
        assertThat(the.savedOrderFor(player, season)).containsExactly(MCI, ARS, LIV, CHE, TOT, NEW);
    }
}
