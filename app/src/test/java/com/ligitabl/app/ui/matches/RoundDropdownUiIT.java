package com.ligitabl.app.ui.matches;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.ligitabl.app.ui.pages.MatchesPage;
import com.ligitabl.app.ui.support.AbstractUiIT;

@DisplayName("Matches: round dropdown")
class RoundDropdownUiIT extends AbstractUiIT {

    @Test
    @DisplayName("the page stays uncovered while a round loads")
    void noOverlayWhileARoundLoads() {
        a.season().withCurrentRound(5).build();
        MatchesPage matches = app.matches().open(5);

        matches.selectRoundThatNeverLoads(4);

        matches.assertNotCoveredByOverlay();
    }
}
