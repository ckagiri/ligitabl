package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/** The From or To dropdown of a contest window. Each assertion expects exactly the given sprints, in order. */
@RequiredArgsConstructor
public class SprintPicker {

    private final Locator picker;

    public SprintPicker open() {
        picker.getByTestId("picker-button").click();
        return this;
    }

    public void pick(String sprint) {
        options().filter(new Locator.FilterOptions().setHasText(sprint)).click();
    }

    public void assertOptions(String... sprints) {
        assertThat(options().getByTestId("sprint-name")).hasText(sprints);
    }

    /** Listed under "Past", where they can't be picked. */
    public void assertLocked(String... sprints) {
        assertThat(picker.locator("[data-testid='locked-sprint']:visible").getByTestId("sprint-name"))
                .hasText(sprints);
    }

    private Locator options() {
        return picker.locator("[data-testid='sprint-option']:visible");
    }
}
