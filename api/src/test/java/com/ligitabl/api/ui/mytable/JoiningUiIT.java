package com.ligitabl.api.ui.mytable;

import static com.ligitabl.api.ui.pages.components.BannerKey.CREATE_ENTRY;
import static com.ligitabl.api.ui.testdata.Teams.ARS;
import static com.ligitabl.api.ui.testdata.Teams.CHE;
import static com.ligitabl.api.ui.testdata.Teams.LIV;
import static com.ligitabl.api.ui.testdata.Teams.MCI;
import static com.ligitabl.api.ui.testdata.Teams.NEW;
import static com.ligitabl.api.ui.testdata.Teams.TOT;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.api.ui.pages.MyTablePage;
import com.ligitabl.api.ui.pages.components.EditorFlags;
import com.ligitabl.api.ui.support.AbstractUiIT;
import com.ligitabl.model.domain.identity.User;

@DisplayName("My Table: joining")
class JoiningUiIT extends AbstractUiIT {

    @Test
    @DisplayName("open round, not joined: the baseline table is ready to submit as it is")
    void readyToJoinAnOpenRound() {
        a.season().withCurrentRound(5).build();
        User player = a.player().build();

        MyTablePage myTable = app.loginAs(player).myTable().open();

        myTable.banners().assertShowing(CREATE_ENTRY);
        myTable.banners().assertText(CREATE_ENTRY, "Ready to Predict!");
        myTable.statusIndicator().assertHidden();
        myTable.editor()
                .assertFlags(EditorFlags.builder()
                        .accessMode("CAN_CREATE_ENTRY")
                        .roundOpen(true)
                        .canSwap(true)
                        .canInteract(true)
                        .initialPrediction(true));
        myTable.table().assertOrder(MCI, ARS, LIV, CHE, TOT, NEW);
        myTable.actions().assertSubmitEnabled("Submit Prediction to Join");
    }
}
