package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.ligitabl.app.ui.pages.components.Banners;
import com.ligitabl.app.ui.pages.components.ChangesSummary;
import com.ligitabl.app.ui.pages.components.PredictionTable;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions;

/** {@code /my-table/guest}: no round navigation and nothing to submit, so neither is offered here. */
public class GuestTablePage extends BasePage {

    GuestTablePage(Page page) {
        super(page, "#prediction-page");
    }

    public GuestTablePage open() {
        goTo("/my-table/guest");
        return this;
    }

    public GuestTablePage reload() {
        reloadPage();
        return this;
    }

    public ChangesSummary changes() {
        return new ChangesSummary(page);
    }

    /** The sign-up link, which the page renders twice and shows once. */
    public void assertSignUpOffered(String label) {
        Locator signUp = page.getByTestId("guest-cta").filter(new Locator.FilterOptions().setVisible(true));
        assertThat(signUp).containsText(label, new ContainsTextOptions().setUseInnerText(true));
    }

    public void assertNoRoundNavOrSubmit() {
        assertThat(page.getByTestId("round-nav")).hasCount(0);
        assertThat(page.getByTestId("submit-prediction")).hasCount(0);
    }

    public Banners banners() {
        return new Banners(page);
    }

    public PredictionTable table() {
        return new PredictionTable(page.getByTestId("prediction-table"));
    }

    /** The page saves the draft shortly after a swap; wait until {@code swaps} of them are stored. */
    public GuestTablePage awaitDraftSaved(int swaps) {
        page.waitForFunction(
                "count => JSON.parse(localStorage.getItem('ligitabl.guestPrediction'))?.swapStack?.length === count",
                swaps);
        return this;
    }
}
