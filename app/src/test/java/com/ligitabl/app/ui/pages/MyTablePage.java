package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import com.ligitabl.app.ui.pages.components.ActionsFooter;
import com.ligitabl.app.ui.pages.components.Banners;
import com.ligitabl.app.ui.pages.components.ChangesSummary;
import com.ligitabl.app.ui.pages.components.EditorState;
import com.ligitabl.app.ui.pages.components.HistoricalTable;
import com.ligitabl.app.ui.pages.components.PredictionTable;
import com.ligitabl.app.ui.pages.components.RoundNav;
import com.ligitabl.app.ui.pages.components.RoundState;
import com.ligitabl.app.ui.pages.components.StatusIndicator;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** {@code /my-table} for a logged-in player. */
public class MyTablePage extends BasePage {

    MyTablePage(Page page) {
        super(page, "#prediction-page");
    }

    public MyTablePage open() {
        goTo("/my-table");
        return this;
    }

    public MyTablePage open(int round) {
        goTo("/my-table?round=" + round);
        return this;
    }

    /** With somewhere to go once the table is saved, as a contest invitation sends a new player. */
    public MyTablePage openWithNext(String next) {
        goTo("/my-table?next=" + URLEncoder.encode(next, StandardCharsets.UTF_8));
        return this;
    }

    /** For a round the app refuses to show: it renders the error page instead. */
    public ErrorPage openRefused(int round) {
        return new ErrorPage(page, page.navigate("/my-table?round=" + round));
    }

    public MyTablePage reload() {
        reloadPage();
        return this;
    }

    public Banners banners() {
        return new Banners(page);
    }

    public EditorState editor() {
        return new EditorState(page.getByTestId("prediction-editor"));
    }

    public PredictionTable table() {
        return new PredictionTable(page.getByTestId("prediction-table"));
    }

    public ActionsFooter actions() {
        return new ActionsFooter(page, this::awaitAlpine);
    }

    public StatusIndicator statusIndicator() {
        return new StatusIndicator(page);
    }

    public ChangesSummary changes() {
        return new ChangesSummary(page);
    }

    public HistoricalTable historicalTable() {
        return new HistoricalTable(page.getByTestId("historical-table"));
    }

    public RoundNav roundNav() {
        return new RoundNav(page, this::awaitAlpine);
    }

    public RoundState roundState() {
        return new RoundState(page.getByTestId("round-state"));
    }

    public void assertViewingRound(int round) {
        assertThat(page.getByTestId("viewing-round")).hasText(String.valueOf(round));
    }

    public void assertSource(String label) {
        assertThat(page.getByTestId("ranking-source")).hasText(label);
    }

    /** The bare URL: the current round is never served under {@code ?round=}. */
    public void assertAtCurrentRoundUrl() {
        assertThat(page).hasURL(Pattern.compile("/my-table$"));
    }

    /** Playable or historical, never both and never neither. */
    public void assertExactlyOneTable() {
        assertThat(page.getByTestId("prediction-table").or(page.getByTestId("historical-table")))
                .hasCount(1);
    }

    /** Offered in the setup when the player's table is older than the one new players get. */
    public MyTablePage startFromLatest() {
        startFromLatestOffer().getByRole(AriaRole.BUTTON).click();
        assertThat(startFromLatestOffer()).isHidden();
        return this;
    }

    public void assertLatestOffered(String label) {
        assertThat(startFromLatestOffer()).containsText(label);
    }

    public void assertLatestNotOffered() {
        assertThat(startFromLatestOffer()).isHidden();
    }

    private Locator startFromLatestOffer() {
        return page.getByTestId("start-from-latest");
    }

    public void assertGuestDraftCleared() {
        page.waitForFunction("() => localStorage.getItem('ligitabl.guestPrediction') === null");
    }
}
