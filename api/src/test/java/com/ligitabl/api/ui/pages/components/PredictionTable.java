package com.ligitabl.api.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/** The interactive table. */
@RequiredArgsConstructor
public class PredictionTable {

    private final Locator table;

    /** Taps one team, then the other, and checks that they traded places. */
    public PredictionTable swap(String teamA, String teamB) {
        assertThat(codes()).not().hasCount(0);
        List<String> expected = new ArrayList<>(codes().allTextContents());
        Collections.swap(expected, expected.indexOf(teamA), expected.indexOf(teamB));
        tap(teamA);
        tap(teamB);
        assertOrder(expected);
        return this;
    }

    /** Swaps a team with each of the {@code places} below it: that many net swaps. */
    public PredictionTable moveDown(String team, int places) {
        for (int i = 0; i < places; i++) {
            List<String> order = codes().allTextContents();
            swap(team, order.get(order.indexOf(team) + 1));
        }
        return this;
    }

    /** Taps two teams and checks that neither moved. */
    public void assertIgnoresSwap(String teamA, String teamB) {
        assertThat(codes()).not().hasCount(0);
        List<String> before = codes().allTextContents();
        tap(teamA);
        tap(teamB);
        assertOrder(before);
    }

    public void assertOrder(String... expected) {
        assertOrder(List.of(expected));
    }

    public void assertOrder(List<String> expected) {
        assertThat(codes()).hasText(expected.toArray(String[]::new));
    }

    private void tap(String team) {
        table.locator("[data-team-code='" + team + "']")
                .getByTestId("team-code")
                .click();
    }

    private Locator codes() {
        return table.getByTestId("team-code");
    }
}
