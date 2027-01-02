# Tasks 86–93 and 512–516

2026-08-14 to 2026-12-30. Previous: [Tasks 65–85](tasks-65-85.md). Index: [README](README.md).

Tasks 86–88 finished off the prediction page. Task 89 followed an outage that nobody noticed for five
days, and made every monitored job prove that it ran. Tasks 512–516 wrote the architecture down and
turned its rules into build checks. Task 91 pinned the prediction page in browser tests before the
rules for swapping and joining changed.

Tasks 92 and 93 added ways to split a season into boards: halves on the main leaderboard, and longer
private contests that start partway through a quarter. They were built on one shared branch and shipped
together (#328), after pinning the pages in browser tests so that the feature showed up as a small edit to
them. Task 90 gave joining and swapping one set of rules for the whole season. It had its own shared
branch, because its parts only made sense to players together.

Entries are in the order the work was done.

## Task 86: Keep the what-if swaps you didn't submit

2026-08-20 to 2026-09-02 · #228, #246, #257

Submitting a real swap used to wipe the whole what-if plan. Now only the submitted swaps leave the
plan, and the rest are replayed onto the new table.

What-if swaps are stored with absolute positions, so removing one makes every later entry wrong. Only
the pair of team codes stays valid. `_consumeSwapPairs` removes matching pairs in either order, one for
one, and `_replaySwaps` works out the positions again. A fixture change still clears the plan.

The match is against the swaps the user tapped. The smallest equivalent set reaches the same table
through pairs the user never made, so once a team moved twice, submitted swaps would look unsubmitted.

The sandbox list shows the swaps as tapped, rebased onto the current table. It showed the net swaps for
a week (#246) until #257 changed it back. Swaps that share a team can't be reordered, so a net set
listed in tap order leads to a different table.

The plan had my-table record the submission and the what-if page apply it later. What shipped does both
on my-table, in `reconcileWhatIfSwaps`, because `this.teams` is already the new real table there. The
what-if page only reads `submitOutcome`, once, to explain what happened.

## Task 87: Team view and swap view on the Changes Made card

2026-08-20 to 2026-08-26 · #228, #243

The Teams and Swaps counts became buttons that switch the list below them. Teams is the default.

The plan was to replay the tap history. Instead, `getSwapEntries()` returns the smallest set of swaps
that gives the current table, so the list, the Swaps count and the request sent for a joining or
opening batch always agree. The cost is that the rows may differ from the taps the user made.

## Task 88: Tap lag and white flash on slow phones

2026-08-27 · #248, #249

Each tap rewrote all 20 positions, and each row searched the list for its team. A swap now writes only
the two positions that changed, and lookups go through cached maps from team code to position. A cache
is valid while both the array identity and `_positionEpoch` match, so code that reorders the array in
place has to bump the epoch. Saving to `localStorage` is delayed until after the tap, and flushed on
submit and on `pagehide`.

The white flash between pages had several causes:

- The background is now set inline on `<html>`, with `color-scheme: light`.
- Production caches templates, and caches assets for 60 seconds. The time is short because bundle
  filenames aren't hashed, so a long cache would serve old JavaScript after a deploy.
- htmx and Alpine are self-hosted and pinned.
- Opening What-If sets the URL to `/my-table/what-if`, and an `htmx:historyRestore` handler starts
  Alpine again after back or forward. Without it the restored page doesn't respond.

The plan had loading skeletons on three areas of the What-If page. One was built.

## Task 89: Match sync stopped and nothing noticed

2026-09-06 (incident), 2026-09-11 (found), 2026-09-12 (fixed) · #261, #263

Match sync stopped for five days. `MatchSyncScheduler` schedules its own next run, and one run returned
without scheduling another. Only a restart could recover it.

This is how the chain broke when all matches had finished and the next run was due at once:

```mermaid
sequenceDiagram
    participant A as Run A
    participant S as Task scheduler
    participant B as Run B
    A->>A: running = true
    A->>A: Sync finds all matches complete
    A->>S: Schedule next run, delay 0
    S->>B: Start on another thread
    B->>B: running is true, so return
    Note over B: Schedules nothing
    A->>A: running = false
    Note over A,B: No run is queued
```

A run that finds another in progress now reschedules itself, and no delay is shorter than 30 seconds.
The running flag became an `AtomicBoolean`. The circuit-breaker check moved inside the guarded section
because it could break the chain in the same way.

Three additions make a stopped job visible:

- `JobHeartbeat`: a job registers how long it may go quiet, and pings on success. The alert waits for
  1.5 times that period or the period plus five minutes, whichever is longer.
- `JobWatchdog`: checks every five minutes and alerts by Slack and email, at most every six hours per
  job. It is deliberately not a `HealthIndicator`, because the container health check would then restart
  a working site when a job stalled.
- `ScheduledJobRegistryTest` fails the build until each `@Scheduled` method is monitored or exempt with
  a reason. `ManualSchedulingAuditTest` limits self-scheduling to two known classes.

Four plausible theories about the cause were wrong. Reading one unfiltered hour of logs settled it. The
full account and the rules that came from it are in [Background jobs](../background-jobs.md).

The same work fixed deleting a user from the admin page, which failed on a foreign key.
`DeleteUserUseCase` now also deletes email verification tokens and final-table predictions. The order
is written out in code, because `ON DELETE CASCADE` could quietly delete more than intended.

## Task 512: Ports, and business rules out of the adapters

2026-10-25 to 2026-10-29 · #267–#293

The task began as two ports and a rename, and grew into moving the business rules out of the
controllers, jobs and other adapters. The rename became
[Task 514](#task-514-rename-the-api-module-to-app). The resulting rules are in
[Architecture](../architecture.md).

- Use cases reach Slack through the `AdminAlerts` port, and football-data.org through `MatchFeed`, which
  returns `FeedMatch` with the project's own `MatchStatus` (#273, #274). A `MatchFeedError` is
  `Unavailable` when it is temporary and `Rejected` when a person has to act.
- The importer's `FootballDataGateway` was deleted. It sat between two adapters, and a port belongs
  where the core meets the outside world.
- The season rollover rule moved from the scheduler into `AutoActivateSeasonUseCase` (#280).
- `StandingsCalculatorService` became `RoundStandingsCalculator`, and What-If calls the model's
  calculator directly (#281).
- Profile, password, Google link and sign-in each got a use case, and `RecordLoginUseCase` replaced
  four copies (#284, #285).
- The outbox enqueuers and auto-join became use cases (#286, #292).
- JSON endpoints stopped returning raw exception messages in 500 responses. They return a generic
  message and a `requestId` (#287).

Two older faults came up on the way. Setting a password reported success without saving it, because
`UserRepo.update(User)` skipped the hash, so #289 replaced that method with narrow writes. The `*IT`
integration tests had never run in CI, because Surefire's default patterns don't match the name. They
run from #288 on.

## Task 513: Domain rules onto entities, and context packages

2026-10-30 to 2026-10-31 · #294–#298

Four places decided whether a user could swap, and they disagreed. Tests first recorded what each one
answered, then each difference was decided, and then the rules moved to `SeasonPrediction`, whose
`swapEligibility` and `openingSwapEligibility` are now the only source.

| Case | Before | After |
|---|---|---|
| `/swap` on a pre-season row that hasn't been merged | accepted | rejected, merge first |
| Opening window still available | REST said a swap was allowed, and `/swap` refused it | both say to use the opening window first |
| After a free first swap | the page offered an opening swap that both endpoints refused | the opening swap works |
| User who joined while a round was locked | REST checked the wrong round | checks the round the swap applies to |

This is how `swapEligibility` decides on a single swap:

```mermaid
flowchart TD
    A(Is the round open?) -->|No| R1[Refused: round not open]
    A -->|Yes| B(Unmerged pre-season row?)
    B -->|Yes| R2[Refused: merge first]
    B -->|No| C(Swapped before?)
    C -->|No| Y1[Allowed: first swap is free]
    C -->|Yes| D(Opening window unused this round?)
    D -->|Yes| R3[Refused: use the opening window]
    D -->|No| E(24 hours since last swap?)
    E -->|No| R4[Refused: cooldown]
    E -->|Yes| Y2[Allowed]
```

The opening window, a batch of swaps at the start of a round, has its own check. It needs an open round,
a merged row and an unused window, and it ignores the cooldown.

One difference stayed: when only the opening window is open, the page can be edited but REST returns
`can_swap` as false, because REST has no opening-swap endpoint.

The rest of the task changed the model's shape:

- Entities are equal by id, and an unsaved entity equals only itself (#295).
- Named methods such as `Round.markFinalized()` and `Contest.toggleJoining()` replaced setters (#296).
- `domain` was split into the `identity`, `league`, `prediction` and `contest` packages (#297).

Typed ids, domain events raised by entities, splitting `Season`, and splitting the `model` module were
considered and rejected.

## Task 515: Stricter use of Either and UseCaseError

2026-11-03 · #303–#306

Failed writes now roll back. Use cases caught exceptions around writes and returned a `Left`, and a
`Left` returned from a `@Transactional` method commits. A failure in `FinalizeRoundUseCase`, for
example, left the round's submissions saved (#303).

Bugs no longer travel as a `Left`. Only `InvalidValueException` (400) and `RuleViolationException` (409)
from the domain become one, and anything else is a 500 (#303, #304). `UseCaseErrorStatus` became the
only mapping from error to status, which changed some responses:

| Case | Before | After |
|---|---|---|
| Rule broken by current state, such as finalizing twice | 400 | 409 |
| Malformed value on an auth endpoint, or a failed Turnstile check | 422 `VERIFICATION_FAILED` | 400 `VALIDATION_ERROR` |
| Two registrations racing for one email | 500 | 409 |
| REST `/swap` that needs the opening window or a pre-season merge first | 500 | 409 |

Auto-join changed in two ways. Its database failures now leave the use case, so the batch stops at the
user who caused the failure instead of blaming the next one (#305). A failure between its two saves used
to leave a prediction with no entry, and that user could never join. `UserJoinSavepoint` undoes just
that user (#306).

Success alerts wait for the commit, so a rollback can't leave a false "round finalized" message.
Failure alerts still go out at once (#306).

## Task 516: Gaps from the architecture review

2026-12-26 · #308–#312

A round now locks at its first kickoff (#308). Swaps had been accepted after kickoff until the feed
reported that the match had started. `Round.computeStatusAt(matches, now)` treats an open round as
locked once the kickoff of any `SCHEDULED` match has passed. Finalization, sync and the `ROUND_LOCKED`
event still use the feed's status alone. If a match is rescheduled and the feed lags, users are blocked
for a while. That was chosen because a blocked swap can be made later and an unfair one can't be undone.

Recomputing a past round includes everyone who played it (#309). Users who had swapped since were being
left out. They are scored on the table they submitted for that round. This was planned as part of
Task 90 and shipped early.

`MatchFeed` moved to `usecase/shared/matchfeed`, and a build rule stops features from depending on each
other in a cycle (#310).

Bad, missing or repeated team codes return 400 when swapping and when joining (#311, #312).

Optimistic locking on `SeasonPrediction` was rejected. Two simultaneous swaps by one user can lose one
of them, but can't give the user an extra swap.

## Task 91: Browser tests for My Table

2026-12-26 · #313–#315

73 Playwright tests pin what `/my-table` does, so that each change to the swap and join rules shows up
as a test edit. They run in CI on every pull request and push, and don't block a merge or a deploy. Each
spec was seen to fail against a deliberately broken copy of the app. The rules for writing them are in
[Browser tests](../ui-tests.md).

About half of the [prediction page doc](../prediction-page-ui.md) was wrong and was corrected from the
tests. The main correction: during a cooldown or a locked round, a joined player can still rearrange the
table, and only submitting is blocked.

The tests also pin some odd behaviour on purpose, so that changing it is a separate decision.

## Task 514: Rename the api module to app

2026-12-28 · #318

The module is the whole application server, so `api` was misleading. `api/` became `app/` and
`com.ligitabl.api` became `com.ligitabl.app`. The `/api/...` URLs and the app's behaviour didn't change.
The Makefile targets were renamed to match, with no aliases: `run-api` became `run-app`, and
`test-api-*` became `test-app-*`.

Sessions are stored as serialized Java objects that name `com.ligitabl.api` classes. Left in place, they
would have given a signed-in browser a 500 on every request, including the login page. The changeset
`20261228_1_clear_sessions_for_app_package` clears them before the app accepts requests, and remember-me
signs those users back in. Moving or renaming any class stored in the session has the same effect.

## Task 92: Halves on the leaderboard

2026-12-29 · #323, #324

The leaderboard has a Halves tab, with H1 (GW 1–19) and H2 (GW 20–38). It appears once GW 20 is the
current round and stays until the season ends. Before that, H1 would only repeat the full season, so
`?phase=H1` returns the same 400 as an unknown phase.

The check uses the current round itself. The rest of the page picks its current board from the last
finalized round, so while GW 20 is under way H1 is still current and H2 is marked as next.

`PhaseRules.halvesOf` works the halves out from the quarters. They aren't stored with the competition's
phases: those are JSON, and an older image couldn't read a stored `HALF` after a rollback. A contest's
"H1" or "H2" label uses the same method, so a half is defined once.

The rows of quarter and sprint chips were near-copies. All three rows now use
`fragments/leaderboard-phase-chips.html`.

Two problems with going back and forward were fixed on the way:

- Back to the plain `/leaderboard` URL changed the URL but left the previous board showing. It now
  restores the board that visit opened on.
- Moving while a board was still loading could leave the page stuck on "Loading…". htmx queued the second
  request against a table that the first response then replaced. A new load now cancels the one running.

My Contests, the podium emails and private contests have no halves.

## Task 93: Start a longer contest at any upcoming sprint

2026-12-29 · #326, #327

A private contest longer than one sprint had to start at a quarter's first sprint. Once Sprint 1 was under
way, the longest contest left was Q2–Q4. Now it can start at any sprint that can still be picked, and end
on that sprint, or at the end of that quarter or a later one. Members still score from the round they join.

A contest from Sprint 2 to Sprint 8 covers only part of Quarter 1. A "partial quarter" board would repeat
Sprint 2, because every quarter has two sprints, so the sprint sits directly under Overall:

```
Overall          GW 5–38
├── Sprint 2     GW 5–9
├── Quarter 2    GW 10–19
├── Quarter 3    GW 20–29
└── Quarter 4    GW 30–38
```

Several places assumed that a contest is made of whole quarters:

- **Overall board:** a contest has one unless its window is exactly one sprint or one quarter.
  `PhaseRules.sprintOrQuarterSpanning` decides, for both the segment menu and the board a contest reopens
  on. Counting the quarters in the window gave the wrong answer for Sprint 2 to Sprint 4.
- **Label:** these windows show a sprint range, such as `S2-8`. They would have been labelled "FS" or "H1".
- **Remembered quarter:** a contest that begins with such a sprint opens on it until its first whole
  quarter is under way, including before the contest starts. The plan was to open on the first quarter
  before the start. A round only counts once it is finalized, so that would have shown an empty Quarter 2
  through the contest's first round.
- **Renewal:** the default end keeps the original's length, rounded up to the end of a quarter. Sprint 2
  to Sprint 4 renews to Sprint 5 to Sprint 8. A one-sprint contest still renews into one sprint by
  default, and the owner can now pick a later end whichever sprint that is.

A one-sprint contest shows its sprint as plain text. It had a menu button that opened a list of one.

A contest has no halves inside it. GW 1–19 is Overall, Quarter 1 and Quarter 2.

## Task 90: Registration and swap rules by season phase

2026-12-29 to 2026-12-30 · #329–#337, #340, #341

What a new player could do used to depend on when they arrived. They had to submit a table to join, with at
most five swaps, and anyone who registered in pre-season went through a separate merge once the season
opened. Now signing up or signing in enters them, and everyone gets one setup with no swap limit:

| When | What a player can do |
|---|---|
| Off-season | Create an account. They are entered when they next sign in |
| First table, in pre-season or in play | The one-time setup: any number of swaps, saved once |
| Pre-season, after the setup | One swap every 24 hours |
| A new gameweek opens | Up to two opening swaps in one update |
| Rest of the season | One swap every 24 hours |

**Registration.** `EnsureRegisteredUseCase` creates the table and the entry. Every way of signing in on the
site uses it, and so do the auto-join jobs. If it fails, the sign-in still goes through. It refuses until
the season's initial rankings are loaded, because a player registered before then would have kept an empty
table.

**The setup.** `c_setup_available` on the prediction says whether a player still has it. Swaps wait until it
is saved. It starts the 24-hour cooldown, takes the place of that gameweek's opening swaps, and isn't
recorded in the swap history. It can be saved while a gameweek is locked (#340), and then counts from the
next one. A player already in the locked gameweek is still scored in it on the table they had: that table is
stored before the new one replaces it. Once the final gameweek locks, it can't be saved.

The setup stays unlimited in mid-season. A late joiner can copy the live table, but the table moves every
gameweek, and building one gets them used to swapping.

**Existing players.** Those who registered in pre-season and hadn't swapped since predictions opened were
given the setup too (#334). They keep their table until they save it, and their past scores don't change.
Reverting the code doesn't undo that migration.

**Pre-season swaps** (#335) change the initial table as well as the current one. The player stays at round
0, so Gameweek 1's opening swaps are still there. The plan made the table read-only during the wait. It can
be rearranged instead, as it can during a cooldown in the season.

**What a player can edit** is decided in `EditModeResolver`, for both the page and REST.
`SwapEligibilityConsistencyTest` checks that it agrees with the use cases that take the submission.

**Ties** (#329). Fewest swaps used to win a tie, which rewarded not playing. After points and zeroes, the
order is now best single gameweek, then the latest swap. The plan was for the earliest to win, which would
also have rewarded holding back. The time is stored on each round's result when the round is first
finalized, so a later swap can't reorder an old board. The migration filled it in for past rounds, so an
old board can change where swap count had settled a tie. The final-table game still goes to the table
settled earliest.

Players who have never swapped rank below those who have, and between them the latest to join comes first.
Saving the setup counts as a swap here, even with no teams moved. A "Last swap" column replaced "Swaps" on
the leaderboard and contest pages. It shows only the date (#341), because the time was on the server's
clock and rarely separated two players. The exact time still breaks the tie.

**Drafts.** Four problems were fixed on the way (#332):

- An unsaved setup was still shown after the gameweek locked, while the saved table was being scored.
- A table built before signing in could lose to an older draft.
- Drafts stayed in the browser after logging out.
- A regular swap sent the first swap tapped, not the net one.

**Wording** (#337). The setup messages were cut to the length of the site's other banners: what you can do,
then what happens next. "Free" went from them, because it read like a price.

`SeasonPrediction.atRoundNumber` is now `rankingsRound` (#336). It is the round the current table belongs
to, and it read like the round the player joined. The column and the REST field keep their names.

See [Prediction page](../prediction-page-ui.md) and [Leaderboard](../leaderboard.md).

## Changes without a task

- What-If and tables, August: my-table shows the sandbox swaps (#226), and What-If has a recap (#231).
- Turnstile (#259, #260): the widget disappeared when the register form was shown again after an error,
  so nobody could get a token. Its settings are now a `@ModelAttribute` for every handler.
- Alerting switches moved to GitHub Actions variables and default to on (#263).
- Wrong data from the football feed (#265): on 2026-10-24 the feed reported matches as finished and then
  reverted them, and the sync copied both. `MatchUpdateHelper` now ignores a finished match going back to
  scheduled or live, overdue matches move through `OVERDUE` and `STALE` phases, and a result entered in
  the match admin recalculates standings. See [Background jobs](../background-jobs.md).
- Log shipping (#266): one log argument that couldn't be serialized stopped all shipping to Better Stack
  until a restart. `Jsr310LogtailAppender` works around it.
- Deploys: merges wait `DEPLOY_DEBOUNCE_MINUTES` so that several go out together (#270), a deploy fails
  if the app doesn't become healthy (#316), and it no longer deletes the images it has just pulled
  (#319).
- Comment rules were added and applied across the code (#299).
- The leaderboard remembers its group, and each contest its level (#300).
- The architecture rules run as ArchUnit tests over the compiled classes (#301).
- Position colours (#302, #307): on settled tables they show how close a pick was, with green for exact,
  yellow for within 3 and red for 4 or more. On tables the user can change, green means move up and red
  means move down.
- A pick 4 or more places off counts as a big miss (#317). The bands are worked out on read, so old
  results use them too. Scores don't change.
- The join-reminder job has a heartbeat (#320). It had been exempt because the docs said it was off in
  production, and it was on.
- The impersonation overlay covered the page for every visitor while a leaderboard or contest board, or
  another round, was loading (#325). `htmx.ajax()` without a source marks `<body>` as the element making
  the request, and the overlay showed under any marked element. It now shows only when it is itself the
  request's indicator.
- `make test-model-domain` compiles again (#325). The `no-jooq` profile left out all of `infra`, and now
  leaves out only the `*PersistenceAdapter` classes.
- The leaderboard shows "Swaps" again instead of "Last swap", and the most swaps now settle a tie before the
  latest swap does (#344). It followed Task 90 by a few hours. Most players had never swapped, so the new
  column was mostly dashes. The one-time setup isn't in the count, but saving it still counts as a latest
  swap. No migration was needed, because both values were already stored for each round.
- A release hold replaced the 10-minute wait before a deploy (#345). The wait guessed how long to batch
  merges for. Now merges can collect on `main` and go out together, from a menu in GitHub Actions. Each
  deploy is recorded, so the menu can list what is waiting, and an older commit can no longer be deployed
  over a newer one. The hold is a git tag because a workflow's own token can't change repo variables.
- Auto-join was removed. It gave a table to players who hadn't made one, when a round locked
  ([Task 75](tasks-65-85.md#task-75-join-reminders-and-auto-join-on-round-lock)) and when the season started
  ([Task 80](tasks-65-85.md#task-80-auto-join-when-the-season-starts)). Since Task 90, signing up or signing
  in does that, so it had nobody left to join. A player whose registration fails gets another try at the next
  sign-in. The season start still sends the welcome email, to everyone who registered in pre-season, and
  `SEASON_WELCOME_ENABLED` replaces `AUTO_JOIN_ENABLED` as its switch. Join reminders no longer stop the day
  before predictions open, because that pause was there to leave those players to auto-join.
- A player's result for a gameweek is now looked up by season too. Gameweek numbers repeat every season, so
  a player scored in the same gameweek of two seasons would have got an error. The public pages use the
  season in their link, results emails the season of the gameweek, and everything else the current season.
- My Season shows a player how their own season is going: points by gameweek against their average, how close
  their picks were, and the teams costing them most and the ones they know best, for the season or a run of
  sprints. The latest sprint's averages sit beside the gameweeks before it, as numbers only: a team can move
  towards an unchanged pick, so the page doesn't say whether the player improved. The charts are rendered on
  the server from results already stored, so there was no migration and no chart library.
  See [My Season](../prediction-page-ui.md#my-season).
- Picking a sprint on My Season now changes every chart. The small bars used to keep drawing the gameweeks
  before it, so the latest sprint looked the same as the season. The left average on a single sprint is now
  the sprint before it instead of everything before it, and each band says how many places off it covers.
- My Season opens on the last two sprints instead of the whole season, and tints their boxes. The points line
  has two averages, to one decimal, where it had one for everything in view: the same gameweeks as the two
  columns below it, so the chart shows whether the latest sprint is scoring better than the one before. The
  points change from the gameweek before is gone from the summary, since the line already shows it.
- My Season opens on the whole season again, where the two averages set the latest sprint against everything
  before it. The last two sprints are a From / To pick. The grade now shows once, in the summary above the
  points line, and no longer on hover or in the table of numbers.
- My Season went back to opening on the last two sprints, so the first thing a player sees is the latest
  sprint against the one before. The season is one tap away.
