package com.ligitabl.app.ui.pages;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.ligitabl.app.ui.pages.components.SprintPicker;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

/** {@code /contests/create}, for a player who has a table. */
public class CreateContestPage extends BasePage {

    CreateContestPage(Page page) {
        super(page, "[data-testid='create-contest']");
    }

    public CreateContestPage open() {
        goTo("/contests/create");
        return this;
    }

    public void enterName(String name) {
        page.getByLabel("Contest name").fill(name);
    }

    public SprintPicker from() {
        return new SprintPicker(page.getByTestId("from-picker"));
    }

    public SprintPicker to() {
        return new SprintPicker(page.getByTestId("to-picker"));
    }

    /** Submits the form and waits for the new contest's page. */
    public ContestPage create() {
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Create Contest"))
                .click();
        ContestPage contest = new ContestPage(page);
        contest.awaitAlpine();
        return contest;
    }

    /** Exactly these lines, without the dates and gameweeks that follow each sprint. */
    public void assertStructure(String... lines) {
        String expected = Stream.of(lines).map(line -> line + "(  •.*)?").collect(Collectors.joining("\n"));
        assertThat(page.locator("[data-testid='contest-structure']:visible"))
                .hasText(Pattern.compile("^" + expected + "$"));
    }
}
