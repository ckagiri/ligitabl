package com.ligitabl.app.ui.pages;

import com.microsoft.playwright.Page;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
abstract class BasePage {

    protected final Page page;

    /** Selector for the element that holds the page's own content, without the navbar. */
    private final String root;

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
        page.waitForFunction(
                "root => window.Alpine && document.querySelector(root)"
                        + " && !document.querySelector(root + ' [x-cloak]')",
                root);
    }
}
