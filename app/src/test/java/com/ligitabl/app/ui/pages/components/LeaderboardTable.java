package com.ligitabl.app.ui.pages.components;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.Collections;
import java.util.stream.Stream;

import com.microsoft.playwright.Locator;

import lombok.RequiredArgsConstructor;

/** The ranked players of the board that is showing, on the leaderboard or a contest page. */
@RequiredArgsConstructor
public class LeaderboardTable {

    public record Row(String player, String points) {}

    private final Locator content;

    public static Row row(String player, int points) {
        return new Row(player, String.valueOf(points));
    }

    /** Exactly these players, best first. */
    public void assertRows(Row... expected) {
        assertThat(content.getByTestId("player-name"))
                .hasText(Stream.of(expected).map(Row::player).toArray(String[]::new));
        assertThat(content.getByTestId("player-points"))
                .hasText(Stream.of(expected).map(Row::points).toArray(String[]::new));
        assertLoaded();
    }

    /** The date and time each player last swapped, best-ranked player first. */
    public void assertLastSwaps(String... expected) {
        assertThat(content.locator("tbody").getByTestId("stacked-time")).hasText(expected);
    }

    /** Players are listed, but no round of this phase has been scored for any of them. */
    public void assertNobodyScored(int players) {
        assertThat(content.getByTestId("player-points"))
                .hasText(Collections.nCopies(players, "—").toArray(String[]::new));
        assertLoaded();
    }

    /** The page hides the table until the next one has loaded. */
    private void assertLoaded() {
        assertThat(content).isVisible();
    }
}
