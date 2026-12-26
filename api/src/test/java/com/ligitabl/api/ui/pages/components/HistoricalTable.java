package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/** The static table for a round that is over. */
@RequiredArgsConstructor
public class HistoricalTable {

    private final Locator table;

    public void assertOrder(String... expected) {
        assertThat(table.getByTestId("team-code")).hasText(expected);
    }

    public void assertScored() {
        assertThat(hitColumn()).hasCount(1);
    }

    public void assertNotScored() {
        assertThat(table).isVisible();
        assertThat(hitColumn()).hasCount(0);
    }

    private Locator hitColumn() {
        return table.locator("th").filter(new Locator.FilterOptions().setHasText("Hit"));
    }
}
