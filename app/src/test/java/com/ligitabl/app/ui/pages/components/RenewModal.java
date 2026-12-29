package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/** The dialog that renews a contest into the sprint after it ends. */
@RequiredArgsConstructor
public class RenewModal {

    private final Locator modal;
    private final Runnable awaitRenewedContest;

    /** Exactly these sprints to end on, in order. */
    public void assertEnds(String... sprints) {
        assertThat(end().locator("option"))
                .hasText(Stream.of(sprints)
                        .map(sprint -> Pattern.compile("^" + sprint + " • "))
                        .toArray(Pattern[]::new));
    }

    public void assertSelectedEnd(String sprint) {
        assertThat(end().locator("option:checked")).containsText(sprint);
    }

    /** Submits and waits for the new contest's page. */
    public void confirm() {
        modal.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName("Confirm"))
                .click();
        awaitRenewedContest.run();
    }

    private Locator end() {
        return modal.getByRole(AriaRole.COMBOBOX);
    }
}
