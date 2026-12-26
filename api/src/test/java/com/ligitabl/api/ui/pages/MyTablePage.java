package com.ligitabl.api.ui.pages;

import com.ligitabl.api.ui.pages.components.ActionsFooter;
import com.ligitabl.api.ui.pages.components.Banners;
import com.ligitabl.api.ui.pages.components.EditorState;
import com.ligitabl.api.ui.pages.components.PredictionTable;
import com.ligitabl.api.ui.pages.components.StatusIndicator;
import com.microsoft.playwright.Page;

/** {@code /my-table} for a logged-in player. */
public class MyTablePage extends BasePage {

    MyTablePage(Page page) {
        super(page);
    }

    public MyTablePage open() {
        goTo("/my-table");
        return this;
    }

    public MyTablePage reload() {
        page.reload();
        awaitAlpine();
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
}
