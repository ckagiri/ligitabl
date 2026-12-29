package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/**
 * The leaderboard's tabs and the row of chips under the open one. The page marks the open tab and
 * the selected and next chips by style alone, so those are found by class. Each chip assertion
 * expects exactly the given codes, in order.
 */
@RequiredArgsConstructor
public class PhasePicker {

    private final Locator leaderboard;

    /** Opens the tab, which loads its current quarter or sprint. */
    public void open(PhaseGroup group) {
        leaderboard.getByTestId(group.testId()).click();
    }

    public void pick(String code) {
        leaderboard
                .locator("[data-testid='phase-chip'][data-phase='" + code + "']")
                .click();
    }

    public void assertOpen(PhaseGroup group) {
        Locator open = leaderboard.locator("[data-testid^='group-'].bg-indigo-50");
        assertThat(open).hasCount(1);
        assertThat(open).hasAttribute("data-testid", group.testId());
    }

    public void assertChips(String... codes) {
        assertCodes("", codes);
    }

    public void assertNoChips() {
        assertCodes("");
    }

    public void assertSelected(String code) {
        assertCodes(".bg-indigo-600", code);
    }

    public void assertNext(String code) {
        assertCodes(".border-dashed", code);
    }

    public void assertDisabled(String... codes) {
        assertCodes(":disabled", codes);
    }

    private void assertCodes(String state, String... codes) {
        Locator chips = leaderboard.locator("[data-testid='phase-chip']" + state + ":visible");
        assertThat(chips.getByTestId("phase-code")).hasText(codes);
    }
}
