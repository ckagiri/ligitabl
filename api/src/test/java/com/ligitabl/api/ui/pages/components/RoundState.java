package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/** The round's state beside the gameweek in the header. */
@RequiredArgsConstructor
public class RoundState {

    private final Locator indicator;

    public void assertShows(String label) {
        assertThat(indicator).containsText(label);
    }

    public void assertShown() {
        assertThat(indicator).isVisible();
    }

    public void assertHidden() {
        assertThat(indicator).hasCount(0);
    }
}
