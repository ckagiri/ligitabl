package com.ligitabl.app.ui.mytable;

import static com.ligitabl.app.ui.testdata.Teams.ARS;
import static com.ligitabl.app.ui.testdata.Teams.LIV;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.MyTablePage;
import com.ligitabl.app.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;
import com.ligitabl.model.domain.league.Season;

@DisplayName("My Table: what the submit button says")
class SubmitLabelsUiIT extends AbstractUiIT {

    @Test
    @DisplayName("setup not used yet: submit to join")
    void setupUnused() {
        a.season().withCurrentRound(5).build();

        assertLabels(a.player().build(), "Submit Prediction to Join", "Submit Prediction to Join (1)");
    }

    @Test
    @DisplayName("joined: update, once there is something to update")
    void joined() {
        Season season = a.season().withCurrentRound(5).build();
        User player = a.player().build();
        a.prediction().with(player).with(season).build();
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.actions().assertSubmitDisabled("Update Prediction");
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitEnabled("Update Prediction (1)");
    }

    private void assertLabels(User player, String withoutSwaps, String withOneSwap) {
        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.actions().assertSubmitEnabled(withoutSwaps);
        myTable.table().swap(ARS, LIV);
        myTable.actions().assertSubmitEnabled(withOneSwap);
    }
}
