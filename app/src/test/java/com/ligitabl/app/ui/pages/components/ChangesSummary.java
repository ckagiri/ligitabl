package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/** The "Changes Made" card, shown once a team has moved. */
@RequiredArgsConstructor
public class ChangesSummary {

    private final Page page;

    public void resetAll() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("reset all"))
                .click();
    }

    public void assertNoLimit() {
        assertThat(page.getByText("No limit", new Page.GetByTextOptions().setExact(true))
                        .filter(new Locator.FilterOptions().setVisible(true)))
                .hasCount(1);
        assertThat(warning()).isHidden();
    }

    public void assertWithinLimit(int limit) {
        assertThat(limitLabel(limit)).hasCount(1);
        assertThat(warning()).isHidden();
    }

    public void assertOverLimit(int limit, String warning) {
        assertThat(limitLabel(limit)).hasCount(1);
        // A hidden element still reports its text, so check that it shows first.
        assertThat(warning()).isVisible();
        assertThat(warning()).containsText(warning, new ContainsTextOptions().setUseInnerText(true));
    }

    private Locator limitLabel(int limit) {
        return page.getByText("Limit: " + limit, new Page.GetByTextOptions().setExact(true))
                .filter(new Locator.FilterOptions().setVisible(true));
    }

    private Locator warning() {
        return page.getByTestId("limit-warning");
    }
}
