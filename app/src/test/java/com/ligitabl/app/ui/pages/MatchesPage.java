package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;
import com.microsoft.playwright.options.AriaRole;

/** {@code /rounds/{round}/matches}, open to everyone. */
public class MatchesPage extends BasePage {

    MatchesPage(Page page) {
        super(page, "#matches-page");
    }

    public MatchesPage open(int round) {
        goTo("/rounds/" + round + "/matches");
        return this;
    }

    /** Picks a round whose response never comes, so the page stays as it is mid-load. */
    public void selectRoundThatNeverLoads(int round) {
        List<Route> held = new ArrayList<>();
        page.route("**/rounds/" + round + "/matches", held::add);
        page.locator("#matches-page").getByRole(AriaRole.COMBOBOX).selectOption(String.valueOf(round));
        page.waitForCondition(() -> !held.isEmpty());
    }

    /** The impersonation overlay is in the shared layout, so every visitor's page has it. */
    public void assertNotCoveredByOverlay() {
        assertThat(page.locator("#impersonation-modal-loading")).isHidden();
    }
}
