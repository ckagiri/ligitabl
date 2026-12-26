package com.ligitabl.api.ui.pages;

import com.microsoft.playwright.Page;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
abstract class BasePage {

    protected final Page page;

    protected void goTo(String path) {
        page.navigate(path);
        awaitAlpine();
    }

    protected void reloadPage() {
        page.reload();
        awaitAlpine();
    }

    /** {@code x-cloak} hides content until Alpine starts, so without this "not shown" passes on a blank page. */
    protected void awaitAlpine() {
        page.waitForFunction("() => window.Alpine && document.querySelector('#prediction-page')"
                + " && !document.querySelector('#prediction-page [x-cloak]')");
    }
}
