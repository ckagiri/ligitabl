package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions;
import com.microsoft.playwright.options.AriaRole;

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

    /** Submits, checks the server accepted it, then waits for the reload the page does itself. */
    public void submitAndAwaitReload() {
        awaitSaved(() -> submit().click());
    }

    /** Saves the one-time setup, which asks first. */
    public void saveSetupAndAwaitReload() {
        awaitSaved(this::saveSetup);
    }

    /** For a player on the way to another page, which the page opens instead of reloading. */
    public void saveSetupAndAwaitPage(String path) {
        saveSetup();
        page.waitForURL("**" + path);
    }

    private void saveSetup() {
        submit().click();
        assertThat(confirmation()).isVisible();
        confirmation()
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Save Setup"))
                .click();
    }

    /** Saves the setup, expecting the server to refuse it and the page to say why, undismissibly. */
    public void saveSetupExpectingRefusal(String reason) {
        saveSetup();
        assertThat(error()).containsText(reason);
        assertThat(page.getByTestId("actions-footer")
                        .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Dismiss")))
                .hasCount(0);
    }

    /** Leaves the second save unanswered, so only starting it can have cleared the reason. */
    public void assertSavingAgainClearsTheReason() {
        page.route("**/seasonprediction", route -> {});
        saveSetup();
        assertThat(error()).isHidden();
    }

    /** Presses submit, then backs out of saving the setup. */
    public void backOutOfSavingSetup() {
        submit().click();
        confirmation()
                .getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Keep Editing"))
                .click();
        assertThat(confirmation()).isHidden();
    }

    private Locator confirmation() {
        return page.getByTestId("confirm-setup");
    }

    private void awaitSaved(Runnable save) {
        page.evaluate("() => { window.beforeSubmit = true; }");
        Response response = page.waitForResponse(
                candidate -> candidate.url().contains("/seasonprediction")
                        && "POST".equals(candidate.request().method()),
                save);
        if (!response.ok()) {
            throw new AssertionError("Submit refused with " + response.status() + ": " + errorText());
        }
        page.waitForFunction("() => !window.beforeSubmit");
        awaitPageReady.run();
    }

    private String errorText() {
        assertThat(error()).not().isEmpty();
        return error().textContent();
    }

    private Locator error() {
        return page.getByTestId("submit-error");
    }

    private Locator submit() {
        return page.getByTestId("submit-prediction").filter(new Locator.FilterOptions().setVisible(true));
    }
}
