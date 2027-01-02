package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** {@code /my-table/season} for a logged-in player. */
public class MySeasonPage extends BasePage {

    MySeasonPage(Page page) {
        super(page, "#my-season-page");
    }

    public MySeasonPage open() {
        goTo("/my-table/season");
        return this;
    }

    public MySeasonPage openFromMyTable() {
        page.getByTestId("my-season-link").click();
        awaitAlpine();
        return this;
    }

    public MySeasonPage openFromMoreMenu() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("More"))
                .click();
        page.getByRole(AriaRole.NAVIGATION)
                .getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName("My Season"))
                .click();
        awaitAlpine();
        return this;
    }

    public MySeasonPage hoverGameweek(int round) {
        point(round).hover(new Locator.HoverOptions().setForce(true));
        return this;
    }

    public MySeasonPage selectGameweek(int round) {
        point(round).click(new Locator.ClickOptions().setForce(true));
        return this;
    }

    public MySeasonPage stepBack() {
        page.getByTestId("points-plot").press("ArrowLeft");
        return this;
    }

    public MySeasonPage showAllTeams(int teams) {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Show all " + teams))
                .click();
        return this;
    }

    /** @param name a sprint code, or "Season" */
    public MySeasonPage show(String name) {
        Locator chip = picker().getByRole(AriaRole.LINK).filter(new Locator.FilterOptions().setHasText(name));
        page.waitForNavigation(chip::click);
        awaitAlpine();
        return this;
    }

    public MySeasonPage from(int round) {
        return pick("From", round);
    }

    public MySeasonPage to(int round) {
        return pick("to", round);
    }

    public MySeasonPage goBack() {
        page.goBack();
        awaitAlpine();
        return this;
    }

    public void assertNoRangePicker() {
        assertThat(picker()).hasCount(0);
    }

    public void assertRange(int from, int to) {
        assertThat(rangeBox("From")).hasValue(String.valueOf(from));
        assertThat(rangeBox("to")).hasValue(String.valueOf(to));
    }

    public void assertRangeChoices(String[] from, String[] to) {
        assertThat(rangeBox("From").locator("option")).hasText(from);
        assertThat(rangeBox("to").locator("option")).hasText(to);
    }

    /** @param name null when the range is no single sprint, nor the season */
    public void assertLit(String name) {
        Locator lit = picker().locator("[aria-current]");
        if (name == null) {
            assertThat(lit).hasCount(0);
        } else {
            assertThat(lit).containsText(name);
        }
    }

    /** The sprints tinted as part of a longer range. */
    public void assertPartOfRange(String... sprints) {
        assertThat(picker().locator("[data-shown=part]")).containsText(sprints);
        assertThat(picker().locator("[data-shown=part]")).hasCount(sprints.length);
    }

    /** In every chart: the points line and each section of small bars. */
    public void assertGameweeksDrawn(int count) {
        assertThat(page.getByTestId("point")).hasCount(count);
        for (String list : new String[] {"bands", "costliest-teams", "best-known-teams"}) {
            assertThat(rows(list).first().getByTestId("bars").locator("> span")).hasCount(count);
        }
    }

    /** @param averages in the key, such as "S2 142.0", each with a line */
    public void assertAveragePoints(String... averages) {
        assertThat(page.getByTestId("average-points")).hasText("average " + String.join(" ", averages));
        assertThat(page.getByTestId("average-line")).hasCount(averages.length);
    }

    public void assertOpen() {
        assertThat(page).hasURL(Pattern.compile("/my-table/season$"));
        assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName("My Season")))
                .isVisible();
    }

    public void assertNothingScored() {
        assertThat(page.getByTestId("my-season-empty")).isVisible();
        assertThat(page.getByTestId("points-plot")).hasCount(0);
    }

    public void assertSelected(String gameweek, String points) {
        assertThat(page.getByTestId("selected-gameweek")).containsText(gameweek);
        assertThat(page.getByTestId("selected-gameweek")).containsText(points + " pts");
    }

    public void assertSelectedGrade(String grade) {
        assertThat(page.getByTestId("selected-gameweek")).containsText(grade);
    }

    public MySeasonPage seeTheNumbers() {
        page.getByText("See the numbers").click();
        assertThat(page.getByTestId("numbers")).isVisible();
        return this;
    }

    public void assertNumbers(String... headings) {
        assertThat(page.getByTestId("numbers").locator("th")).hasText(headings);
    }

    /** @param row counts from 1, the oldest gameweek */
    public void assertNumbersRow(int row, String... cells) {
        assertThat(page.getByTestId("numbers").locator("tbody tr").nth(row - 1).locator("td"))
                .hasText(cells);
    }

    public void assertPointLabel(String label) {
        assertThat(page.getByTestId("point-label")).hasText(label);
        assertThat(page.getByTestId("point-label")).isVisible();
    }

    public void assertAverageColumns(String... labels) {
        assertThat(page.getByTestId("bands").getByTestId("average-columns").locator("span"))
                .hasText(labels);
    }

    public void assertCostliestTeams(int count) {
        assertThat(rows("costliest-teams")).hasCount(count);
    }

    public void assertBestKnownTeams(int count) {
        assertThat(rows("best-known-teams")).hasCount(count);
    }

    public void assertRow(String list, String name, String... parts) {
        for (String part : parts) {
            assertThat(row(list, name)).containsText(part);
        }
    }

    /** Tailwind only builds the classes it finds in templates and scripts, so a colour can go missing. */
    public void assertEveryBandColoured() {
        Object colours = page.evaluate("() => new Set([...document.querySelectorAll("
                + "'[data-testid=bands] [data-testid=bars] > span:first-child > span')]"
                + ".map(bar => getComputedStyle(bar).backgroundColor)"
                + ".filter(colour => colour !== 'rgba(0, 0, 0, 0)')).size");
        if (((Number) colours).intValue() != 4) {
            throw new AssertionError("Expected four band colours, found " + colours);
        }
    }

    /** What the hovered bar says; {@code bar} counts from 1, the oldest. */
    public void assertBarLabel(String list, String name, int bar, String label) {
        row(list, name)
                .getByTestId("bars")
                .locator("> span")
                .nth(bar - 1)
                .hover(new Locator.HoverOptions().setForce(true));
        assertThat(row(list, name).getByTestId("bar-label")).hasText(label);
        assertThat(row(list, name).getByTestId("bar-label")).isVisible();
    }

    public void assertAllTeams(int count) {
        assertThat(page.getByTestId("all-teams")).isVisible();
        assertThat(rows("all-teams")).hasCount(count);
        assertThat(page.getByTestId("costliest-teams")).isHidden();
    }

    public void assertNoSidewaysScroll() {
        Object overflow =
                page.evaluate("() => document.documentElement.scrollWidth - document.documentElement.clientWidth");
        if (((Number) overflow).intValue() > 0) {
            throw new AssertionError("The page scrolls sideways by " + overflow + "px");
        }
    }

    private MySeasonPage pick(String box, int round) {
        page.waitForNavigation(() -> rangeBox(box).selectOption(String.valueOf(round)));
        awaitAlpine();
        return this;
    }

    private Locator picker() {
        return page.getByTestId("range-picker");
    }

    private Locator rangeBox(String label) {
        return picker().getByLabel(label, new Locator.GetByLabelOptions().setExact(true));
    }

    private Locator row(String list, String name) {
        return rows(list)
                .filter(new Locator.FilterOptions()
                        .setHas(page.getByTestId("trend-name").filter(new Locator.FilterOptions().setHasText(name))));
    }

    private Locator point(int round) {
        return page.locator("[data-testid=point][data-round='" + round + "']");
    }

    private Locator rows(String list) {
        return page.getByTestId(list).getByTestId("trend-row");
    }
}
