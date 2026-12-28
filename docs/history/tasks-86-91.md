# Tasks 86–91 and 512–516

2026-08-14 to 2026-12-28. Previous: [Tasks 65–85](tasks-65-85.md). Index: [README](README.md).

Tasks 86–88 finished off the prediction page. Task 89 followed an outage that nobody noticed for five
days, and made every monitored job prove that it ran. Tasks 512–516 wrote the architecture down and
turned its rules into build checks. Task 91 pinned the prediction page in browser tests before the
rules for swapping and joining change.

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
