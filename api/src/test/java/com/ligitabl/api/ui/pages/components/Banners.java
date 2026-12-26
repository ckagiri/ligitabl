package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.assertions.LocatorAssertions.ContainsTextOptions;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class Banners {

    private final Page page;

    /** Exactly these and no others, so a new banner fails the test. */
    public void assertShowing(BannerKey... expected) {
        for (BannerKey key : expected) {
            assertThat(banner(key)).isVisible();
        }
        assertThat(page.locator("[data-testid^='banner-']").filter(new Locator.FilterOptions().setVisible(true)))
                .hasCount(expected.length);
    }

    public void assertVariant(BannerKey key, String variant) {
        assertThat(banner(key)).hasAttribute("data-variant", variant);
    }

    /** Visible text only: banners hold their alternative wordings hidden in the markup. */
    public void assertText(BannerKey key, String text) {
        assertThat(banner(key)).isVisible();
        assertThat(banner(key)).containsText(text, new ContainsTextOptions().setUseInnerText(true));
    }

    private Locator banner(BannerKey key) {
        return page.getByTestId(key.testId());
    }
}
