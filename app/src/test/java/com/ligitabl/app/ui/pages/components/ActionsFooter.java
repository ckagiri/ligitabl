package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions;

import lombok.RequiredArgsConstructor;

/** The submit button, which the page renders twice and shows once, and the notices around it. */
@RequiredArgsConstructor
public class ActionsFooter {

    private final Page page;
    private final Runnable awaitPageReady;

    public void assertSubmitEnabled(String label) {
        assertThat(submit()).isEnabled();
        assertThat(submit()).containsText(label, new ContainsTextOptions().setUseInnerText(true));
    }

    public void assertSubmitDisabled() {
        assertThat(submit()).isDisabled();
    }

    public void assertSubmitDisabled(String label) {
        assertSubmitDisabled();
        assertThat(submit()).containsText(label, new ContainsTextOptions().setUseInnerText(true));
    }

    /** Not rendered at all, unlike a disabled submit. */
    public void assertAbsent() {
        assertThat(page.getByTestId("actions-footer")).hasCount(0);
        assertThat(page.getByTestId("submit-prediction")).hasCount(0);
    }

    public void submitAndAwaitPage(String path) {
        submit().click();
        page.waitForURL("**" + path);
    }

    /** Submits, checks the server accepted it, then waits for the reload the page does itself. */
    public void submitAndAwaitReload() {
        page.evaluate("() => { window.beforeSubmit = true; }");
        Response response = page.waitForResponse(
                candidate -> candidate.url().contains("/seasonprediction")
                        && "POST".equals(candidate.request().method()),
                () -> submit().click());
        if (!response.ok()) {
            throw new AssertionError("Submit refused with " + response.status() + ": " + errorText());
        }
        page.waitForFunction("() => !window.beforeSubmit");
        awaitPageReady.run();
    }

    private String errorText() {
        Locator error = page.getByTestId("submit-error");
        assertThat(error).not().isEmpty();
        return error.textContent();
    }

    private Locator submit() {
        return page.getByTestId("submit-prediction").filter(new Locator.FilterOptions().setVisible(true));
    }
}
