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
Green, amber and red mean won, drawn and lost. A filled circle is a home match and an outlined one is
away. Hovering shows the score, using CSS only.

`StandingsEntryDto` gained `form`, a list of up to five `FormEntry` records from oldest to newest. Each
holds the result from that team's side, whether it was at home, the opponent's code and the goals.
`GetDefaultRoundStandingsUseCase.buildFormMap` builds it from the season's finished matches up to the
round being viewed. A team with fewer than five shows what it has, and one with none shows a dash.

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

nginx limits each IP to 10 requests per second with a burst of 20, and answers 429 beyond that. The burst
uses `nodelay`, so those requests are served at once instead of being spaced out. nginx drops abusive
traffic before it reaches the JVM. The limit in the app from
[Task 44](#task-44-rate-limiting-in-the-app-and-umami-analytics) covers anything that bypasses nginx, such as
traffic from the same host.

Production runs `nginxproxy/nginx-proxy`, which generates its main config, so the limit uses the two
places where it accepts extra files: `nginx/conf.d/rate-limit.conf` defines the zone and
`nginx/vhost.d/default_location` applies it. The deploy copies both into the running container and
reloads nginx, so no manual step is needed on the server.

## Task 47: Sentry error monitoring

2026-04-04

Unhandled exceptions in production go to Sentry with stack traces linked to source lines. The DSN is empty
outside the `prod` profile, which disables it. The Sentry Maven plugin uploads the source bundle at build
time, and only when `SENTRY_AUTH_TOKEN` is set, so a local build works without it.

The Spring Boot starter reports exceptions that end in a 5xx. Background jobs have no request to fail, so
match sync, round finalization and round advancement call `Sentry.captureException` themselves. 4xx
errors, rate-limit hits (already in the Logtail logs) and expired JWTs are left out on purpose. Tracing
was left off, to start with errors only.

## Task 48: Sync matches and finalize a round from the UI

2026-06-22

Admins can fetch one match or the whole round from football-data.org, and finalize a round, without
calling the REST API. This is the way to recover when the scheduled sync misses data.

| Endpoint | What it does |
|---|---|
| `POST /matches/{clientId}/sync-from-api` | Syncs one match, by its football-data.org id |
| `POST /rounds/current/sync-matches-from-api` | Syncs the round's unfinished matches |
| `POST /rounds/current/finalize-and-advance` | Finalizes the round, then moves to the next one |

The round sync skips postponed matches and any whose matchday in the feed isn't this round. They may be in
the wrong round, so they have to be synced one at a time.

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
chosen. Only `SCHEDULED` and `POSTPONED` matches can move, and only to a later round that isn't finalized.
The modal does one or the other: picking a status hides the move section. Finished matches have no valid
transition and can't move, so they had no manage button until
[Task 53](#task-53-setup-mode-and-refinalizing-rounds) allowed changes to them in setup mode.

The endpoints are `GET /matches/{slug}/admin-modal`, `POST /matches/{slug}/transition` and
`POST /matches/{slug}/move`. Success closes the modal and refreshes the match list, and an error is shown
inside the modal. `Match.transitionTo` stopped requiring a reason, because the reason isn't stored.

## Task 51: Private contests (mini-leagues)

2026-06-26

Users can create a private contest for part of the season, invite others with a code, and follow its own
leaderboard. `/contests` also summarises the user's rank in the public contests.

A contest covers a window of rounds that lines up with the competition's sprints and quarters. It can be
any single sprint. A longer one must start at the beginning of a quarter and finish at the end of one. It
can't start from a sprint that is past its first round, because a one-sprint contest made then would
already be closed to everyone but the owner. A user can have up to 20 active private contests.

### Schema

`t_contest` gained `c_owner_id` (a foreign key to `t_user`, null for the main contest) and `c_is_open`
(default true). `t_entry` gained `c_joined_at_round` (not null, default 0) and `c_removed_at_round`, where
a null removal round means an active member. Existing entries took their joining round from
`t_season_prediction`. Rounds were used instead of timestamps because every membership question, such as
who was in the contest for a segment, is about rounds.

### Leaderboard

Members score from the round they joined or the start of the segment, whichever is later. The query reads
that from `t_entry` and no longer joins `t_season_prediction`, which has only one joining round per user
and can't give a separate one for each contest. A live segment hides members who left. A finished one
shows them as "Former Member".

`SegmentTreeBuilder` builds the navigation from the contest's window. One sprint or one quarter is its own
root, so there is no redundant "Overall" level, and longer windows get one. A quarter counts only if the
window contains all of it. Ranks are only computed for live segments, which means at most three
leaderboard queries: overall, the current quarter and the current sprint.

A segment code that matches no phase returns `SegmentNotFound`. An earlier version made up a span to fill
the gap, which hid contests whose window didn't match the competition's phases.

### Membership

Removing or leaving deletes the entry if the member has no scores, and otherwise marks it removed so the
history stays. Joining again reuses the same entry with a new joining round. The owner can close joining,
change the code and remove members, but can't leave, only delete the contest. A contest can't be deleted
once it has scored rounds and at least two active members.

### Joining

Codes are 7 random characters from an alphabet without look-alikes such as 0 and O. New codes are
uppercase only, and lookup ignores case, so mixed-case codes made earlier still work. A contest stays
joinable, even before it starts, until the first round of its last sprint locks.

This is what happens when someone follows an invite link:

```mermaid
flowchart TD
    A["GET /i/{code}"] --> B["/contests/join?code=..."]
    B --> C(Signed in?)
    C -->|No| D[Sign in or register]
    D -->|Saved request| B
    C -->|Yes| E(Contest found and open?)
    E -->|No| X[Error card]
    E -->|Yes| F(Has a prediction this season?)
    F -->|No| G[Make a prediction]
    G -->|next parameter| B
    F -->|Yes| H[Preview card]
    H -->|Confirm| I(Allowed to join?)
    I -->|No| X
    I -->|Yes| J[Contest page]
```

The preview and the confirmation are separate requests, so opening a link never joins anyone. The two
detours needed several fixes:

- `/i/{code}` is public and only redirects. `/contests/**` requires sign-in, so the address Spring
  Security saves in its `SavedRequest` is the join page with the code.
- Three sign-in paths (login, register and Google) had hardcoded a redirect to `/my-table` and ignored the
  saved request. `defaultSuccessUrl` also needs its second argument to be `false`, because `true`
  overrides it.
- The prediction page dropped the `next` parameter when it submitted, and reloaded instead of following
  `nextUrl` in the response.

Thymeleaf 3.1 refuses string variables inside `th:on*` handlers, as protection against XSS. Values go in
`data-*` attributes and the script reads them from `this.dataset`.

## Task 52: Off-season and pre-season

2026-06-29

The app gained states for the gap between seasons. In the off-season users browse the old season and see
a countdown. In the pre-season they can register early for the new one. After that, predictions open as
normal.

Two nullable columns on `t_season` control this. `c_pre_season_opens_at` is set on the outgoing season and
`c_predictions_open_at` on the upcoming one. A null `c_predictions_open_at` means predictions are open,
because seasons that predate the column have no value. `SeasonActivationService` was added as a scheduled
job. Once the active season's pre-season date had passed and an upcoming season was assigned, it made that
season active. Running it again does nothing. `/admin/seasons` shows the seasons and their dates, and lets
an admin activate or revert by hand.

The first version picked the upcoming season with a query and had its own registration use case and
endpoint. Both were replaced before the work was merged:

- `t_competition` gained `fk_upcoming_season_id` and `fk_former_season_id`. An admin assigns the upcoming
  season, activating rotates the ids forward, and reverting rotates them back. Reverting checks only that
  a former season exists, because it is meant as a quick undo. With no upcoming season assigned, the
  scheduled job does nothing.
- Early registration became part of `CreatePredictionUseCase` and uses the normal table UI, so there is
  only one way to create a prediction.

An early registration is a `SeasonPrediction` with `atRoundNumber` 0. The user gets one submission of 0 to
5 swaps against the season's initial rankings. Those swaps can't count towards the leaderboard, because
round 0 has no row in `t_round` and scoring starts at round 1. A second submission returns
`AlreadyJoined`.

Once predictions open, `mergePreSeasonRegistration` turns the same row into a normal prediction. New swaps
start from the table the user registered with, not from the standings. `initialRankings` keeps that table
for good, so it also shows who registered early. It is null for everyone else, and a registration without
it returns `CorruptPreSeasonRegistration` instead of falling back to another table.

Contest history got its own page at `/profile/my-contests`, with Active and Past tabs, because it didn't
belong among the settings. The `/settings/*` pages moved to `/profile/*`. Ranks are computed only for the
contests on the visible page.

## Task 53: Setup mode and refinalizing rounds

2026-07-02

Setup mode became a locked maintenance state in which a super-admin can correct fixtures and scores, then
recalculate the rounds they affect. A season is in setup mode when `mainContestId` is null.

`Role.SUPER_ADMIN` was added, and entering, leaving and refinalizing require it. A rule that blocked
setup mode once any round had submissions was removed, so it can be entered at any point in the season.

While it is on:

- Swaps and joins to the main contest are rejected with `SeasonInSetupMode`, and My Table shows a
  maintenance banner. Before this they failed with a misleading `MainContestNotFound`. Both swap use cases
  get the check from `SwapHelper`.
- The match sync delays automatic finalization by 30 minutes, so that it doesn't finalize a round that is
  being corrected.
- A match can move between any two statuses, which allows a wrongly recorded result to be fixed.
- A finished match can move to an earlier round, but not to a future one. A scheduled or postponed match
  can move into a round that is already finalized, to backfill it. Suspended, cancelled and live matches
  still can't move. The first version let any match move anywhere, which was too permissive.

Refinalizing a past round recalculates it and marks every later round, up to and including the current
one, as unfinalized, because standings are cumulative. The later rounds aren't recalculated automatically.
The admin refinalizes each in turn, and the current round goes back to the normal Finalize button. A round
ahead of the current one can't be refinalized (`RoundAheadOfCurrent`), and neither can any round outside
setup mode (`NotInSetupMode`).

Moving a match into a past round, or changing the status of one already there, marks rounds the same way.
This happens at the move, so the standings are already flagged before anyone enters the score. The matches
page shows a banner while a round is out of sync, and setup mode can't be left until every past round is
finalized again. The marking is one bulk update per table (`markUnfinalizedBetween`), not a load and save
per round.

## Task 54: Prepare for the 2026/27 season

2026-07-03

This prepared the database and the app for the new season. It exposed several places that only worked
with one season in the database.

- The active season was found by taking the latest start date, which broke once two seasons existed.
  `findActiveSeason`, which follows `t_competition.fk_active_season_id` whether or not that season is
  completed, is now the only source. `findMostRecentSeason` was deleted.
- Match slugs were unique across all seasons, so importing a fixture between the same two teams failed.
  `t_match` gained `fk_season_id`, filled in for existing rows, and uniqueness moved to
  `(fk_season_id, c_slug)`. The season is stored on the match because it never changes, while its round
  can.
- `TeamSeeder` skipped teams that already existed, so edits to `team.yaml`, such as a new `clientId`, had
  no effect. It now updates them.
- `make run-api-fast` could serve an old copy of the `model` module from the local Maven repository.
  `make run-api-fast-model` installs the module first, and `make kill-api` stops whatever is using the
  port.

## Task 55: Prediction flow cleanup and SeasonState

2026-07-04

`Season.getSeasonState()` became the single answer to what phase a season is in. It replaced combinations
of booleans that disagreed.

| State | Meaning |
|---|---|
| `OFF_SEASON` | The season is over or hasn't started, and pre-season hasn't opened |
| `PRE_SEASON` | Early registration is open, predictions are not |
| `IN_PLAY` | Predictions and swaps are open |
| `INACTIVE` | None of the above, such as a season that isn't fully configured |

The state isn't stored. It is worked out from the completed flag and the season's dates on every read.
This is the usual path through the states, for a season with a `predictionsOpenAt` date:

```mermaid
stateDiagram-v2
    [*] --> OFF_SEASON: created, not started
    OFF_SEASON --> PRE_SEASON: preSeasonOpensAt passes
    PRE_SEASON --> IN_PLAY: predictionsOpenAt passes
    IN_PLAY --> OFF_SEASON: completed, end date passed
    IN_PLAY --> INACTIVE: completed, end date not passed
    INACTIVE --> OFF_SEASON: end date passes
```

- `preSeasonOpensAt` is used twice. Before a season it opens that season's registration. Later an admin
  sets it on the same season to say when the next pre-season opens, and the arrows into `OFF_SEASON`
  assume that date hasn't passed.
- A completed season never goes back into play. When its pre-season date passes, the job from
  [Task 52](#task-52-off-season-and-pre-season) makes the upcoming season the active one.
- An uncompleted season whose predictions are open is in play whatever its start date says.
- `OFF_SEASON` and `PRE_SEASON` also require today to be outside the season's own start and end dates, so
  that a wrong flag or date can't report them in mid-season.
- `isPreSeasonOpen()` stayed a plain date check, separate from the state. The activation job calls it on
  the outgoing season, which is normally still in play when its pre-season date arrives.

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
user-not-found path was removed. A past round with no `RoundResult` now throws. Nobody can join after the
season has ended, so a missing result means the data is wrong.

Editing is allowed only while the season is in play, or in pre-season until the user has registered. The
round status and access banners show only in play. In the off-season the page had shown three overlapping
banners.

`application.properties` had fixed the port at 8080, which overrode `${PORT:8080}` in `application.yml`.
That line was removed, so the `PORT` setting works.

## Task 56: Season admin page and round lifecycle buttons

2026-07-04

The seasons page was rebuilt around [`SeasonState`](#task-55-prediction-flow-cleanup-and-seasonstate),
with a badge on each of the active, upcoming and former seasons. The page labels `INACTIVE` as "Setup
Mode", which is a different thing from `Season.isInSetupMode()`. Dates in the past are now shown as past.
They had been clipped to zero days, so an old date looked like today.

`UpdateSeasonDatesUseCase` validates before it saves, where it had saved first. It rejects dates that
would leave the upcoming season `INACTIVE`, with `InvalidDateOrder`. The outgoing season may become
`INACTIVE`, because it is about to be replaced. The pre-season date set on the outgoing season is also
copied to the competition's upcoming season, because each season's state is read from its own dates.

The single Finalize button on the matches page became a sequence:

1. While the round is ready: Finalize, or Finalize & Advance.
2. Once finalized: Advance. If the sync finalized the round and scheduled its advancement, Cancel
   Auto-Advancement is also shown. Finalizing by hand never schedules an advancement.
3. Once the last round has advanced: Complete Season.

`CompleteSeasonUseCase` only sets the completed flag and time. It doesn't change which season is active.
It requires every round to be finalized and advanced, and refuses if completing would leave the season
`INACTIVE`, so that the admin fixes the dates first.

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
and the limit of one swap in 24 hours. A separate `isPreSeasonRegistration` flag now covers it, and the
page submits these users through the first-prediction endpoint, which accepts up to 5 swaps and merges the
row. The single-swap endpoint would have dropped the extra swaps and never merged it.

Returning `CAN_CREATE_ENTRY` for these users would have needed no new flag. It was rejected because that
value means "no prediction exists yet" everywhere else in the app. When the registration is merged, it
sets `lastSwapAt` and `openingCommittedRound` as a first real swap would, so the cooldown is right from
then on. The free pre-season swaps were the user's bonus, so they don't get the first-swap bonus as well.

## Task 58: Season scoping and leaderboard URL fixes

2026-07-06

Five reported problems, most of them from code that assumed one season:

- `/contests` listed private contests from every season. It now lists the active season's.
- `/contests/{id}` failed for contests from a past season, because it looked for a competition whose
  active season matched. It now goes from the season to its competition.
- `/profile/my-contests` split active from past contests by `Season.completed`, but a season can be over
  without being marked completed. It now splits by whether the contest belongs to the active season.
- The leaderboard ignored the `phase` parameter on first load and didn't update it when the user changed
  tabs. It now does both.
- The seasons page can set `predictionsOpenAt` when there is no upcoming season, and shows whether the
  active season is completed.

Member counts for contest lists come from one grouped query, `countActiveByContestIds`, instead of one
query per contest. `Either.castLeft()` replaced `.map(x -> null)` as the way to pass an error on when the
success type changes, because the old form was confusing to read.

## Task 59: Impersonate a user

2026-07-09 (planned), 2026-07-15 (shipped)

An admin can act as another user, chosen by email or username, for support and testing. The target must
have only the `PLAYER` role, and admins can't impersonate themselves. Usernames were added for this, as
`t_user.c_username` (unique, nullable, stored in lowercase).

The impersonated user is held in the HTTP session, and `ImpersonationSessionFilter` resolves it on each
request. It runs after Spring Security's filter, unlike the app's other filters, because it needs to know
who is signed in. `ImpersonationConfig` registers the filter as a bean. As a `@Component` it was picked up
by `@WebMvcTest` tests, which have no `UserRepo`.

Pages show the impersonated user's data and a banner with a way to stop. Permission checks still use the
real admin. The plan left the existing "who is signed in" lookups alone, but they were moved to the
effective user, so that pages and actions follow the impersonated player. Impersonation covers the whole
session, so every tab shares it.

Setting a password and unlinking Google call `ImpersonationGuard.assertNotBlocked()` first, because they
change how the user signs in. It is an explicit call because the project doesn't use AOP. Starting and
stopping are logged, and logging out clears the impersonation.

The design started from a generic document. Its checks for tenants and disabled accounts were dropped,
because the app has neither. Starting returns a `Result` instead of throwing, because
`GlobalExceptionHandler` covers only REST controllers.

## Task 60: Contest renewal

2026-07-06

The owner of a private contest can renew it once, for the next part of the season or, if its season is
over, for the start of the new one. Renewal creates a new contest with the same name, owner and settings,
a fresh join code, and the members who are still active. Scores start again because the new contest has
none. The original records the new one in `t_contest.c_renewed_into_contest_id`, a nullable foreign key to
the same table. The new contest has no link back to the old one.

No renewal status is stored. Whether a contest can be renewed is worked out from the contest, the
competition's phases and the current round, because a stored status could drift from them.

`ContestRenewalCalculator` works out the window and has no database access:

- Within a season, the new contest starts at the sprint after the original ends. It defaults to the same
  length if that fits, and otherwise to the end of the quarter. The owner can pick another end, under the
  same rules as creating a contest, which moved to a shared helper.
- Into a new season, it starts at the first sprint and defaults to the end of the first quarter. A contest
  that covered the full season is renewed for the full season, and that can't be changed.
- A full-season contest can't be renewed within its own season.

The button is hidden if renewal is impossible, and shown but disabled if it is too early. A one-sprint
contest can be renewed from the third round of its sprint, and a longer one once its last sprint starts.
The use case applies the same rule and returns `TooEarly`, because the endpoint can be called without the
button. The rule doesn't apply to contests from a past season, whose rounds belong to a different
timeline.

The plan also had an email to tell members about the new contest. It wasn't built.

The work also tightened the rest of a contest's life:

- Joining requires a season that is in play or in pre-season. A code for any other contest shows the same
  "closed" card as a contest whose owner closed it.
- Members can't leave or be removed once the contest's last sprint has started, to match the point where
  joining closes.
- Contests from past seasons are read-only, apart from renewal. The use cases enforce this as well as the
  pages, and `ContestSeasonSupport.isPastSeason` is the one test for it.
- Contest lists show contests in progress first, then upcoming, then completed. `/contests` had no
  ordering.

`PhaseRules` holds the shared rules for finding a sprint and for telling whether a contest's last sprint
is under way. Joining, leaving, removing and renewing all use it.

## Task 61: Public prediction sharing

2026-07-07

Anyone can view a user's table without signing in, at `/u/{publicId}/{season}/gw/{position}`. The season
is a short form, so `2526` means 2025-26. `/u/{publicId}/gw` redirects to the active season's current
round. A round outside the shared user's history redirects to the nearest valid one, so the address always
matches the round on the page.

An unknown user, or one with no prediction, gets the league standings with a message explaining why, not
an error page.

The page is a separate read-only template with no swap code, and its use case has its own view data.
`PredictionAccessMode` was left alone instead of gaining values for viewing someone else. A past round
shows the scored result. The current round shows the live table, or the initial rankings for an early
registration, and later gained the same points, goal difference, fixtures and form options as the owner's
page. Past rounds have no such options on either page.

Profile settings show a share link and a block of text with the top five and bottom three teams. They
appear only when the user has a ranking for the active season. `t_team.c_shorter_name` was added for this
text, where space is tight. It holds names such as "Spurs", and `c_short_name` is used when it is empty.
`SeasonPredictionSupport` holds the lookups that the public page and the profile page share.

## Task 62: Renew from the contest list, and contest timestamps

2026-07-08

The Renew button and its modal now also appear on each row of the My Contests list. The row data is
worked out in `GetUserContestSummaryUseCase`, which has already loaded what it needs, to avoid an extra
query per contest. Each row keeps its own modal state, so opening one doesn't affect another.

`Contest` had a `createdAt` field that was never stored. Real `createDate` and `updateDate` columns
replaced it, and a trigger keeps the update time. `Entry` gained `joinedAt` and `removedAt` times, set
when a member joins, leaves or is removed. They are a record only, and scoring still uses the round fields
from [Task 51](#task-51-private-contests-mini-leagues).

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
- A checkbox in profile settings brings back a dismissed banner. It is ticked and disabled while the
  banner is showing, because the banner is dismissed from the predictions page. It is hidden if the user
  has no results.

Also changed:

- The separate "Season Ended" banner was folded into the one for past rounds, because a finished season
  is viewed the same way.
- A suspended match can go back to live, for a game that resumes.
- Admins see an icon on a match whose matchday in the feed differs from the round it is in. It is an
  information icon, not a warning.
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
