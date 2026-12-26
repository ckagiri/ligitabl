package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Page;

import lombok.RequiredArgsConstructor;

/** The "Cooldown active" line under the banners. */
@RequiredArgsConstructor
public class StatusIndicator {

    private final Page page;

    public void assertCooldown(String remaining) {
        assertThat(page.getByTestId("status-cooldown")).containsText(remaining);
    }

    public void assertHidden() {
        assertThat(page.getByTestId("status-cooldown")).isHidden();
    }
}
