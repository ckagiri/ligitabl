package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.ligitabl.app.ui.pages.components.LeaderboardTable;
import com.ligitabl.app.ui.pages.components.RenewModal;
import com.ligitabl.app.ui.pages.components.SegmentMenu;
import com.ligitabl.app.ui.pages.components.SegmentShortcuts;
import com.ligitabl.model.domain.contest.Contest;
import com.microsoft.playwright.Page;

/** {@code /contests/{id}}, for a member. The owner also gets the renew button. */
public class ContestPage extends BasePage {

    ContestPage(Page page) {
        super(page, "[data-testid='contest']");
    }

    /** A new visit, with no board asked for. */
    public ContestPage open(Contest contest) {
        goTo("/contests/" + contest.getId());
        return this;
    }

    public SegmentMenu menu() {
        return new SegmentMenu(page.getByTestId("contest"));
    }

    public SegmentShortcuts shortcuts() {
        return new SegmentShortcuts(page.getByTestId("segment-shortcuts"));
    }

    public RenewModal openRenewModal() {
        page.getByTestId("renew-button").click();
        return new RenewModal(page.getByTestId("renew-modal"), this::awaitRenewedContest);
    }

    public void assertContest(String name, String window) {
        assertThat(page.getByTestId("contest-name")).hasText(name);
        assertThat(page.getByTestId("contest-window")).hasText(window);
    }

    /** The button, the board's heading and its players all belong to this segment. */
    public void assertShowing(String segment, LeaderboardTable.Row... rows) {
        menu().assertCurrent(segment);
        assertThat(page.getByTestId("segment-name")).hasText(segment);
        new LeaderboardTable(page.locator("#leaderboard-content")).assertRows(rows);
    }

    /** The old and new contests share this page object's root, so only the URL tells them apart. */
    private void awaitRenewedContest() {
        page.waitForURL(Pattern.compile("/contests/[^/]+\\?renewed=true$"));
        awaitAlpine();
    }
}
