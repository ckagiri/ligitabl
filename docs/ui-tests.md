# Browser Tests

Playwright tests that drive `/my-table`, `/my-table/season`, `/leaderboard`, `/rounds/{round}/matches`, `/contests/create` and `/contests/{id}` in Chromium against the running app and a real Postgres. They pin what the page does today, so a change to its rules shows up as an edit to a test.

## Running them

| Command | What it does |
|---|---|
| `make ui-install` | Installs the Chromium build that matches `playwright.version`. Run it once, and again after a version bump. Playwright may delete browser builds that no installed Playwright uses any more. |
| `make test-ui` | Runs every `*UiIT`, headless. |
| `UI_HEADED=1 make test-ui` | The same, in a visible browser and slowed down. |
| `make ui-bundle-check` | Rebuilds the JS and CSS and fails if the committed bundle was out of date. The app serves the committed bundle, so the tests do too. |

The tests carry the `ui` tag, which every other test command excludes. They need Docker for Testcontainers.

A failed test leaves `<method>.png` and `<method>.zip` in `app/target/playwright/<Class>/`. Open the zip with `npx playwright show-trace <file>`.

## In CI

`.github/workflows/deploy.yml` runs them on every PR and push, in the "Browser Tests" job, after "Run Tests" passes. "Check JS & CSS Bundle" does what `make ui-bundle-check` does. Neither is a required check and the deploy doesn't wait for them, so look at them before merging. A PR that changes only Markdown files skips all three.

A failed test gets one rerun. The `ui-test-results` artifact on the run holds the screenshots, traces and Surefire reports. A trace in there after a green run means a test was flaky.

## Layout

Everything is in `app/src/test/java/com/ligitabl/app/ui/`.

- `support/`: the `@UiTest` annotation, the browser lifecycle and the movable clock.
- `testdata/`: builders that write test data through the app's own repos.
- `pages/`: page objects, with the parts of a page in `components/`.
- `mytable/`, `leaderboard/`, `matches/`, `contests/`: the tests, one package per area.

## Writing a test

Extend `AbstractUiIT`. Each test starts with an empty database, the clock at mid-season and a fresh browser.

```java
Season season = a.season().withCurrentRound(a.round().setPosition(5).locked()).build();
User player = a.player().build();
a.prediction().with(player).with(season).withLastSwapAgo(Duration.ofDays(3)).build();

MyTablePage myTable = app.loginAs(player).myTable().open();

myTable.banners().assertShowing(LOCKED);
```

- `setXxx` sets one field and always wins. `withXxx` records an intent, and `build()` derives the fields it implies.
- `a.roundResult()` scores a round from the player's table. `setTotalScore` sets the points instead, for a test that needs a particular leader.
- `a.contest()` makes a private contest. `withWindow("S1", "S4")` takes sprint codes, and `withMember(player, 15)` sets the round they joined.
- `clock.advance(...)` moves the app's time. A round locks at its first kickoff, so keep the open round's kickoffs later than the time you move to (`withFirstKickOffIn`).
- `seasonProgress.advanceToNextRound(season)` moves on a season that already exists. `the.savedOrderFor(...)` reads back what was saved.

A new page object passes `BasePage` a selector for its page's own content, which is what it waits on for Alpine to start.

## Rules

- **Locators live only in page objects.** A markup change is then one edit, and tests read as user actions. Prefer `data-testid`, then role or label, then id. Never use position: reordering is what this page does.
- **One page object per route.** The parts that vary between states of a route are components. A class covering several pages offers calls for elements its page never renders, and the test only finds out from a timeout.
- **Modals are components scoped to their root, not pages.** Otherwise they inherit the navbar, and their locators can match outside the dialog.
- **No sleeps.** They are either too short or too long, and don't say what they wait for. `assertThat(locator)` retries by itself. Where a real wait is needed, the page object waits for that event.
- **Only Surefire retries** (`-Dui.reruns=1`, off by default), and it reports the test as a flake. A retry inside a page object would hide a real timing bug.
- **Log in over HTTP.** `loginAs` posts to the real login, so a test gets everything a login triggers without clicking through the form. Never inject a session. Use the form only where the form is the subject.
- **Every UI class uses `@UiTest` unchanged, with no `@MockBean`.** The suite then shares one Spring context.
- **Pin oddities, don't fix them here.** A test that pins surprising behaviour says so in one line: "Pins current code: …". Changing the behaviour is a separate decision.
