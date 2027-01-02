package com.ligitabl.app.ui.pages;

import com.ligitabl.model.domain.identity.User;
import com.microsoft.playwright.Page;

/** The app as one visitor's browser sees it: the entry point to every page object. */
public class App {

    private final Page page;
    private final Session session;

    public App(Page page) {
        this.page = page;
        this.session = new Session(page.context().request());
    }

    public App loginAs(User user) {
        session.loginAs(user);
        return this;
    }

    /** Follows the real link, so the page it lands on gets to clear the browser's storage. */
    public App logOut() {
        page.navigate("/auth/logout");
        return this;
    }

    /** Signed out without visiting the logout page, so the browser's storage is left as it was. */
    public App expireSession() {
        page.context().clearCookies();
        return this;
    }

    /** A narrow phone. Call it before opening a page. */
    public App onPhone() {
        page.setViewportSize(360, 740);
        return this;
    }

    public Session session() {
        return session;
    }

    public MyTablePage myTable() {
        return new MyTablePage(page);
    }

    public MySeasonPage mySeason() {
        return new MySeasonPage(page);
    }

    public MatchesPage matches() {
        return new MatchesPage(page);
    }

    public GuestTablePage guestTable() {
        return new GuestTablePage(page);
    }

    public LeaderboardPage leaderboard() {
        return new LeaderboardPage(page);
    }

    public CreateContestPage createContest() {
        return new CreateContestPage(page);
    }

    public ContestPage contest() {
        return new ContestPage(page);
    }
}
