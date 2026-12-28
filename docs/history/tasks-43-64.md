# Tasks 43–64

2026-03-31 to 2026-07-15. Previous: [Tasks 21–42](tasks-21-42.md). Next: [Tasks 65–85](tasks-65-85.md).
Index: [README](README.md).

Tasks 43–47 added rate limiting, analytics, log shipping and error monitoring for production. Tasks 48–50
gave admins a way to repair matches and rounds from the UI. The rest prepared for a second season:
private contests and their renewal, an off-season and pre-season, setup mode for correcting past rounds,
and public links to a user's table.

## Task 43: Form column in the standings table

2026-03-31

The standings table shows each team's last five results as coloured circles, for the current season only.
A filled circle is a home match and an outlined one is away. Hovering shows the score, using CSS only.

`StandingsEntryDto` gained `form`, a list of up to five `FormEntry` records from oldest to newest.
`GetDefaultRoundStandingsUseCase.buildFormMap` builds it from the season's finished matches up to the
round being viewed. A team with no finished matches shows a dash.

## Task 44: Rate limiting in the app, and Umami analytics

2026-04-03

`RateLimitFilter` returns 429 once a Bucket4j token bucket is empty. As first shipped, all clients shared
one bucket of 20 requests per minute, and only the actuator health check was exempt.
[Task 71](tasks-65-85.md#task-71-rate-limiting-per-client) gave each client IP its own bucket.

The same task added Umami for page views and events. It is one deferred script in the `<head>` of the
base layout, chosen because it uses no cookies and collects no personal data.

## Task 45: Ship production logs to Better Stack

2026-04-03

Production sends logs at WARN and above to Logtail (Better Stack). The level keeps the volume inside the
free tier of 1 GB a month. `logback-spring.xml` adds the appender only in the `prod` Spring profile, so
local runs send nothing and need no setting to turn it off. Spring, Hikari and jOOQ loggers were raised
to WARN to cut noise at the source. The token comes from the `LOGTAIL_TOKEN` environment variable.

## Task 46: Rate limiting in nginx

2026-04-03

nginx limits each IP to 10 requests per second with a burst of 20, and answers 429 beyond that. It drops
abusive traffic before it reaches the JVM. The limit in the app from
[Task 44](#task-44-rate-limiting-in-the-app-and-umami-analytics) covers anything that bypasses nginx, such as
traffic from the same host.

Production runs `nginxproxy/nginx-proxy`, which generates its main config, so the limit uses the two
places where it accepts extra files: `nginx/conf.d/rate-limit.conf` defines the zone and
`nginx/vhost.d/default_location` applies it. The deploy copies both into the running container and
reloads nginx, so no manual step is needed on the server.

## Task 47: Sentry error monitoring

2026-04-04

Unhandled exceptions in production go to Sentry with stack traces linked to source lines. The DSN is
empty outside the `prod` profile, which disables it. The Sentry Maven plugin uploads the source bundle at
build time.

The Spring Boot starter reports exceptions that end in a 5xx. Background jobs have no request to fail, so
match sync, round finalization and round advancement call `Sentry.captureException` themselves. 4xx
errors, rate-limit hits and expired JWTs are left out on purpose. Tracing was left off, to start with
errors only.

## Task 48: Sync matches and finalize a round from the UI

2026-06-22

Admins can fetch one match or the whole round from football-data.org, and finalize a round, without
calling the REST API. This is the way to recover when the scheduled sync misses data.

| Endpoint | What it does |
|---|---|
| `POST /matches/{clientId}/sync-from-api` | Syncs one match, by its football-data.org id |
| `POST /rounds/current/sync-matches-from-api` | Syncs the round's unfinished matches |
| `POST /rounds/current/finalize-and-advance` | Finalizes the round, then moves to the next one |

The server decides which button to show. Refresh appears on the current round while it isn't finalized
and has an unfinished match. Finalize appears only when every match is `FINISHED`, so a postponed match
blocks it. The two never appear together.

The scheduler and both sync endpoints share one update path, `MatchUpdateHelper`, instead of about 50
duplicated lines in each.

## Task 49: Limit the opening swap to 2

2026-06-21

A user can make at most 2 swaps when a round opens. The limit had been 5, which didn't match the game's
rules. A larger batch returns `BatchSizeInvalid`.

`RoundOpeningSwapUseCase` and `MakeSwapUseCase` had duplicate code for checking team codes and applying a
swap. It moved to a new `SwapHelper` component, which later tasks extended with the season and round
checks.

## Task 50: Match admin modal

2026-06-22

Admins can change a match's status or move it to another round from the matches page. It covers the cases
the feed can't fix: the API being down, a postponed match that needs a new round, or a wrong score.

The status list comes from `Match.validTransitionsFrom`, and score inputs appear when `FINISHED` is
chosen. Only `SCHEDULED` and `POSTPONED` matches can move, and only to a later round that isn't
finalized. Finished matches had no manage button until
[Task 53](#task-53-setup-mode-and-refinalizing-rounds) allowed changes to them in setup mode.

The endpoints are `GET /matches/{slug}/admin-modal`, `POST /matches/{slug}/transition` and
`POST /matches/{slug}/move`. `Match.transitionTo` stopped requiring a reason, because the reason isn't stored.

## Task 51: Private contests (mini-leagues)

2026-06-26

Users can create a private contest for part of the season, invite others with a code, and follow its own
leaderboard. `/contests` also summarises the user's rank in the public contests.

A contest covers a window of rounds that lines up with the competition's sprints and quarters. A user can
have up to 20 active private contests.

### Schema

`t_contest` gained `c_owner_id` (null for the main contest) and `c_is_open`. `t_entry` gained
`c_joined_at_round` and `c_removed_at_round`, where a null removal round means an active member. Existing
entries took their joining round from `t_season_prediction`. Rounds were used instead of timestamps
because every membership question, such as who was in the contest for a segment, is about rounds.

### Leaderboard

Members score from the round they joined or the start of the segment, whichever is later. The query reads
that from `t_entry` and no longer joins `t_season_prediction`. A live segment hides members who left. A
finished one shows them as "Former Member".

`SegmentTreeBuilder` builds the navigation from the contest's window. One sprint or one quarter is its
own root, so there is no redundant "Overall" level, and longer windows get one. Ranks are only computed
for live segments, which means at most three leaderboard queries.

### Membership

Removing or leaving deletes the entry if the member has no scores, and otherwise marks it removed so the
history stays. Joining again reuses the same entry with a new joining round. The owner can close joining,
change the code and remove members. A contest can't be deleted once it has scored rounds and at least two
active members.

### Joining

Codes are 7 characters, uppercase, and looked up without regard to case. `GET /i/{code}` is a short
invite link. The user sees a preview and confirms with a separate request, so opening a link never joins
anyone. The invite survives two detours:

- A visitor who isn't signed in returns to it after signing in or registering, through Spring Security's
  `SavedRequest`. Three sign-in paths had hardcoded a redirect to `/my-table` and ignored it.
  `defaultSuccessUrl` also needs its second argument to be `false`, because `true` overrides the saved
  request.
- A user with no prediction is sent to make one first, and `next` brings them back.

Thymeleaf 3.1 refuses string variables inside `th:on*` handlers, as protection against XSS. Values go in
`data-*` attributes and the script reads them from `this.dataset`.

## Task 52: Off-season and pre-season

2026-06-29

The app gained states for the gap between seasons. In the off-season users browse the old season and see
a countdown. In the pre-season they can register early for the new one. After that, predictions open as
normal.

Two nullable columns on `t_season` control this. `c_pre_season_opens_at` is set on the outgoing season
and `c_predictions_open_at` on the upcoming one. `SeasonActivationService` was added as a scheduled job.
Once the active season's pre-season date had passed and an upcoming season was assigned, it made that
season active. Running it again does nothing. `/admin/seasons` shows the seasons and their dates, and
lets an admin activate or revert by hand.

The first version picked the upcoming season with a query and had its own registration use case and
endpoint. Both were replaced before the work was merged:

- `t_competition` gained `fk_upcoming_season_id` and `fk_former_season_id`. An admin assigns the upcoming
  season, activating rotates the ids forward, and reverting rotates them back.
- Early registration became part of `CreatePredictionUseCase` and uses the normal table UI, so there is
  only one way to create a prediction.

An early registration is a `SeasonPrediction` with `atRoundNumber` 0. The user gets one submission of 0
to 5 swaps against the season's initial rankings, and those swaps don't count towards the leaderboard. A
second submission returns `AlreadyJoined`. Once predictions open, `mergePreSeasonRegistration` turns the
same row into a normal prediction.

## Task 53: Setup mode and refinalizing rounds

2026-07-02

Setup mode became a locked maintenance state in which a super-admin can correct fixtures and scores, then
recalculate the rounds they affect. A season is in setup mode when `mainContestId` is null.

`Role.SUPER_ADMIN` was added, and entering, leaving and refinalizing require it. A rule that blocked
setup mode once any round had submissions was removed, so it can be entered at any point in the season.

While it is on:

- Swaps and joins to the main contest are rejected with `SeasonInSetupMode`, and My Table shows a
  maintenance banner. Before this they failed with a misleading `MainContestNotFound`.
- The match sync delays automatic finalization by 30 minutes, so that it doesn't finalize a round that is
  being corrected.
- A match can move between any two statuses, which allows a wrongly recorded result to be fixed.
- A finished match can move to an earlier round, but not to a future one. A scheduled or postponed match
  can move into a round that is already finalized, to backfill it. Suspended, cancelled and live matches
  still can't move.

Refinalizing a past round recalculates it and marks every later round, up to and including the current
one, as unfinalized. The admin then refinalizes each in turn. Moving a match into a past round marks
rounds the same way, and the matches page shows a banner while any are out of sync. The marking is one
bulk update per table (`markUnfinalizedBetween`), not a load and save per round.

## Task 54: Prepare for the 2026/27 season

2026-07-03

This prepared the database and the app for the new season. It exposed several places that only worked
with one season in the database.

- The active season was found by taking the latest start date, which broke once two seasons existed.
  `findActiveSeason`, which follows `t_competition.fk_active_season_id`, is now the only source, and
  `findMostRecentSeason` was deleted.
- Match slugs were unique across all seasons, so importing a fixture between the same two teams failed.
  `t_match` gained `fk_season_id`, and the slug is unique within a season. The season is stored on the
  match because it never changes, while its round can.
- `TeamSeeder` skipped teams that already existed, so edits to `team.yaml` had no effect. It now updates
  them.
- `make run-api-fast` could serve an old copy of the `model` module from the local Maven repository.
  `make run-api-fast-model` installs the module first, and `make kill-api` stops whatever is using the
  port.

## Task 55: Prediction flow cleanup and SeasonState

2026-07-04

`Season.getSeasonState()` became the single answer to what phase a season is in. It replaced combinations
of booleans that disagreed.

| State | Meaning |
|---|---|
| `OFF_SEASON` | The season is over and pre-season hasn't opened |
| `PRE_SEASON` | Early registration is open, predictions are not |
| `IN_PLAY` | Predictions and swaps are open |
| `INACTIVE` | None of the above, such as a season that isn't fully configured |

The change fixed `isOffSeason()`, which had read `predictionsOpenAt` instead of `preSeasonOpensAt`.
`isPredictionsOpen()` was renamed `isInPlay()` and requires that the season isn't completed.

Completing a season became an explicit admin action. `RoundAdvancementService` used to mark the season
completed when its last round advanced, and now leaves it alone. As a result the season's current round
stays on the last round for good, so "the current round" no longer implies "still being played". Pages
treat the season as finished when the current round is the last one and has advanced, whatever
`Season.completed` says. `SwapHelper` rejects swaps in that state directly, where it had relied on later
checks to fail.

`GetUserPredictionUseCase` was simplified. It fetches matches once per request, where it had fetched them
twice. It also checks for an advanced round before a finalized one, because an advanced round is both and
was labelled `FINALIZED`. Two read-only access modes were merged into `READONLY`, and the unused
user-not-found path was removed.

`application.properties` had fixed the port at 8080, which overrode `${PORT:8080}` in `application.yml`.
That line was removed, so the `PORT` setting works.

## Task 56: Season admin page and round lifecycle buttons

2026-07-04

The seasons page was rebuilt around [`SeasonState`](#task-55-prediction-flow-cleanup-and-seasonstate),
with a badge on each of the active, upcoming and former seasons. The page labels `INACTIVE` as "Setup
Mode", which is a different thing from `Season.isInSetupMode()`. Dates in the past are now shown as past.
They had been clipped to zero days, so an old date looked like today.

`UpdateSeasonDatesUseCase` validates before it saves. It rejects dates that would leave either season
`INACTIVE`, with `InvalidDateOrder`.

The single Finalize button on the matches page became a sequence:

1. While the round is ready: Finalize, or Finalize & Advance.
2. Once finalized: Advance. If the sync finalized the round and scheduled its advancement, Cancel
   Auto-Advancement is also shown.
3. Once the last round has advanced: Complete Season.

`CompleteSeasonUseCase` only sets the completed flag and time. It doesn't change which season is active.

`SwapHelper.getActiveSeason()` replaced `getCurrentSeason()` and gives a specific error for each reason a
swap isn't possible. `CreatePredictionUseCase` deliberately doesn't use it, because the helper rejects
any season that isn't in play and that would block early registration.

## Task 57: Simplify conditions in the prediction templates

2026-07-05

The prediction page's templates repeated long boolean expressions with null checks.
`UserPredictionsController` now works out each flag once and passes named, non-null values, such as
`isLastRoundOpen` and `isInitialPredictionEditable`. `SwapStatusDTO.none()` removed the null checks on
swap status, and the locked banner picks one variant instead of testing four overlapping conditions.

The review found faults that the repetition had hidden:

- An old condition on the guest banner showed two banners that should exclude each other.
- Several banners invited the user to act during setup mode, when submitting was blocked.
- `isInitialPredictionEditable` could be true in the off-season.
- The swap instructions and the submit button used different conditions, so one could show without the
  other.

An early registration was also treated as a normal in-play swap. It showed the "First Swap Bonus" banner
and the limit of one swap in 24 hours. A separate `isPreSeasonRegistration` flag now covers it.
`PredictionAccessMode` wasn't extended, because `CAN_CREATE_ENTRY` has one meaning across the app. When
the registration is merged, it sets `lastSwapAt` and `openingCommittedRound` as a first real swap would,
so the cooldown is right from then on.

## Task 58: Season scoping and leaderboard URL fixes

2026-07-06

Five reported problems, most of them from code that assumed one season:

- `/contests` listed private contests from every season. It now lists the active season's.
- `/contests/{id}` failed for contests from a past season, because it looked for a competition whose
  active season matched. It now goes from the season to its competition.
- `/profile/my-contests` split active from past contests by `Season.completed`. It now splits by whether
  the contest belongs to the active season.
- The leaderboard ignored the `phase` parameter on first load and didn't update it when the user changed
  tabs. It now does both.
- The seasons page can set `predictionsOpenAt` when there is no upcoming season, and shows whether the
  active season is completed.

Member counts for contest lists come from one grouped query, `countActiveByContestIds`, instead of one
query per contest. `Either.castLeft()` replaced `.map(x -> null)` as the way to pass an error on when the
success type changes.

## Task 59: Impersonate a user

2026-07-09 (planned), 2026-07-15 (shipped)

An admin can act as another user, chosen by email, for support and testing. The target must have only the
`PLAYER` role, and admins can't impersonate themselves.

The impersonated user is held in the HTTP session, and `ImpersonationSessionFilter` resolves it on each
request. It runs after Spring Security's filter, unlike the app's other filters, because it needs to know
who is signed in. Pages show the impersonated user's data and a banner with a way to stop. Permission
checks still use the real admin.

Sensitive account actions, such as setting a password, call `ImpersonationGuard.assertNotBlocked()`
first. It is an explicit call because the project doesn't use AOP. Starting and stopping are logged, and
logging out clears the impersonation.

The design started from a generic document. Its checks for tenants and disabled accounts were dropped,
because the app has neither.

## Task 60: Contest renewal

2026-07-06

The owner of a private contest can renew it once, for the next part of the season or, if its season is
over, for the start of the new one. Renewal creates a new contest with the same name, owner and settings,
a fresh join code, and the members who are still active. Scores start again because the new contest has
none. The original records the new one in `t_contest.c_renewed_into_contest_id`.

`ContestRenewalCalculator` works out the window and has no database access:

- Within a season, the new contest starts at the sprint after the original ends. It defaults to the same
  length if that fits, and otherwise to the end of the quarter.
- Into a new season, it starts at the first sprint. A contest that covered the full season is renewed for
  the full season, and that can't be changed.
- A full-season contest can't be renewed within its own season.

The button is hidden if renewal is impossible, and shown but disabled if it is too early. A one-sprint
contest can be renewed from the third round of its sprint, and a longer one once its last sprint starts.
The use case applies the same rule and returns `TooEarly`.

Members are told by email, because the app has no in-app notifications.

The work also tightened the rest of a contest's life:

- Joining requires a season that is in play or in pre-season. A code for any other contest shows the same
  "closed" card as a contest whose owner closed it.
- Members can't leave or be removed once the contest's last sprint has started.
- Contests from past seasons are read-only, apart from renewal.
- Contest lists show contests in progress first, then upcoming, then completed. `/contests` had no
  ordering.

`PhaseRules` holds the shared rules for finding a sprint and for telling whether a contest's last sprint
is under way.

## Task 61: Public prediction sharing

2026-07-07

Anyone can view a user's table without signing in, at `/u/{publicId}/{season}/gw/{position}`. The season
is a short form, so `2526` means 2025-26. `/u/{publicId}/gw` redirects to the active season's current
round. A round outside the shared user's history redirects to the nearest valid one.

An unknown user, or one with no prediction, gets the league standings with a message explaining why, not
an error page.

The page is a separate read-only template with no swap code. A past round shows the scored result. The
current round shows the live table, or the initial rankings for an early registration, and later gained
the same points, goal difference, fixtures and form options as the owner's page.

Profile settings show a share link and a block of text with the top five and bottom three teams. They
appear only when the user has a ranking for the active season. `t_team.c_shorter_name` was added for this
text, where space is tight. It holds names such as "Spurs", and `c_short_name` is used when it is empty.

## Task 62: Renew from the contest list, and contest timestamps

2026-07-08

The Renew button and its modal now also appear on each row of the My Contests list. The row data is
worked out in `GetUserContestSummaryUseCase`, which has already loaded what it needs, to avoid an extra
query per contest. Each row keeps its own modal state, so opening one doesn't affect another.

`Contest` had a `createdAt` field that was never stored. Real `createDate` and `updateDate` columns
replaced it. `Entry` gained `joinedAt` and `removedAt` times. They are a record only, and scoring still
uses the round fields from [Task 51](#task-51-private-contests-mini-leagues).

Two `.orElseThrow()` calls in the renewal use cases became `Either` results. They couldn't fail at the
time, but a later change to the renewal rules could have turned them into a 500.

## Task 63: Score tiers, result banner and smaller fixes

2026-07-09

`ScoreTier` maps a score to its emoji, letter and tier name. The emoji shown next to scores and the table
on the landing page each had their own list of thresholds, and the two had drifted apart. There are now 9
tiers, down from 11.

The latest-result banner had two changes:

- It appears for the last round of a completed season. The check had left out the `ADVANCED` state. In
  this case the result is for the current round, not the one before, because there is no next round.
- A checkbox in profile settings brings back a dismissed banner. It is disabled while the banner is
  showing, and hidden if the user has no results.

Also changed:

- The separate "Season Ended" banner was folded into the one for past rounds, because a finished season
  is viewed the same way.
- A suspended match can go back to live, for a game that resumes.
- Admins see an icon on a match whose matchday in the feed differs from the round it is in.
- The landing page mentions private contests, and the name fields for users and contests ask for
  appropriate names.

## Task 64: Contest page polish and round navigation fix

2026-07-10

A user who registered early could page back to a round 0 that doesn't exist. The lowest round was taken
from `atRoundNumber`, which is 0 for them, and the code only allowed for null. It now has to be above 0.
On 2026-07-23 this was replaced by the round the user joined, because swaps also change `atRoundNumber`.

On small screens, the form for creating a contest shortens "Sprint 3" to "S3", its structure preview can
be collapsed, and its dropdowns open as a bottom sheet instead of being squeezed into the space below.
The function that shortens the names is a method on the Alpine objects. Rollup removes a top-level
function that is only used from a template.

`/profile/my-contests` shows Open and Owner badges like `/contests`. Open appears only on the active tab,
because joining no longer applies to past contests. The contest page shows a spinner while a segment
loads, and following a contest link shows the loading bar at the top of the page.

`TeamRepo.findAllTeamsByCode` replaced code in the share text that built the same map by hand. The stray
vertical scrollbar on the profile tabs came from `overflow-x-auto`, which makes the browser compute
`overflow-y` as `auto` too, so it is now paired with `overflow-y-hidden`.
