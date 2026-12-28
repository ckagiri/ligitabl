# Tasks 21–42

2026-01-11 to 2026-03-27. Previous: [Tasks 1–20](tasks-01-20.md). Next: [Tasks 43–64](tasks-43-64.md).
Index: [README](README.md).

These tasks turned the JSON API into a web app built with Thymeleaf, HTMX and Alpine.js. They added the
predictions page, the results banner and the leaderboard, then password reset, Google sign-in and
profile settings. Match sync, round finalization and round advancement became three separate steps.

## Task 21: Sign-in and navigation in the web UI

2026-01-11

The web UI was connected to Spring Security, so the navigation shows the right links for signed-in and
anonymous visitors.

- `thymeleaf-extras-springsecurity6` lets templates switch between Login/Sign Up and My
  Predictions/Logout.
- The navbar showed the user's email, because Spring's own `User` class holds only a username.
  `WebUserDetails` carries the display name and falls back to the email when it is blank. It is still the
  session principal for every kind of web sign-in.
- There were two `UserDetailsService` beans, one for the JWT API and one for form login. The form login
  provider now names its bean with `@Qualifier("webUserDetailsService")`.
- The predictions template failed to render because the controller didn't set every variable it used.
- Controllers that didn't set `pageTitle` gave browser tabs the title "null | LigiPredictor". Each one
  now sets it.
- The favicon paths are public. Spring Security had been blocking them.

## Task 22: Round matches, standings and standings calculation

2026-01-11

Matches and standings can be read for the current round or any round of the default competition, and
standings can be calculated on request.

- `GET /api/rounds/{current|position}/matches` and `.../standings`, with an optional `?competition=`. The
  position is checked against the season's number of rounds.
- `POST /api/rounds/{current|position}/standings/calculate` (Task 22.1) calculates and saves the
  standings. It has its own path so that it doesn't collide with the read endpoints. It refuses a round
  that is already finalized or has no `FINISHED` match.
- `CalcStandingsRunner`, enabled by `workflow.run-calc-standings=true`, calculates every round of the
  active season. A round with no finished match counts as skipped, not failed. The runner exits with 0
  for success, 1 for failure or 2 for partial success.

All of them find the round in the same way: the default competition unless one is named, then its active
season, then the round.

## Task 23: Match admin and season setup mode

2026-01-13

Admins can change a match's status, move a match to another round, and put a season into setup mode while
they arrange its fixtures. All of these endpoints require the `ADMIN` role.

| Endpoint | Purpose |
|---|---|
| `GET /api/admin/rounds/{position\|current}/matches/{matchSlug}` | Match details and the actions available |
| `POST .../matches/{matchSlug}/transition` | Change status |
| `POST .../matches/{matchSlug}/reschedule` | Move to another round |
| `POST /api/seasons/{seasonSlug}/setup-mode/enter` and `/leave` | Switch setup mode |

The match endpoints take an optional `?competition=` with a slug or a code.

`Match.transitionTo(newStatus, reason)` holds the allowed status changes, so use cases don't repeat them.
These are the changes it allowed, and `CANCELLED` and `FINISHED` were final:

```mermaid
stateDiagram-v2
    [*] --> SCHEDULED
    SCHEDULED --> LIVE
    SCHEDULED --> POSTPONED
    SCHEDULED --> CANCELLED
    LIVE --> FINISHED
    LIVE --> SUSPENDED
    LIVE --> CANCELLED
    SUSPENDED --> LIVE
    SUSPENDED --> POSTPONED
    SUSPENDED --> CANCELLED
    POSTPONED --> SCHEDULED
    POSTPONED --> CANCELLED
```

[Task 29](#task-29-gameplay-and-leaderboard-fixes) changed some of them. Moving to `FINISHED` requires a
score, and asking for the status a match already has does nothing. Every change needs a reason, but the
reason isn't stored: audit tables for status changes and reschedules were ruled out of scope. The match
does remember that it was once postponed or suspended, in `wasPostponed` and `wasSuspended`.

The reschedule rules depend on the mode:

- In setup mode, a match can move to any round, including past and finalized ones, and keeps its status.
- Otherwise a `SUSPENDED`, `LIVE` or `FINISHED` match can't be moved, and no match can move into a past
  or finalized round. A suspended match has to be postponed first. A match that is moved goes back to
  `SCHEDULED`.

A season in setup mode has no main contest, and that is how the mode is recognised, so it has no flag of
its own. Entering moves `fk_main_contest_id` to `fk_detached_contest_id`, and leaving moves it back. A
season with round submissions can't enter setup mode, because the relaxed rules are only meant for
arranging fixtures before anyone has played.

## Task 24: Fixes after match admin

2026-01-18

- Season prediction endpoints moved to `/api/seasonprediction`, and the web page to `/seasonprediction`.
  `GetSeasonPredictionUseCase` returns the user's prediction, or the round standings, or the season
  baseline, in that order, and says which of them it used.
- Unhandled API exceptions return JSON instead of an HTML error page.
- `SeasonRepo.findActiveSeason(String)` accepts a competition slug or code. The finalization scheduler
  passed the code (`PL`) and got `SeasonNotFound`.
- Importing matches moves the season's current round forward when the feed's `currentMatchday` is ahead
  of it and the target round exists. It never moves the round back. The import summary reports the
  current round and whether it moved.
- Finalization is skipped when nobody has submitted for the round. This check was removed on 2026-02-20.
- The Makefile run targets rebuild dependent modules first. Old jars had caused `NoSuchMethodError` after
  schema or domain changes.

## Task 25: Web controller for the predictions page

2026-01-25

The predictions page got its first controller that reads real data. `/predictions/user/me`,
`/predictions/user/guest` and `/predictions/user/{userId}` all render `predictions/me.html`. HTMX
requests get only its `predictionPage` fragment, which is how moving between rounds avoids a full page
load.

The season, round, prediction, standings and fixtures all come from the repositories, with no sample
data. The `/api` endpoints didn't change.

## Task 26: Latest result banner

2026-02-07

After a round is finalized, the predictions page shows a banner with the user's score and how close their
picks were. Dismissing it sets `RoundResult.userViewed`, so it stays dismissed.

`GET /predictions/user/me/latest-result-banner` loads the banner through HTMX, and
`POST .../latest-result-banner/dismiss?round=N` dismisses it. The banner covers the round before the
current one. It doesn't appear in round 1, once the result has been viewed, or while the current round is
finalized, because the user is already looking at those results.

The close button and the link to the detailed results both dismiss the banner. The script removes it from
the page at once, without waiting for the server's reply. The banner had fields for the user's position
and movement, but they stayed empty until [Task 29](#task-29-gameplay-and-leaderboard-fixes).

Each pick is counted by its hit, the number of places it was off: 0 is perfect, 1–2 a close call, 3–5 a
near miss, and 6 or more a big miss. The last two bands have changed since. The current ones are in
[Changes without a task](tasks-86-91.md#changes-without-a-task).

The banner sits outside the `#prediction-page` element that HTMX swaps, so changing round didn't remove
it. The round controls were made to dismiss it, which [Task 29](#task-29-gameplay-and-leaderboard-fixes)
changed.

## Task 27: Leaderboard page

2026-02-10

The leaderboard template was connected to real data at `GET /leaderboard`, with phases, paging and a
window showing one user's details. Guests can see it, without a highlighted row.

- The last tiebreaker became `publicId`. It had been the display name, which isn't unique, so tied users
  could change order between requests.
- `LeaderboardEntry` gained `publicId` and `roundScore`. The page uses `publicId` to highlight the
  current user and to open a user's details. `roundScore` is the score for the latest finalized round,
  and `maxScore` is the best single round in the phase.
- `GetLeaderboardResult` carries all of the competition's phases, so the page can list them without a
  second query.
- Paging takes a slice of the full list in the controller, not in the database.
- The user details window opened from `GET /leaderboard/user/{userId}/details`.
  [Task 32](#task-32-hits-in-the-leaderboard-user-window) replaced that endpoint.

## Task 28: Separate match sync from finalization

2026-02-12

Match sync now finds out what state a round is in and decides when to look again. Finalization computes
the results. The task also defined when a round is obstructed.

A match is complete when it is `FINISHED` or `POSTPONED`, and blocking when it is `CANCELLED` or
`SUSPENDED`. A round is obstructed when every match is one or the other and at least one is blocking. An
obstructed round is never finalized automatically, because an admin has to decide what happens to the
blocking match.

- `SyncMatchesUseCase` updates the matches, then reports whether all of them are complete, whether the
  round is obstructed and by which matches, and when to sync next. It doesn't finalize anything.
- `FinalizeRoundUseCase` makes all the readiness checks, so the scheduler and the admin endpoint follow
  the same rules. It returns `RoundNotReady` when the round isn't `COMPLETED`, `RoundObstructed`, or
  `AlreadyFinalized`. Passing `recompute=true` allows a finalized round to be calculated again.
- The admin finalize endpoint returns 409 with `ROUND_OBSTRUCTED` and the ids of the blocking matches.
- `MatchSyncScheduler` advances the current round only after finalization succeeds.
- On obstruction, `SyncFrequencyCalculator` asks for an immediate next run, so that the scheduler reacts
  quickly. The scheduler alerts the admins and then waits two hours instead, which avoids a tight loop.
  When all matches are complete the calculator also asks for an immediate run, which later caused the
  outage in [Task 89](tasks-86-91.md#task-89-match-sync-stopped-and-nothing-noticed).

Finalization could also advance the round when given `autoAdvance`, until
[Task 42](#task-42-round-advancement-that-survives-a-restart) removed the flag.

## Task 29: Gameplay and leaderboard fixes

2026-02-14

- Tiebreakers: the best single round now counts before the number of swaps. Swaps are a strategic tool
  and not a penalty, so they should decide only late ties. The order became total score, zeroes, best
  round, fewest swaps, then public id. A "Best" column shows the new tiebreaker.
- With no phase chosen, the leaderboard and its user details window show the current quarter instead of
  the full season. A phase chosen by the user still wins, and the full season is the fallback if no
  quarter matches. The results banner shows movement within the quarter.
- The round indicator distinguishes "Finalizing", the short state before the season moves to the next
  round, from "Finalized", shown when the season is over.
- Moving between rounds no longer marks the results banner as viewed.
- `TokenGenerator` returns `AuthenticationError` instead of `UseCaseError`, so sign-in infrastructure
  doesn't depend on the use case errors.
- HTMX swap animations were shortened from 300 ms to 100 ms, to feel faster on phones.

The status changes from [Task 23](#task-23-match-admin-and-season-setup-mode) were revised:

- A live match can no longer be cancelled, only finished or suspended.
- A suspended match can only be cancelled.
- A cancelled match is no longer final. It can become `SCHEDULED`, `POSTPONED` or `FINISHED`.
- A scheduled match can go straight to `FINISHED`.

Outside setup mode, a suspended match therefore has to be cancelled first, and a cancelled match has to
be postponed or put back to `SCHEDULED`, before it can be rescheduled. Whether a target round is in the
past is judged against the season's current round, not the round the match is in.

## Task 30: Delay between finalization and advancement

2026-02-14

The season moves to the next round a few minutes after finalization. It had moved at once, so users never
saw the "Finalizing" state from [Task 29](#task-29-gameplay-and-leaderboard-fixes). The delay also leaves
time to correct a result.

`ligitabl.round-advancement.delay-minutes` defaults to 3, and 0 advances immediately. When the delay
ends, the task checks that the round is still current and still finalized, because an admin may have
advanced it in the meantime. If either check fails, it logs a warning and does nothing.

Advancement requested through the admin finalize endpoint stayed immediate. The delay is there for users
watching the automatic process, and an admin who asks to advance wants it now. The last round of the
season goes through the same delay before the season is marked complete, so users see "Finalizing" turn
into "Finalized".

The scheduled time was held only in memory.
[Task 42](#task-42-round-advancement-that-survives-a-restart) stored it in the database.

## Task 31: Choose the football-data.org request by match state

2026-02-19

Match sync picks which endpoint to call from what the matches are doing. Results arrive quickly around
live matches, without heavy polling the rest of the time.

`LiveMatchTracker` keeps the ids of the matches that were live at the last sync, in memory, so it can
tell when one stops. This is how sync chooses what to fetch:

```mermaid
flowchart TD
    A(Has a live match just stopped?) -->|Yes| T1[Fetch today]
    A -->|No| B(Is any match live?)
    B -->|Yes| L[Fetch live matches]
    L --> C(Is one of our live matches missing?)
    C -->|Yes| R[Fetch recent days instead]
    C -->|No| U[Use the live response]
    B -->|No| D(Next kickoff within 6 hours?)
    D -->|Yes| T2[Fetch today]
    D -->|No| W[Fetch today and tomorrow]
```

A match that has just stopped comes first because a finished match is no longer in the live response, so
its final score would be missed.

The check for a missing match covers two cases that the tracker can't see. It is empty after a restart,
and a match can finish between the database read and the request. Without the check, matches stayed live.

If the response has no matches, the next sync is in 12 hours, which covers weeks without league football.

When a match finishes, standings are recalculated in the background, and sync doesn't wait for them.
Statuses from the feed map onto the project's own: `TIMED` becomes `SCHEDULED`, `IN_PLAY` and `PAUSED`
become `LIVE`, `AWARDED` becomes `FINISHED`, and an unknown status is logged and treated as `SCHEDULED`.

## Task 32: Hits in the leaderboard user window

2026-03-09

The user details window shows the same round that the leaderboard is scored on, so the two agree, and it
shows the hit for each team.

The leaderboard response includes `effectiveToRound`, the latest scored round in the phase, or `null` if
there is none. The page passes it to `POST /leaderboard/user/modal`. With a result for that round, each
team is listed with its hit as a negative number, such as `(-3)`, in the colours of the historical view.
Without one, the window shows the user's current table and no hits. The plan made a missing result an
error, but the fallback shipped for that case too.

## Task 33: Typed leaderboard phases and clean-up on forced sign-in

2026-03-10

Leaderboard phases got a type, which replaced sprint and quarter codes hardcoded in the controller and
the template.

- `PhaseType` is `FULL_SEASON`, `QUARTER` or `SPRINT`, and every `RoundSpan` in the competition's phase
  data has one. With no `?phase=`, the leaderboard shows the current sprint, or else the current quarter,
  or else the full season. The tabs are rendered from the data. An explicit `?phase=` still wins.
- `LeaderboardEntry.joinedAtGw` marks users who joined after the season started. It was read from
  `t_season_prediction.c_at_round_number`.
- When a protected page redirects a visitor to sign in, the sign-in page clears the prediction and
  preferences in `localStorage`, as signing out does. A saved request in the session is what shows that
  the visitor was redirected. Opening the sign-in page directly doesn't clear them.
- The predictions page receives goal difference as well as points, for the points display that was
  already there.
- The standings no longer show the three-letter team code.

## Task 34: Interface changes from user feedback

2026-03-13

- Standings: points moved next to matches played, so phones show them without scrolling.
- Leaderboard: the next sprint and quarter look different from later ones, which are disabled. A phase
  with no data shows a message, and loading shows a spinner. The spinner's state is kept outside the
  content HTMX swaps, so that a swap doesn't reset it. On phones the "Zeroes" heading is `Ø`, to save
  width.
- Leaderboard user window: the number of zeroes follows the round's points.
- Results banner: movement is within the sprint instead of the quarter, and the banner names the sprint.
- Predictions page: a progress bar appears while a round loads. Fixture chips show status, and the result
  from that row's team's point of view. The backend sends a result only for a finished match with a
  score.
- The cooldown message was removed, because the cooldown banner already said the same thing.

A "final sprint of the season" banner was built and removed within the task because it was distracting.

In the last quarter, every quarter tab was disabled. A missing next quarter was passed as 0, and every
phase starts after round 0. The template now checks that there is a next phase before comparing, for
sprints too.

## Task 35: Five swaps in a first prediction

2026-03-17

The limit on swaps in a user's first prediction went from 3 to 5. It was set by `MAX_INITIAL_SWAPS` in
`CreatePredictionUseCase` and by one shared constant in `ligitabl.js`. After the first prediction, the
limit stayed at one swap.

Four follow-ups shipped with it:

- `/my-table` redirects guests to `/my-table/guest`, and the guest page redirects signed-in users back.
  Both keep the `round` parameter.
- `UserPredictionViewData.message` was removed. Banners depend on state such as guest, cooldown and round
  state, and not on a text built in the use case.
- The page carries the user's public id, so `localStorage` keys are separate for each user.
- The page carries the id of the season's current round, so saved swaps from an earlier round can be
  recognised. It is always the current round, even while the user looks at another one. The script had
  been falling back to `'unknown'`.

## Task 36: Forgotten password

2026-03-20

Users can reset a forgotten password by email, through `/auth/forgot-password` and
`/auth/reset-password`.

Tokens are stored in `t_password_reset_token`, with the token as the primary key, a foreign key to the
user, the expiry, and whether and when the token was used. A check constraint keeps the expiry later than
the creation time. A token is random, expires after
`ligitabl.security.password-reset-token-validity-minutes` (30 by default), and works once. Asking for a
new one invalidates the earlier ones.

The request form shows the same message whether or not the account exists, so it can't be used to find
out who has an account. A failed email is logged and not shown to the user, for the same reason. The
reset itself has separate errors for an invalid, an expired and a used token, and for a weak password.
After a reset, a confirmation email is sent. If that email fails, the reset still stands.

Emails go through the `EmailProvider` interface, chosen by `ligitabl.email.provider`. The default,
`LoggingEmailProvider`, only writes to the log, so development and tests send nothing. The use cases know
only the interface. The first real provider used the Gmail API.

## Task 37: Gmail SMTP and AWS SES trials

2026-03-21 to 2026-03-22

Two email providers were tried before [Task 40](#task-40-mailgun-and-error-pages) settled on Mailgun.
This entry was reconstructed from two unnumbered drafts.

- Gmail SMTP replaced the Gmail API provider, because setting up OAuth2 and domain-wide delegation for
  the Gmail API was too complex for that stage. SMTP needed only an app password. It has no batch call,
  so the provider sent to one recipient at a time.
- AWS SES then replaced Gmail SMTP, because it can send in batches. The provider sent 50 at a time, the
  most SES accepts in one call, and carried on after a failed batch. It reported SES errors such as an
  unverified sender domain separately. It used access keys if they were set, and otherwise the AWS
  default credentials, so that a server could use its IAM role.

Both were deleted. The password reset depends only on `EmailProvider`, so the provider can change without
changing the reset.

## Task 38: Google sign-in and account linking

2026-03-23

Users can sign up and sign in with Google, and link or unlink Google from an existing account. Email and
password sign-in didn't change, and existing accounts weren't affected unless their owner used Google.

`t_user` gained a unique, nullable `c_google_subject`. `c_password_hash` became nullable, because an
account created through Google has no password.

On sign-in, `CustomOAuth2UserService` looks for a user with that Google subject, then for one with the
same email, which it links. If there is neither, it creates a `PLAYER`. Accounts are matched on Google's
subject first because it identifies the account, while an email address can change. A sign-in with no
email fails. A new account takes its display name from the Google profile, or from the email address if
the profile has no name.

To link an account, the settings page stores a linking mode in the session and starts the same Google
sign-in. The success handler sees that mode, links the signed-in user and returns to
`/settings/connected-accounts`. After an ordinary Google sign-in it opens `/my-table`. Both end with the
same `WebUserDetails` principal as form login, so the rest of the app doesn't need to know how the user
signed in.

- A Google account already linked to another user is refused, never moved.
- If the email belongs to an account linked to a different Google account, the sign-in is refused and the
  existing link stays.
- Google can't be unlinked from an account with no password, because the user would have no way to sign
  in.

## Task 39: Profile settings and account menu

2026-03-24

Users can change their display name at `/settings/profile`. A name must have 3 to 30 characters. Their
email is shown but can't be edited. Saving also refreshes the session principal, which the navbar reads,
so the new name shows at once.

Profile and Connected Accounts share a tab bar. The account links moved into a dropdown on desktop and an
account section in the mobile menu, with the same links. No schema change was needed. Changing the email
or password, avatars and JSON profile endpoints were out of scope.

## Task 40: Mailgun and error pages

2026-03-24

`MailgunEmailProvider` became the production email provider, selected with
`ligitabl.email.provider=mailgun`. Logging is still the default, so development and tests can't send real
email by accident. The Mailgun provider posts to Mailgun's HTTP API and marks high-priority messages with
a tag. The plan was to leave the AWS SES code in place but unused. It was deleted instead.

The same task added 404, 500 and general error pages. They use Spring Boot's own error view lookup, with
no custom `ErrorController`. Error responses never include messages, stack traces or binding errors.

## Task 41: Previous round standings for users without a prediction

2026-03-25

Users with no prediction, and guests, start from a recent table of the current season. They had seen last
season's final table, which was confusing once the season was under way.

The plan was to show the standings after the last completed round. A change on the same day, before the
work was merged, went further back. The table then differs from the current standings, which helps users
decide which teams to move. `GetUserPredictionUseCase` chooses the table:

| Current round | Table shown |
|---|---|
| Round 1 or 2, or no standings stored for the chosen round | Season baseline |
| Round 3 or later | Standings of the round two before the current one |

The same rule covers signed-in users, guests, viewing another user, and a user who isn't found. The table
has its own source, `RankingSource.PREVIOUS_ROUND_STANDINGS`, labelled "Pre-Previous Gameweek Standings".

## Task 42: Round advancement that survives a restart

2026-03-27

The time a round is due to advance is stored in the database. Since
[Task 30](#task-30-delay-between-finalization-and-advancement) it had been held in memory, so a restart
during the delay lost it and the round never advanced.

`t_round` gained `c_advance_at` (when the round is due), `c_advanced` and `c_advanced_at`. Rounds that
were already finalized were marked as advanced. `RoundStatus` gained a last state, `ADVANCED`:

```mermaid
stateDiagram-v2
    [*] --> OPEN
    OPEN --> LOCKED: a match starts or is cancelled
    LOCKED --> COMPLETED: all finished or postponed
    COMPLETED --> FINALIZED: results saved
    FINALIZED --> FINALIZED: admin recomputes
    FINALIZED --> ADVANCED: delay ends or admin advances
    ADVANCED --> [*]
```

The first three states are worked out from the round's matches, and the last two are stored on the round.
If every match is postponed, an open round goes straight to `COMPLETED`. A cancelled or suspended match
keeps the round `LOCKED` until an admin resolves it. The last round of the season has no round to advance
to, so it stayed `FINALIZED` and the season was marked completed.

`RoundAdvancementService` replaced `AdvanceCurrentRoundUseCase`, and `RoundAdvancementRecovery` runs at
startup. This is how a round advances after the delay, and after a restart that lost the scheduled task:

```mermaid
sequenceDiagram
    participant M as Match sync
    participant S as Advancement
    participant D as t_round
    participant R as Startup recovery
    M->>S: Round finalized
    S->>D: Save c_advance_at
    S->>S: Schedule one-time task
    alt Server keeps running
        S->>S: Task runs
    else Server restarts after the due time
        R->>D: Find overdue rounds
        R->>S: Advance each one
    end
    S->>D: Reload the round and check it
    S->>D: Mark it advanced
    Note over S,D: The season moves to the next round
```

- Both paths load the round again, because an admin may have changed it since the task was scheduled.
  They do nothing if the advancement was cancelled, the round has already advanced, or the round isn't
  finalized.
- Cancelling clears the stored time. The scheduled task still runs and finds nothing to do, and the round
  stays finalized until an admin advances it.
- Recovery runs once the application is ready. One failure doesn't stop the other rounds.

Admins got three endpoints under `/api/admin/rounds/current`:

| Endpoint | Result | Returns 409 when |
|---|---|---|
| `POST /advance-now` | Advances without waiting for the delay | The round has already advanced, or isn't finalized |
| `GET /advancement-status` | The state of the advancement | Never |
| `DELETE /cancel-advancement` | Cancels the scheduled advancement | The round has already advanced, or nothing is scheduled |

The status holds `roundId`, `position`, `status`, `scheduled`, `advanceAt`, `minutesRemaining`,
`advanced` and `canOverride`. `minutesRemaining` is 0 when the round is overdue and `null` when nothing
is scheduled. `canOverride` is true until the round has advanced.

Finalization no longer advances a round in any case, and `autoAdvance` was removed. An admin who
finalizes a round by hand advances it with `advance-now`.

The leaderboard counts a round once it is advanced instead of once it is finalized. Results can therefore
be corrected during the delay before anyone sees them there. Emails about advancement were out of scope.
