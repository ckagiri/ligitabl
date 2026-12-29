package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/**
 * A contest's boards, opened from the button that names the current one. Segments are picked by
 * code: {@code overall}, {@code Q2}, {@code S3}.
 */
@RequiredArgsConstructor
public class SegmentMenu {

    private final Locator contest;

    public SegmentMenu open() {
        contest.getByTestId("segment-button").click();
        return this;
    }

    /** Shows a quarter's sprints, or hides them if they are showing. */
    public void toggle(String quarter) {
        visible("segment-toggle", quarter).click();
    }

    public void assertNotExpandable(String segment) {
        assertThat(visible("segment-toggle", segment)).hasCount(0);
    }

    /** Loads the segment's board and closes the menu. */
    public void pick(String segment) {
        visible("segment-pick", segment).click();
    }

    /** Exactly these, top to bottom, with the sprints of each expanded quarter. */
    public void assertItems(String... labels) {
        assertThat(contest.locator("[data-testid='segment-label']:visible")).hasText(labels);
    }

    /** The button adds the segment's dates when they are known. */
    public void assertCurrent(String label) {
        assertThat(contest.getByTestId("segment-current")).hasText(Pattern.compile("^" + label + "( · .*)?$"));
    }

    /** A one-sprint contest names its sprint as plain text. */
    public void assertNoButton() {
        assertThat(contest.getByTestId("segment-button")).hasCount(0);
    }

    private Locator visible(String testId, String segment) {
        return contest.locator("[data-testid='" + testId + "'][data-segment='" + segment + "']:visible");
    }
}
