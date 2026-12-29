package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.stream.Stream;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.options.AriaRole;

import lombok.RequiredArgsConstructor;

/**
 * The leaderboard's tabs and the row of chips under the open one. The page marks the open tab and
 * the selected and next chips by style alone, so those are found by class. Each chip assertion
 * expects exactly the given codes, in order.
 */
@RequiredArgsConstructor
public class PhasePicker {

    private final Locator leaderboard;

    /** Opens the tab, which loads its current half, quarter or sprint. */
    public void open(PhaseGroup group) {
        leaderboard.getByTestId(group.testId()).click();
    }

    public void pick(String code) {
        leaderboard
                .locator("[data-testid='phase-chip'][data-phase='" + code + "']")
                .click();
    }

    /** Exactly these tabs, in order. */
    public void assertGroups(PhaseGroup... groups) {
        String[] testIds = Stream.of(groups).map(PhaseGroup::testId).toArray(String[]::new);
        Locator tabs = tabRow().getByRole(AriaRole.BUTTON);
        assertThat(tabs).hasCount(testIds.length);
        for (int i = 0; i < testIds.length; i++) {
            assertThat(tabs.nth(i)).hasAttribute("data-testid", testIds[i]);
        }
    }

    /** Nothing runs past the end of the row or wraps onto a second line. */
    public void assertGroupsOnOneLine() {
        assertThat(tabRow()).isVisible();
        assertEquals(0, tabRow().evaluate("row => row.scrollWidth - row.clientWidth"), "pixels past the row's end");
        assertEquals(
                0, tabRow().evaluate("row => row.clientHeight - row.firstElementChild.offsetHeight"), "extra lines");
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

    private Locator tabRow() {
        return leaderboard.getByTestId("phase-groups");
    }

    private void assertCodes(String state, String... codes) {
        Locator chips = leaderboard.locator("[data-testid='phase-chip']" + state + ":visible");
        assertThat(chips.getByTestId("phase-code")).hasText(codes);
    }
}
