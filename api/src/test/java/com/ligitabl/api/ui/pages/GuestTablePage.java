package com.ligitabl.api.ui.pages;

import com.ligitabl.api.ui.pages.components.Banners;
import com.ligitabl.api.ui.pages.components.PredictionTable;
import com.microsoft.playwright.Page;

/** {@code /my-table/guest}: no round navigation and nothing to submit, so neither is offered here. */
public class GuestTablePage extends BasePage {

    GuestTablePage(Page page) {
        super(page);
    }

    public GuestTablePage open() {
        goTo("/my-table/guest");
        return this;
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
