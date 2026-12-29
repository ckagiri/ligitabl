package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import com.ligitabl.app.ui.pages.components.LeaderboardTable;
import com.ligitabl.app.ui.pages.components.PhasePicker;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Route;

/** {@code /leaderboard}, the same for guests and players apart from the highlighted row. */
public class LeaderboardPage extends BasePage {

    LeaderboardPage(Page page) {
        super(page, "[data-testid='leaderboard']");
    }

    /** A new visit, with no board asked for. */
    public LeaderboardPage open() {
        goTo("/leaderboard");
        return this;
    }

    /** Keeps the board's response back until the returned action runs, as a slow network would. */
    public Runnable holdBoard(String code) {
        List<Route> held = new ArrayList<>();
        page.route("**/leaderboard?phase=" + code, held::add);
        return () -> held.forEach(Route::resume);
    }

    public void reload() {
        reloadPage();
    }

    public void goBack() {
        page.goBack();
    }

    public void goForward() {
        page.goForward();
    }

    public PhasePicker phases() {
        return new PhasePicker(page.getByTestId("leaderboard"));
    }

    public LeaderboardTable table() {
        return new LeaderboardTable(page.locator("#leaderboard-content"));
    }

    public void assertNoSidewaysScroll() {
        Object overflow =
                page.evaluate("() => document.documentElement.scrollWidth - document.documentElement.clientWidth");
        assertEquals(0, overflow, "pixels the page scrolls sideways");
    }

    public void assertPhaseInUrl(String code) {
        assertThat(page).hasURL(Pattern.compile("/leaderboard\\?phase=" + code + "$"));
    }

    public void assertNoPhaseInUrl() {
        assertThat(page).hasURL(Pattern.compile("/leaderboard$"));
    }
}
