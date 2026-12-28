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
  Missing `pageTitle` values and blocked favicon paths were fixed too.

## Task 22: Round matches, standings and standings calculation

2026-01-11

Matches and standings can be read for the current round or any round of the default competition, and
standings can be calculated on request.

- `GET /api/rounds/{current|position}/matches` and `.../standings`, with an optional `?competition=`. The
  position is checked against the season's number of rounds.
- `POST /api/standings/rounds/{position}/calculate` (Task 22.1). It has its own path so that it doesn't
  collide with the read endpoints. It refuses a round that is already finalized or has no `FINISHED`
  match.
- `CalcStandingsRunner`, enabled by `workflow.run-calc-standings=true`, calculates every round of the
  active season and exits with 0 for success, 1 for failure or 2 for partial success.

## Task 23: Match admin and season setup mode

2026-01-13

Admins can change a match's status, move a match to another round, and put a season into setup mode while
they arrange its fixtures. All of these endpoints require the `ADMIN` role.

| Endpoint | Purpose |
|---|---|
| `GET /api/rounds/{position\|current}/matches/{matchSlug}` | Match details and the actions available |
| `POST .../matches/{matchSlug}/transition` | Change status |
| `POST .../matches/{matchSlug}/reschedule` | Move to another round |
| `POST /api/seasons/{seasonSlug}/setup-mode/enter` and `/leave` | Switch setup mode |

`Match.transitionTo(newStatus, reason)` holds the allowed status changes, so use cases don't repeat them.
Moving to `FINISHED` requires a score.

The reschedule rules depend on the mode:

- In setup mode, a match can move to any round, including past and finalized ones.
- Otherwise a `SUSPENDED`, `LIVE` or `FINISHED` match can't be moved, and no match can move into a past or
  finalized round.

A season in setup mode has no main contest. Entering moves `fk_main_contest_id` to
`fk_detached_contest_id`, and leaving moves it back. A season with round submissions can't enter setup
mode, because the relaxed rules are only meant for arranging fixtures before anyone has played.

Audit tables for status changes and reschedules were ruled out of scope.

## Task 24: Fixes after match admin

2026-01-18

- Season prediction endpoints moved to `/api/seasonprediction`, and the web page to `/seasonprediction`.
  `GetSeasonPredictionUseCase` returns the user's prediction, or the round standings, or the season
  baseline, in that order.
- Unhandled API exceptions return JSON instead of an HTML error page.
- `SeasonRepo.findActiveSeason(String)` accepts a competition slug or code. The finalization scheduler
  passed the code (`PL`) and got `SeasonNotFound`.
- Importing matches moves the season's current round forward when the feed's `currentMatchday` is ahead of
  it and the target round exists.
- Finalization is skipped when nobody has submitted for the round.
- The Makefile run targets rebuild dependent modules first. Old jars had caused `NoSuchMethodError` after
  schema or domain changes.

## Task 25: Web controller for the predictions page

2026-01-25

The predictions page got its first controller that reads real data. `/predictions/user/me`,
`/predictions/user/guest` and `/predictions/user/{userId}` all render `predictions/me.html`. HTMX requests
get only its `predictionPage` fragment, which is how moving between rounds avoids a full page load. The
`/api` endpoints didn't change.

## Task 26: Latest result banner

2026-02-07

After a round is finalized, the predictions page shows a banner with the user's score and how close their
picks were. Dismissing it sets `RoundResult.userViewed`, so it stays dismissed.

`GET /predictions/user/me/latest-result-banner` loads the banner through HTMX, and
`POST .../latest-result-banner/dismiss?round=N` dismisses it. The banner covers the round before the
current one. It doesn't appear in round 1, once the result has been viewed, or while the current round is
finalized, because the user is already looking at those results.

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
- `LeaderboardEntry` gained `publicId` and `roundScore`. `roundScore` is the score for the latest
  finalized round, and `maxScore` is the best single round in the phase.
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

- `FinalizeRoundUseCase` makes all the readiness checks and returns `RoundNotReady`, `RoundObstructed` or
  `AlreadyFinalized`. Passing `recompute=true` allows a finalized round to be calculated again.
- The admin finalize endpoint returns 409 with `ROUND_OBSTRUCTED` and the ids of the blocking matches.
- `MatchSyncScheduler` advances the current round only after finalization succeeds.
- On obstruction, `SyncFrequencyCalculator` asks for an immediate next run. The scheduler alerts the
  admins and waits two hours instead, which avoids a tight loop. When all matches are complete it also
  asks for an immediate run, which later caused the outage in
  [Task 89](tasks-86-91.md#task-89-match-sync-stopped-and-nothing-noticed).

Finalization could also advance the round when given `autoAdvance`, until
[Task 42](#task-42-round-advancement-that-survives-a-restart) removed the flag.

## Task 29: Gameplay and leaderboard fixes

2026-02-14

- Tiebreakers: the best single round now counts before the number of swaps. Swaps are a strategic tool and
  not a penalty, so they should decide only late ties. The order became total score, zeroes, best round,
  fewest swaps, then public id. A "Best" column shows the new tiebreaker.
- With no phase chosen, the leaderboard shows the current quarter instead of the full season. The results
  banner shows movement within the quarter.
- The round indicator distinguishes "Finalizing", the short state before the season moves to the next
  round, from "Finalized", shown when the season is over.
- Moving between rounds no longer marks the results banner as viewed.
- `TokenGenerator` returns `AuthenticationError` instead of `UseCaseError`, so sign-in infrastructure
  doesn't depend on the use case errors.
- HTMX swap animations were shortened from 300 ms to 100 ms, to feel faster on phones.

The allowed match status changes were also tightened. A suspended match has to be cancelled, and a
cancelled match postponed, before it can be rescheduled. Whether a target round is in the past is judged
against the season's current round, not the round the match is in.

## Task 30: Delay between finalization and advancement

2026-02-14

The season moves to the next round a few minutes after finalization. It had moved at once, so users never
saw the "Finalizing" state from [Task 29](#task-29-gameplay-and-leaderboard-fixes). The delay also leaves
time to correct a result.

`ligitabl.round-advancement.delay-minutes` defaults to 3, and 0 advances immediately. When the delay ends,
the task checks that the round is still current and still finalized, because an admin may have advanced it
in the meantime. Advancement requested through the admin finalize endpoint stayed immediate. The last
round of the season goes through the same delay before the season is marked complete.

The scheduled time was held only in memory.
[Task 42](#task-42-round-advancement-that-survives-a-restart) stored it in the database.

## Task 31: Choose the football-data.org request by match state

2026-02-19

Match sync picks which endpoint to call from what the matches are doing. Results arrive quickly around
live matches, without heavy polling the rest of the time.

`LiveMatchTracker` remembers which matches were live at the last sync, so it can tell when one stops. The
first rule that applies decides the request:

1. A live match has just stopped: fetch today's matches. A finished match is no longer in the live
   response, so its final score would be missed.
2. Matches are live: fetch live matches only.
3. The next kickoff is less than six hours away: fetch today's matches.
4. Otherwise: fetch today and tomorrow.

The tracker is empty after a restart, and a match can finish between the database read and the request. If
a match that is live in the database is missing from the live response, sync fetches recent days as well.
Without this, matches stayed live.

When a match finishes, standings are recalculated in the background. Statuses from the feed map onto the
project's own: `TIMED` becomes `SCHEDULED`, `PAUSED` becomes `LIVE`, `AWARDED` becomes `FINISHED`, and an
unknown status is logged and treated as `SCHEDULED`.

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

Leaderboard phases got a type, which replaced sprint and quarter codes hardcoded in the controller and the
template.

- `PhaseType` is `FULL_SEASON`, `QUARTER` or `SPRINT`, and every `RoundSpan` in the competition's phase
  data has one. With no `?phase=`, the leaderboard shows the current sprint, then the current quarter,
  then the full season. The tabs are rendered from the data.
- `LeaderboardEntry.joinedAtGw` marks users who joined after the season started.
- When a protected page redirects a visitor to sign in, the sign-in page clears the prediction and
  preferences in `localStorage`, as signing out does. Opening the sign-in page directly doesn't clear
  them.
- The predictions page receives goal difference as well as points.
- The standings no longer show the three-letter team code.

## Task 34: Interface changes from user feedback

2026-03-13

- Standings: points moved next to matches played, so phones show them without scrolling.
- Leaderboard: the next sprint and quarter look different from later ones, which are disabled. A phase
  with no data shows a message, and loading shows a spinner. The spinner's state is kept outside the
  content HTMX swaps, so that a swap doesn't reset it.
- Results banner: movement is within the sprint instead of the quarter.
- Predictions page: a progress bar appears while a round loads. Fixture chips show status, and the result
  from that row's team's point of view.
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
  recognised. The script had been falling back to `'unknown'`.

## Task 36: Forgotten password

2026-03-20

Users can reset a forgotten password by email, through `/auth/forgot-password` and
`/auth/reset-password`.

Tokens are stored in `t_password_reset_token`. A token is random, expires after
`ligitabl.security.password-reset-token-validity-minutes`, and works once. Asking for a new one
invalidates the earlier ones.

The request form shows the same message whether or not the account exists, so it can't be used to find out
who has an account. A failed email is logged and not shown to the user, for the same reason. After a
reset, a confirmation email is sent. If that email fails, the reset still stands.

Emails go through the `EmailProvider` interface, chosen by `ligitabl.email.provider`. The default,
`LoggingEmailProvider`, only writes to the log, so development and tests send nothing. The first real
provider used the Gmail API.

## Task 37: Gmail SMTP and AWS SES trials

2026-03-21 to 2026-03-22

Two email providers were tried before [Task 40](#task-40-mailgun-and-error-pages) settled on Mailgun. This
entry was reconstructed from two unnumbered drafts.

- Gmail SMTP replaced the Gmail API provider, because OAuth2 for the Gmail API was too complex for that
  stage. It used an app password and sent to one recipient at a time.
- AWS SES then replaced Gmail SMTP. It sent in batches of 50, the most SES accepts in one call, and
  reported SES errors such as an unverified sender domain separately.

Both were deleted. The password reset depends only on `EmailProvider`, so the provider can change without
changing the reset.

## Task 38: Google sign-in and account linking

2026-03-23

Users can sign up and sign in with Google, and link or unlink Google from an existing account. Email and
password sign-in didn't change.

`t_user` gained a unique, nullable `c_google_subject`. `c_password_hash` became nullable, because an
account created through Google has no password.

On sign-in, `CustomOAuth2UserService` looks for a user with that Google subject, then for one with the
same email, which it links. If there is neither, it creates a `PLAYER`. Accounts are matched on Google's
subject first because it identifies the account, while an email address can change. A sign-in with no email
fails.

To link an account, the settings page stores a linking mode in the session and starts the same Google
sign-in. The success handler sees that mode, links the signed-in user and returns to
`/settings/connected-accounts`. After an ordinary Google sign-in it opens `/my-table`. Both end with the
same `WebUserDetails` principal as form login, so the rest of the app doesn't need to know how the user
signed in.

- A Google account already linked to another user is refused, never moved.
- Google can't be unlinked from an account with no password, because the user would have no way to sign
  in.

## Task 39: Profile settings and account menu

2026-03-24

Users can change their display name at `/settings/profile`. Their email is shown but can't be edited.
Saving also refreshes the session principal, so the navbar shows the new name at once.

Profile and Connected Accounts share a tab bar. The account links moved into a dropdown on desktop and an
account section in the mobile menu. Changing the email or password, avatars and JSON profile endpoints
were out of scope.

## Task 40: Mailgun and error pages

2026-03-24

`MailgunEmailProvider` became the production email provider, selected with
`ligitabl.email.provider=mailgun`. Logging is still the default. It posts to Mailgun's HTTP API and marks
high-priority messages with a tag. The plan was to leave the AWS SES code in place but unused. It was
deleted instead.

The same task added 404, 500 and general error pages. They use Spring Boot's own error view lookup, with no
custom `ErrorController`. Error responses never include messages, stack traces or binding errors.

## Task 41: Previous round standings for users without a prediction

2026-03-25

Users with no prediction, and guests, see the standings from the last completed round. They had seen last
season's final table, which was confusing once the season was under way.

`GetUserPredictionUseCase` chooses the round:

| Current round | Table shown |
|---|---|
| Round 1, or no standings stored | Season baseline |
| Open | Standings of the current round, which still equal the end of the last one |
| Any other state | Standings of the round before |

The same rule covers signed-in users, guests, viewing another user, and a user who isn't found. The table
is labelled "Previous Gameweek Standings" (`RankingSource.PREVIOUS_ROUND_STANDINGS`).

## Task 42: Round advancement that survives a restart

2026-03-27

The time a round is due to advance is stored in the database. Since
[Task 30](#task-30-delay-between-finalization-and-advancement) it had been held in memory, so a restart
during the delay lost it and the round never advanced.

`t_round` gained `c_advance_at`, `c_advanced` and `c_advanced_at`, and rounds that were already finalized
were marked as advanced. `RoundStatus` gained a last state:
`OPEN → LOCKED → COMPLETED → FINALIZED → ADVANCED`.

`RoundAdvancementService` replaced `AdvanceCurrentRoundUseCase`:

- After a successful finalization, `MatchSyncScheduler` calls it to store the time and schedule the task.
- When the task runs, it loads the round again. It does nothing if the advancement was cancelled, the
  round has already advanced, or the round isn't finalized.
- Advancing moves the season to the next round. On the last round it marks the season completed.
- Cancelling clears the stored time. The scheduled task still runs and finds nothing to do, and the round
  stays finalized until an admin advances it.

`RoundAdvancementRecovery` runs at startup and advances finalized rounds whose time has passed. One
failure doesn't stop the others.

Admins got three endpoints under `/api/admin/rounds/current`: `POST /advance-now`,
`GET /advancement-status` and `DELETE /cancel-advancement`. Asking to advance a round that has already
advanced or isn't finalized returns 409.

Finalization no longer advances a round in any case, and `autoAdvance` was removed. An admin who finalizes
a round by hand advances it with `advance-now`.

The leaderboard counts a round once it is advanced instead of once it is finalized. Results can therefore
be corrected during the delay before anyone sees them there.
