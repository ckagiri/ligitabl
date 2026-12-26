package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/** Previous, next, the round dropdown and "Jump to Current". Each move waits for the new round's page. */
@RequiredArgsConstructor
public class RoundNav {

    private final Page page;
    private final Runnable awaitPageReady;

    public void assertRounds(String... labels) {
        assertThat(dropdown().locator("option")).hasText(labels);
    }

    public void assertPreviousDisabled() {
        assertThat(button("Previous")).isDisabled();
    }

    public void assertNextDisabled() {
        assertThat(button("Next")).isDisabled();
    }

    public void assertNoJumpToCurrent() {
        assertThat(button("Jump to Current")).hasCount(0);
    }

    public void previousTo(int round) {
        button("Previous").click();
        awaitRound(round);
    }

    public void nextTo(int round) {
        button("Next").click();
        awaitRound(round);
    }

    public void select(int round) {
        dropdown().selectOption(String.valueOf(round));
        awaitRound(round);
    }

    public void jumpToCurrent(int round) {
        button("Jump to Current").click();
        awaitRound(round);
    }

    private void awaitRound(int round) {
        assertThat(page.getByTestId("viewing-round")).hasText(String.valueOf(round));
        // htmx shows the new page before it wires up the buttons; a click in between is lost.
        assertThat(page.locator("#prediction-page.htmx-settling")).hasCount(0);
        awaitPageReady.run();
    }

    private Locator dropdown() {
        return nav().getByRole(AriaRole.COMBOBOX);
    }

    private Locator button(String name) {
        return nav().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name));
    }

    private Locator nav() {
        return page.getByTestId("round-nav");
    }
}
