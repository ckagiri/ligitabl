package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/** The O, Q and S buttons beside the segment menu: overall, and the current quarter and sprint. */
@RequiredArgsConstructor
public class SegmentShortcuts {

    private final Locator shortcuts;

    public void pick(String key) {
        shortcuts
                .getByRole(
                        AriaRole.BUTTON,
                        new Locator.GetByRoleOptions().setName(key).setExact(true))
                .click();
    }

    public void assertKeys(String... keys) {
        assertThat(shortcuts.getByRole(AriaRole.BUTTON)).hasText(keys);
    }

    public void assertNone() {
        assertThat(shortcuts.getByRole(AriaRole.BUTTON)).hasCount(0);
    }
}
