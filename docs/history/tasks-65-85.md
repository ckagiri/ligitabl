# Tasks 65–85

2026-07-13 to 2026-08-09. Previous: [Tasks 43–64](tasks-43-64.md). Next: [Tasks 86–91](tasks-86-91.md).
Index: [README](README.md).

Tasks 65–79 gave the app its outbound side: a transactional outbox, email campaigns, Slack messages,
sign-up protection, verified addresses and logins that survive a deploy. The What-If page arrived in the
same stretch. Tasks 80–83 used the outbox to mark points in the season. Tasks 82 and 84 took the wall
clock out of decision code, and Task 85 added the Final Table Predictor.

## Task 65: Admin users list and account cleanup

2026-07-13

Admins got `/admin/users`, a paginated list of every registered user, sortable by last login, with
single and batch delete for accounts that never took part. Each row shows the sign-in method,
engagement and a suspicion score.

Engagement is three numbers: predictions across all seasons, whether there is one this season, and swaps
within it. Two numbers couldn't tell "never touched this season" from "entered but hasn't swapped". A
user can be deleted only with no past-season predictions and no swaps this season, so someone who entered
and never swapped can still go. An earlier version allowed deletion despite current swaps, and that was
reversed. The server checks the rule again when the delete runs, and a row that couldn't be deleted is
marked on the page.

`DeleteUserUseCase` deletes dependent rows explicitly. The list of foreign keys came from querying
`information_schema`, which still missed one: `t_round_result` reaches `t_user` only through
`t_round_submission`, so round results have to go first. A user who owns a contest can't be deleted,
because deleting the contest would strand its other members.

`t_user.last_login_at` is written from three places: `AuthController.login()`, the OAuth2 success
handler, and a listener on Spring's authentication events. The listener is needed because a remember-me
login goes through neither of the others. `RelativeTimeFormatter` stops at days, which avoids calendar
arithmetic.

Suspicious sign-ups are scored by `SuspiciousEmailDetector`, a pure class in `model`. It returns its
reasons with the score so that the page can explain a flag. Scores are worked out when the page is built
and not stored, so sorting by score happens in the browser and covers only the current page. Sorting
everyone would mean scoring every user on each request.

## Task 66: Cloudflare Turnstile on registration

2026-07-13

Registration requires a Cloudflare Turnstile token, on both the web form and `POST /api/auth/register`.
The JSON endpoint takes a `turnstileToken` field that it can't help a caller obtain. That is a deliberate
limitation, so that the API isn't a way around the form.

- The check is in each controller, before `RegisterUseCase`, so the two entry points can be controlled
  separately. The on/off switch is on `TurnstileClient`, so both read the same setting.
- `TurnstileClient` follows the shape of `FootballDataClient` but doesn't retry, because a person is
  waiting on a button. Any error counts as a failed check, including Cloudflare being unreachable.
- `ligitabl.turnstile.enabled` turns off the widget as well as the check. Otherwise users would face a
  form that demands a token they can't get.
- Local development and CI use Cloudflare's published test keys, so they need no credentials.

A missing token on the JSON endpoint returned 400 and a rejected one 422, while the form used 422 for
both. [Task 515](tasks-86-91.md#task-515-stricter-use-of-either-and-usecaseerror) later made a failed
check a 400.

Three problems shaped the result:

- `AuthErrorHandler` runs before `GlobalExceptionHandler` for the auth package and had no branch for
  `UnprocessableEntityError`, so a malformed email already returned a 500. It gained a 422 branch.
- The Turnstile script's error callback can fire before Alpine attaches its listeners, which lost the
  error message. The callback now also sets a plain flag that Alpine reads when it starts.
- Adding a second `WebClient` bean broke the unqualified injection in `FootballDataClient`. The
  football-data bean is now `@Primary`, and the new client uses `@Qualifier`.

## Task 67: Email verification

2026-07-16

New accounts are sent a link to verify their email address. A mistyped address breaks password reset,
the only way to recover an account, and mail to bad addresses hurts the sender reputation behind every
other email.

The flow mirrors password reset. `t_email_verification_token` copies `t_password_reset_token` as a
separate table, so that the two can change independently. `t_user` gained `c_email_verified_at`, and the
default of `c_email_verified` changed from true to false. Existing users kept their true value, so there
was no backfill or mass email. Google accounts are marked verified when they are created.

- Verification gates nothing in the app. Unverified users see a pill on their profile and a banner that
  returns seven days after it is dismissed. Dismissing it for good would silence it for the users who need
  it. Email campaigns do filter on verified addresses, from
  [Task 74](#task-74-round-results-email-and-the-outbox) on.
- Tokens last 48 hours, against 30 minutes for a password reset. A leaked reset token gives away the
  account, and a leaked verification token only confirms an address.
- Resending has a two-minute cooldown, read from the creation time of the latest token, so no extra state
  is stored. Only a signed-in user can resend, so nobody can use up another person's allowance.
- The email is sent inside `RegisterUseCase`, so both entry points get it, and a failure to send can't
  fail the registration.
- There is no "you are verified" email. Password reset sends one as a security notice, and verification
  has no equivalent need.
- Opening a used link again shows an "already verified" page and not an error.
- The banner is hidden while an admin is impersonating a user, because resending is blocked then.

The routes are `GET /auth/verify-email?token=` and `POST /profile/resend-verification`. The resend button
uses the HTML `form=` attribute to point at a separate form. Browsers flatten nested forms, so the first
version would have submitted the profile settings instead.

## Task 68: Circuit breaker and polling for match sync

2026-07-16

Match sync now stops calling the football API after repeated failures. `MatchSyncCircuitBreaker` already
existed but nothing used it. The scheduler had its own failure counter, which only logged, and that was
deleted.

This is how the breaker moves between its states:

```mermaid
stateDiagram-v2
    state "Half-open" as HalfOpen
    [*] --> Closed
    Closed --> Closed: Sync succeeds, count reset
    Closed --> Open: 10th failure in a row
    Open --> HalfOpen: 30 minutes pass
    HalfOpen --> Closed: Test sync succeeds
    HalfOpen --> Open: Test sync fails
```

While the breaker is open the scheduler skips the API call but still schedules its next run, for a minute
after the recovery wait ends. The scheduler starts each run from the previous one, so returning without
scheduling would have stopped sync for good.

Wiring it in exposed a bug: a failed test call never reset `openedAt`, so after the first recovery window
the breaker stayed half-open and let everything through. An admin is told when it first opens, and a
failed test call is only logged.

The recovery wait is 30 minutes, cut from an hour. With five-minute retries the breaker already takes
about 50 minutes to open, and an hour more could cover a whole match window to save one API call. The
threshold and the wait are constants, and the `max-consecutive-failures` setting went with the old
counter.

A suspended match caps the wait between syncs at 10 minutes, and a cancelled one at 30. These are upper
limits, so faster polling near kickoff or during live play still applies. They don't apply once every
match in the round is done, or when there are no matches.

A suspended match can now become postponed, which gives an admin a way to stop it blocking the round,
because a postponed match counts as complete. The scheduled-to-scheduled transition did nothing and was
removed.

## Task 69: Slack notifications

2026-07-16

Operational and round events now post to Slack through the existing `AdminNotificationService`. `info`
goes to Slack only. `alert` goes to Slack and admin email, which was a stub at the time. Alerts cover the
circuit breaker opening, a blocked finalization and a failed round advancement. Eleven events were wired,
including a warning before a round advances, which is an admin's chance to cancel it.

- `SlackNotificationService` knows nothing about the domain. It sends plain text without waiting and
  doesn't retry, because losing a message is better than a retry storm.
- It logs only the exception's class name, because the message of a `WebClient` error contains the
  request URL and the webhook URL is a secret.
- Sync schedule messages are sent only when the reason for the schedule changes. During live matches the
  sync reschedules every 90 seconds. Every other event is rare, so there is no general rate limit.
- A reschedule after a failed sync or a blocked round posts nothing, because the circuit breaker and the
  blocked-finalization alert already cover those.
- Slack is off by default, so local and CI runs stay silent.

## Task 70: Admin matches page

2026-07-17

`/admin/matches` shows a whole season's fixtures and results. The page loads once, fetches
`GET /admin/matches/data` once, and then filters, sorts and pages in the browser. The JSON is normalized:
teams, rounds and matches refer to each other by id. Response compression had never been enabled, and was
turned on here to shrink that payload.

- The default view is the season's current round.
- Column headers cycle through the natural direction, the reverse, and the original order. Score sorts by
  total, home or away goals depending on the ground filter, and unplayed matches always come last. The
  design had sort dropdowns, and clickable headers replaced them.
- Saving a match returns the updated match in an `HX-Trigger` header, and the page patches that one row
  without fetching again. If the row no longer matches the filters, a notice explains why it went. The
  event is `matchUpdated`, separate from `matchSyncComplete`, which stays reserved for syncs with the
  football API.
- htmx doesn't process `hx-*` attributes on elements that Alpine creates, so the Manage button calls
  `htmx.ajax()`. For the same reason the status colours are repeated in a JavaScript map: a Thymeleaf
  fragment can't render once per Alpine row.

Moving a finished match back to an unfinished status now clears its score.

## Task 71: Rate limiting per client

2026-07-17

`RateLimitFilter` had one bucket for the whole app, so one busy client could use up everyone's allowance.
It now keeps a bucket per client address.

Bucket4j still does the counting. The buckets live in a Caffeine cache with a maximum size and an idle
expiry, because an unbounded map keyed by address would grow for as long as the server runs. The expiry
must not be shorter than the refill window. A bucket left idle for a whole window is full again anyway,
so dropping it gives nothing away, but a shorter expiry would let a client refill a drained bucket by
pausing. Creating a bucket through the cache is atomic per key, so no Bucket4j storage module was needed.
Clients can't be keyed by user, because the filter runs before Spring Security and nobody is signed in
yet.

The change removed the app-wide cap. nginx protects the server as a whole by limiting the instantaneous
rate at the edge, and the filter limits volume per minute, for fairness between ordinary clients. A
client can therefore see two different 429 responses, depending on which layer answered.

Finding the client's address depends on `server.forward-headers-strategy: native` and on Tomcat trusting
the proxy in front of it. If that breaks, every client shares one bucket again. A small diagnostic
endpoint returns the caller's own address as the app sees it, so the setting can be checked in a browser.

## Task 72: A simpler match importer

2026-07-18

The importer mapped data twice, from football-data DTOs to its own entities and then to `Match`. The
middle layer was deleted: `ExternalMatch`, `ExternalTeam`, `ExternalCompetition`, `ExternalSeason` and
their value objects. It added nothing, because the match slug is built from the codes of the teams in the
database and the other types only wrapped parsed values. The adapter now just translates API errors, and
validation happens in the use case as each match is mapped. Two rules moved there from the deleted types:
a score is set only when both goals are present, and an unknown status is a validation error.

One malformed match used to fail the entire import. It is now recorded as an error in `ImportSummary`,
and the rest are imported.

Teams are cached for the length of an import, as rounds already were. Before, each match looked up both
of its teams in the database, which repeated the same few teams for every match of the season.

## Task 73: Live match minute and a refresh button

2026-07-19

Live matches show the minute, such as `62'` or `45+2'`, on the public and admin pages. The API had always
sent `minute` and `injuryTime`, and the app dropped them. `t_match` gained the nullable columns
`c_minute` and `c_injury_time`.

During live play the minute changes when the score and status don't. `MatchUpdateHelper` therefore counts
a changed minute as a change. Otherwise the sync would work out the new minute and never save it.

The minute is display data beside the status. It isn't a new state, so the match transitions didn't
change.

The matches page gained a refresh button for all users. It reloads the existing page fragment from the
database and doesn't call the football API, which is why it isn't limited to admins. The sync already
keeps the database current during live play.

## Task 74: Round-results email and the outbox

2026-07-25

After each round, the top players on the sprint leaderboard get an email with their result. This task
also built the transactional outbox, which every later email campaign uses.

### The outbox

An event is saved to `t_outbox_event` in the same transaction as the change that caused it, and a relay
delivers it afterwards. `OutboxRelayJob` polls every 15 seconds. `OutboxEventProcessor` handles each
event in its own transaction, and is a separate bean because Spring applies `@Transactional` only to
calls between beans.

This is the life of one event:

```mermaid
stateDiagram-v2
    [*] --> PENDING: Saved with the change
    PENDING --> PROCESSING: Relay claims it
    PROCESSING --> SENT: Handler succeeds
    PROCESSING --> FAILED: Handler fails, or stuck for 10 minutes
    FAILED --> PROCESSING: Claimed again when due
    PROCESSING --> DEAD_LETTER: 5th failure, or unknown type
    SENT --> [*]
    DEAD_LETTER --> [*]
```

- A unique idempotency key is the only protection against duplicates. Saving uses `ON CONFLICT DO
  NOTHING`, and no job keeps its own record of what it has saved, so a restart can't save an event twice.
- The relay claims events with `FOR UPDATE SKIP LOCKED`, so two relays can't take the same one.
- Claiming counts the attempt, so a crash halfway through uses one up. Retries wait 1, 5, 15 and then 30
  minutes. An unknown event type goes straight to `DEAD_LETTER`, because retrying can't help.
- A second job, every five minutes, returns stuck events to the retry cycle. Claiming an event stamps
  `c_available_at`, so finding stuck ones needs no extra column.
- `OUTBOX_ENABLED=false` pauses the relay. Events wait and are delivered when it is turned back on.
- The primary key is a UUID, as in the other tables, where the plan had a `bigserial`. A partial index
  covers only `PENDING` and `FAILED` rows, and is written in raw SQL because Liquibase's YAML can't
  express one.

The triggering transaction writes one small `ROUND_ADVANCED` event, and `RoundResultsEmailEnqueuer` turns
it into one event per recipient. The first version chose the recipients inside the round transaction,
which added about 50 inserts there and swallowed any failure to select them. Now such a failure is retried
like any other event. One recipient's bad data is logged and skipped, and the rest still get their email.

### The email

The event is written when a round advances, not when it is finalized. Leaderboards count only advanced
rounds, so an email prepared at finalization would have left out the round it was about. The write is in
`RoundAdvancementService.advanceToNextRound`, which both the scheduled and manual paths use.

Recipients are the top 50 by default. The number is configurable because Mailgun's free tier allows 100
emails a day. Users must be verified and not opted out (`t_user.c_results_email_opt_out`). A list of test
accounts in the new `t_app_setting` table is left out of live sends, and `mode: test` sends only to them.
If someone in the top 50 can't be emailed, the next player down takes the place.

The content went through several versions. The final one leads with the sprint best and the season best,
and gives the quarter as a plain rank, because the results page in the app already showed those two
bests. Earlier versions led with the quarter, then hid a section when it repeated the one above it. With
the quarter reduced to a rank, the code that detected repeats was deleted. The season best counts from
round 1 and needs no full-season phase to be configured. Score emoji come from `ScoreTier`, the single
source for score bands. Counting hits by distance moved into the model as
`RoundResult.hitDistribution()`, which replaced a second copy in `api`.

## Task 75: Join reminders and auto-join on round lock

2026-07-26

Two mechanisms reach users who sign up and never submit a table: the app joins them when a round locks,
and before that it sends reminders. Auto-join shipped first, so that reminders would go only to people it
hadn't already covered.

Auto-join runs when a round locks. Waiting for finalization would mean waiting until the round was almost
over. `LOCKED` is computed from the matches and never stored, so there is no moment of writing it to hook
into. `MatchSyncScheduler` checks the status after each successful sync and saves a `ROUND_LOCKED` event
keyed by round, which makes repeated detection harmless, also after a restart. The sync returns the
round's status from the matches it has just loaded, so the scheduler doesn't query them again.

Season, contest and round are resolved once for the batch, through
`CreatePredictionUseCase.resolveJoinContext`. Whether a user has already joined is still checked for each
one, in case they joined in the meantime.

Reminders go out 1, 4 and 11 days after sign-up, and then stop. The next day the count was changed to run
from the user's last visit, because a returning user may have signed up in an earlier season. Reminders
are off by default.

- Each run works out the stage from the dates and picks only the latest one that is due, so no progress is
  stored per user and someone long overdue gets one email and not three.
- If any round-results email went out that day, the whole reminder run is skipped. The two audiences
  don't overlap, but they share the daily sending limit.
- The opt-out is the one used for results emails, treated as a general preference.
- The subject line changes by range of days, so it still makes sense if the stages are reconfigured.

Caching the previous round's rankings was rejected. Standings can be recalculated in the middle of a
batch, and nothing would invalidate the cache.

[Task 80](#task-80-auto-join-when-the-season-starts) changed who gets reminders.

## Task 76: Homepage refresh, About and FAQ

2026-07-26

The homepage was restructured, and `/about` and `/faq` were added as public pages. The structure and some
copy came from a designer's mockup. Its colours and display font were not adopted, and the new pages use
the shared layout with the usual navigation and footer.

- Inter became the font for the whole site, set once in `tailwind.config.js`. The app had used the system
  font until then.
- The preview card in the hero shows the real top five from the previous round's rankings, and visitors
  can tap to swap teams. It reads them through the prediction page's own use case.
- "How It Works" went from five items to three cards. The new feature grid absorbed sections that would
  have repeated it.
- Interactive parts use Alpine, as elsewhere in the app, where the mockup had plain JavaScript.

## Task 77: What-If page

2026-07-29

Signed-in users can enter a score for each match in the open round, press Apply, and see how the
standings and their own table would come out. They can then swap teams freely in a copy of their
prediction. Nothing is written to `SeasonPrediction`, and the cooldown and swap limits don't apply.
Guests are excluded because their table exists only in the browser.

Most of the page reuses existing code:

- The server gives `StandingsCalculator` the finished matches from earlier rounds plus this round's
  matches with the entered scores. The calculator didn't change. A round is open only while none of its
  matches has finished, so the existing query for finished matches returns exactly the earlier rounds.
- The response has the same shape as the maps in `UserPredictionViewData`. The page swaps them in, and
  the existing position and delta code works without changes.
- Unlimited swaps needed one override, `exceedsLimit()`.
- The list of sandbox swaps copies the look of Swap History on My Table. The editable "Changes Made" panel
  was rejected for it.

Postponed, cancelled and suspended matches need no score and count for nothing, and the server rejects a
score for one. The page saves its state in `localStorage` per user and round, with a snapshot of match
statuses. If any status has changed, the whole saved session is discarded, which was preferred to
patching the affected match.

The server checks that the round is open, and the page's own check only affects what is shown. The routes
are `/predictions/user/what-if` for the page and `POST /predictions/user/what-if/compute`.

Copying sandbox swaps into the real table was left out on purpose, so that nothing on this page could
change a real prediction.

## Task 78: What-If saving, sharing and recap

2026-07-31

What-If scores now follow the user between devices, can be shared, and are graded once the round is over.

`t_what_if_prediction` has one row per user and round, unique on the pair and updated on each Apply. The
scores are JSONB in the shape of the compute request, so nothing converts them. Saving is a side effect
of the compute call, so if it fails the user still sees the result. The table has a foreign key to
`t_user`, so `DeleteUserUseCase` deletes these rows too. `GET /predictions/user/what-if/saved` returns
them.

When the page loads, the server's scores win, and the sandbox resets if they differ from the local ones.
Scores are compared match by match, because the server doesn't guarantee an order and comparing JSON
strings would report false differences. If a full set of scores loads with nothing computed, the page
applies them itself. The plan had been to leave that to the user, who then sat on a page that already knew
the answer. Only the Refresh button asks before overwriting local work. At page load there is nothing on
screen yet to weigh the question against.

Past rounds show a recap that grades each guess:

| Guess | Result | Grade |
|---|---|---|
| Win for a side | That side won, by any margin | Win |
| Win for a side | Anything else | Loss |
| Draw | Draw | Win |
| Draw | Either side won by one goal | Draw |
| Draw | Either side won by two or more | Loss |

Only a draw guess can half count, so the page explains the rule in text and not only in a tooltip. The
recap is a card of its own with its own component, `whatIfRecapCard`, which keeps its state out of the
shared prediction component. Swap History moved the other way, into the prediction card. It was kept out
of the fragment for past rounds, because it also has swaps to show for the current round.

What-If had required the season to be in play, which shut it off before the season even when round 1 was
open. It now allows pre-season too, and the error `SeasonNotInPlay` became `SeasonNotOpen` to match.

The page was reworked for touch. The selected team is marked with a blue dot, because a coloured row
clashed with the swap animation. The legend is always visible, since touch screens have no hover. Revert
goes back to the last Apply, and Reset clears every score and swap.

Two front-end rules came out of this work. `x-show` sets an inline style, which Tailwind's responsive
classes can't override, so anything that differs by screen size needs `:class`. Tailwind's `first:`
doesn't match inside `x-for`, because Alpine leaves its `<template>` in place as the first child.

The task also fixed `MatchPersistenceAdapter`, which never loaded a team's `shorterName`, so every team
reached through a match showed its longer name.

[Task 86](tasks-86-91.md#task-86-keep-the-what-if-swaps-you-didnt-submit) later connected sandbox swaps
to the real table.

## Task 79: Logins that survive a deploy

2026-08-01

A deploy no longer signs anyone out. There were three causes, and the third was found only after the
first two fixes had shipped.

### Sessions in memory

Sessions lived in the memory of a single container, so every deploy destroyed them. `spring-session-jdbc`
now keeps them in Postgres. Liquibase creates the tables from the schema that ships with the library, and
the library's own table creation is turned off.

### Parallel requests wiped the tokens

Spring replaces the remember-me token each time it is used, and treats an old token as a stolen one.
Static files go through the security filters too, because `permitAll` skips the authorization check and
not the filters. This is what the first page load after a deploy did before the fix:

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as App
    participant D as persistent_logins
    par Same page load
        B->>S: Page, token 1
    and
        B->>S: Stylesheet, token 1
    end
    S->>D: Page: token 1 matches, store token 2
    S-->>B: Cookie with token 2
    S->>D: Stylesheet: token 1 is not token 2
    Note over S: Looks like theft
    S->>D: Delete all of this user's tokens
    S-->>B: Clear the cookie
    Note over B,D: Signed out on every device
```

`QuietRememberMeServices` had been added earlier to keep the theft exception from reaching users. It wraps
the service from outside, so the tokens were already gone by the time it caught anything.

`RaceTolerantPersistentTokenRememberMeServices` accepts an old token if the stored one was last used
within the past 60 seconds. It leaves the store alone and sends the current cookie again. Outside that
window, Spring's theft handling is unchanged. The time comes from the `last_used` column that Spring
already keeps. A lock or a counter would have needed state shared between requests.

### Automatic sign-in never matched

Automatic sign-in was being rejected every time. `SecurityConfig` set no key on the remember-me
configurer. Spring can infer the key only from its own service class, and here that class was wrapped in
`QuietRememberMeServices`. It fell back to a random key at each startup, so no token ever matched, and
the rejection also cleared the cookie. Persistent sessions hid this on desktop. Mobile browsers dropped
the session cookie and showed it.

Setting `.key(...)` fixed it. Removing the wrapper would have worked too, but it still keeps the theft
exception off the user's screen, and an explicit key survives the next wrapper. Each class was correct in
isolation, so the regression test inspects the assembled filter chain.

### How long a login lasts

Three lifetimes now apply:

| Layer | Lifetime | Extended by use |
|---|---|---|
| `SESSION` cookie | 1 day | no |
| Session row in Postgres | 1 day | yes |
| Remember-me cookie | 60 days | yes |

Remember-me decides how long someone stays signed in, and the session saves replacing the token on every
visit. It was raised from 14 days, because in an app that runs for a whole season a three-week break is
normal. The age is measured from the token's last use, so existing logins got the longer limit without
signing in again.

The `SESSION` cookie is persistent because mobile browsers drop session-only cookies. It stays at one day
because the session row expires after a day without use anyway, and a longer cookie would only point at a
row that is gone.

`WebUserDetails.serialVersionUID` is pinned to the value the JVM was already deriving. The class is
stored in sessions, and the usual `1L` would have invalidated all of them.

Compose reads the key as `${REMEMBER_ME_KEY:?...}`, so a deploy with no key stops before the running
containers are taken down. With a plain `${REMEMBER_ME_KEY}`, Compose would pass an empty string, Spring
would take that as the value instead of the default, and the new container would fail to start.

## Task 80: Auto-join when the season starts

2026-08-02

When a season goes into play, users without a table who have opened the app since pre-season began are
given one, followed by a welcome email. Auto-join on round lock covered only accounts created since
pre-season opened. A returning player from an earlier season never qualified, and had no table in the
first round.

### Who is included

The cohort is everyone seen since `season.preSeasonOpensAt`, measured as `COALESCE(last_login_at,
update_date)`. A rolling window such as "the last 30 days" has nothing to do with the season. Join
reminders had that flaw and moved to the same anchor. They also stop one day before predictions open, so
that nobody is told to set a table hours before being told it is set, and skip any day on which welcome
emails were queued. Reminders have no later cut-off, because someone who signs up mid-season still needs
them.

The query that gives people a table ignores email preferences. The query that emails them requires a
verified address and no opt-out.

### What the user gets

The row matches a pre-season registration of the default table, because that is what the user would have
had by submitting it themselves. On the next visit they go through the usual pre-season merge. Joining
them the way round lock does would have cost them most of their swaps:

| | Joined at round lock | Joined when the season starts |
|---|---|---|
| `atRoundNumber` | the round joined | 0 |
| `initialRankings` | empty | set |
| Swaps on the next visit | one or two | up to five |
| Table made as a guest | lost | imported |

`initialRankings` marks the row as a pre-season registration, and the merge fails without it.
`autoRegisterDefaultTable` skips the join check, because that check closes at the moment the season
starts.

Auto-join runs only while round 1 is current and open. Scoring happens at finalization, so a round-0 row
created after round 1 locked could get a wrong result or none. Both conditions are needed: a late run
could find round 5 open, or round 1 current but locked. If the job runs late it does nothing, and
auto-join at round lock picks up the users who signed up since pre-season opened.

### How it runs

Three outbox events take the season start to tables and then to emails:

```mermaid
flowchart TD
    A(In play, round 1 open?) -->|No| W[Check again in 15 minutes]
    A -->|Yes| E1[SEASON_IN_PLAY, once per season]
    E1 --> B(Seen since pre-season, no table?)
    B -->|Yes| T[Round-0 default table]
    B -->|No| F
    T --> F[SEASON_WELCOME_FANOUT, same transaction]
    F --> C(Round-0 table, can be emailed?)
    C -->|Yes| M[SEASON_WELCOME, sends the email]
    C -->|No| N[No email]
```

Whether a season is in play is computed from its dates and never stored, so there is no change to hook
into. `SeasonInPlayJob` polls, and the event's idempotency key makes it fire once per season.

The welcome email goes to everyone with a round-0 table, including those who registered themselves,
because all of them still have swaps to use. The middle event is worth having because it reads rows the
first one writes, so a failure to select recipients can't undo the joins. It is saved in the same
transaction as the joins, since saving it afterwards could lose it. The gap between the two is harmless,
because no new round-0 row can appear once the season is in play. `AUTO_JOIN_ENABLED` turns the job off,
and so does the global scheduling switch.

### Fixes along the way

- One event that failed with a database error could strand the rest of its batch. The relay now catches
  errors for each event, and records the failure after the broken transaction has rolled back. That is why
  `recordFailure` must not be `@Transactional` and is called from the relay.
- Catching every exception for each user hid database errors and blamed the users who came after.
  Database errors now stop the batch. The code catches both jOOQ's and Spring's `DataAccessException`,
  which share no parent type. A transaction for each user was rejected, because the joins and the event
  that follows them must be saved together.
- `RoundSupport.resolveJoinEligibilityStatus` is now the one answer to whether someone can still enter a
  round. `resolveStatus` reports a finalized round as open when its matches aren't loaded. It was left as
  it is, because its other callers want the status that the matches give.
- The opening swap window was offered in the round a user had just joined, on top of their sign-up swaps.
  It is now only for the round a table is carried into, so the check also compares `atRoundNumber` with
  the current round. `openingCommittedRound` alone can't tell, because 0 also describes someone who
  joined last round and is owed the window. An opening swap on a round-0 row returns
  `PreSeasonMergeRequired` (409), because letting it through lost the user the merge and its larger
  allowance.
- Sorting teams by position was repeated in several places and became `TeamRank.inPositionOrder`. A swap
  exchanges position values and leaves the list order alone. The method isn't on `SeasonPrediction`,
  because most callers hold only a list.

## Task 81: Emails for a top-three finish

2026-08-03

Players who finish a sprint, quarter or season in the top three get an email. Until then nothing marked
the end of any of them.

- One email covers every segment that closed at that round. In the Premier League calendar every quarter
  ends together with a sprint, so finishing well in both is presented as one achievement.
- Only closed segments appear. A "quarter so far" rank would mislead anyone who joined midway through it.
- It goes to exactly the top three. If second place has opted out, nobody takes the slot, because fourth
  place is still fourth. The round-results email does pass slots down, since there the number only sets
  how many people receive it.
- The subject and the leaderboard link come from the largest segment.
- Placements are merged by user id and not by `User` object. Each segment's leaderboard is read
  separately, so one person arrives as two objects. They are equal only because `User` is a Lombok
  `@Value`. Without that, a map keyed by `User` would produce two events for one person, and the shared
  idempotency key would drop the second.

Sprint and quarter emails hang off the existing `ROUND_ADVANCED` event. A separate "segment ended" event
was rejected, because whether a round closes a segment can be read from configuration. The middle event in
[Task 80](#task-80-auto-join-when-the-season-starts) reads rows that the first one wrote, and here nothing
is written. A third trigger for the same emails would be the time to reconsider.

The season has its own event, because an admin completes it separately, after the last round. The
idempotency key therefore includes the scope. Keyed by round alone, the season email would have matched
the one for round 38 and been dropped.

`OutboxEvent.createAvailableAt` was added for delayed delivery. The relay already claimed only events
whose `c_available_at` had passed, so a delay needed no extra event. These emails go a day after the
round results, and the season email an hour after completion, because it has nothing to be spaced from.
Ranks are read when the segment closes and not when the email goes out. They are final by then, and a
broken query shows up at once.

The task also changed two other things:

- Every email had been HTML only, which hurts deliverability. A text version was already being rendered,
  but `EmailProvider` had no parameter for it. It now takes the whole `EmailContent` and sends a
  plain-text alternative. Another `String` parameter was rejected, because two neighbouring strings can
  be swapped without the compiler noticing.
- `/my-table/what-if` gives the What-If page an address that emails can link to, starting with the welcome
  email. Inside the app the page is swapped in without changing the URL. Guests are redirected to
  `/my-table`.

## Task 82: Season dates take a clock

2026-08-05

The `Season` predicates, such as `isInPlay` and `isPreSeason`, now take an `Instant`. They used to read
the wall clock, so cases at a date boundary couldn't be tested. The versions without an argument were
removed, because nothing would have pushed callers off them. Types in `model` take an `Instant`, and
beans in `api` use the injected `Clock`.

Dates are now read in UTC instead of the JVM's zone. That changes nothing on the server, which runs in
UTC, but it broke tests for three hours a day on a machine at UTC+3, where fixtures built with
`LocalDate.now()` described a different day from the one the code saw. Fixtures now take their dates from
`TestClock`, and `TestCalendar` holds the shared season calendar.

`MatchSyncIntegrationTest` kept the system time zone for a while. It checks the sync window, which
`SyncMatchesUseCase` still built from a bare `LocalDate.now()`, so moving the test to UTC broke it. Once
the use case took the clock and read dates in UTC, the exception was removed.

Mocked clocks were replaced with `Clock.fixed`. An unstubbed mock returns a null instant, which started to
matter when the predicates read the clock on paths that used to return early.

A new test walks a season through its calendar and pins two facts:

- `preSeasonOpensAt` has two meanings, because the same instant is set on both seasons. On the outgoing
  season it means "promote my successor now", and on the incoming one "my pre-season has opened".
- A season marked complete just after its last match is `INACTIVE`. It becomes `OFF_SEASON` only when an
  admin moves `preSeasonOpensAt` forward.

Logout now clears the `SESSION` cookie. It had still named `JSESSIONID`, which stopped being the cookie's
name in [Task 79](#task-79-logins-that-survive-a-deploy). The `remember-me` cookie in the same call was
right and stayed. Code comments that pointed at task files were rewritten to give the reason itself.

The invitation in [Task 83](#task-83-design-for-a-pre-season-invitation) was split out of this task.

## Task 83: Design for a pre-season invitation

2026-08-06

This task produced a design, and the email wasn't built. It was to invite last season's players who
hadn't opened the app since pre-season began. After [Task 80](#task-80-auto-join-when-the-season-starts),
both reminders and auto-join leave that group out.

- The audience was verified users who hadn't opted out, had a prediction for the previous season and none
  for the new one, and were last seen at or before `preSeasonOpensAt`.
- Reminders use the same expression and date with "after", so nobody could be in both groups. An earlier
  draft had each job skip its run on days the other had sent. That was rejected, because it would have
  delayed reminders to prevent an overlap that couldn't happen. The argument holds only while both queries
  measure the same thing, `COALESCE(last_login_at, update_date)`.
- A polling job would write one event per user directly, with no middle event. The keys are per user, so
  running it again costs nothing, and a player who verified their address partway through pre-season would
  be picked up on the next run.
- The previous season would come from `Competition.getFormerSeasonId()`, falling back to date order. Only
  the production profile sets that id, so development and tests need the fallback.
- It would be off by default.

## Task 84: The remaining clock reads

2026-08-08

The last decisions that read the wall clock now take a time: expiry of password reset and email
verification tokens, the resend cooldown, and the check for whether a user can swap. As in
[Task 82](#task-82-season-dates-take-a-clock), the versions without an argument were removed.

The exact boundaries could then be tested for the first time. A token is still valid at the instant it
expires, and a resend is allowed at the instant the cooldown ends. The password reset flow gained the
tests it lacked, including that an unknown address and a failed send both look like success to the person
asking.

`MatchSyncScheduler` still reads the real time when it schedules its next run. That instant goes straight
to a real-time `TaskScheduler`, so a frozen clock would schedule the next sync months away. Timestamps
kept only as a record don't justify adding a clock to a class, but use one that is already there.

`SwapCooldown.getNextSwapTime` was reachable only from an unused method, and both were deleted.

The task also replaced hardcoded season labels across the tests, and then reverted that. The tests
passed, but the change found no bugs, and it made more integration tests share one season slug in one
database, where the slug is unique. The only failures along the way came from fixtures that were half
converted. A season appears in three forms: the slug `2026-27`, the name `2026/27`, and the shorthand
`2627` in public URLs and emails. Converting only some of them in a fixture is worse than converting
none.

## Task 85: Final Table Predictor

2026-08-09

`/final-table` is a second game: one prediction of the final league table, locked when the season kicks
off and scored when it ends. Any signed-in user can play, without joining the main contest. Guests see a
teaser page, because the game is also a way into the site.

### Rules

A table goes through three states:

```mermaid
stateDiagram-v2
    [*] --> Open
    Open --> Open: Save swaps
    Open --> Locked: Round 1 stops being open
    Locked --> Revealed: Season ends, row scored
    Locked --> Locked: Scoring this row failed
    Revealed --> Revealed: Admin recomputes
```

- Swaps are unlimited until the lock.
- The score is the usual distance score plus 10 points for each team in exactly the right place. A bonus
  for picking the champion was added the same day.
- Ties on score go to the player with more teams in exactly the right place, and then to the table
  settled earliest. Counting swaps, as the main game does, would punish the exploration that this game
  invites. The creation date only keeps the order stable between pages, and a tie on everything else is
  shown as a tie.

### Data

Predictions have their own table, `t_final_table_prediction`, unique by user and season. Sharing
`SeasonPrediction` was rejected. Its round columns mean nothing here, and side-game branches would have
ended up inside `MakeSwapUseCase` and `FinalizeRoundUseCase`. One of those columns, `atRoundNumber`, had
already been mistaken for the round a user joined in. The game shares `TeamRank`, `SwapChange` and
`applySwap`. It is scored only once, so the result sits in nullable columns on the same row. Swaps are a
flat list, where the main game groups them by round.

`c_settled_at` starts as the creation date and moves forward with each saved batch of swaps. It is never
null, because a player who accepts the default table settled on it when they entered. A nullable "last
swap" column would have needed a `COALESCE` in the leaderboard's sort, which the index on score, exact
places and settled time couldn't serve. Only `FinalTablePrediction.addSwap` changes it, together with the
swaps and their count.

### Saving

The browser sends its swaps and the order it expects. The server replays the swaps and returns 409
`OutOfSync` if the result differs, so an edit from an old tab can't overwrite newer work. The expected
order is only a check, and the swaps are what gets saved. Replaying them also gives a real history, and a
settled time from the server's clock.

An empty batch is accepted on the first save, which is how a player accepts the default table. After that
it is a 400, because it can only be a double submit or a bug. The check asks whether the row exists and
not whether it has swaps. A save after the lock returns 403, also for someone who has no table yet.

The lock is computed: entry is open while round 1 is open and the season isn't complete. A stored flag
could disagree with the round it describes. It uses `resolveJoinEligibilityStatus` from
[Task 80](#task-80-auto-join-when-the-season-starts), so a finalized round 1 can't read as open. There is
no separate check that the season is in play, because it would report a completed season as "not in play"
when the table is just locked.

### Scoring

`CompleteSeasonUseCase` triggers the scoring. Finalizing the last round was rejected as the trigger, for
three reasons:

- It can run more than once, so it doesn't mark the end of a season.
- The match sync starts it, so a bug in this game would sit in the path that scores the main one.
- The season isn't over at that point. Completing it also requires every round to be finalized and
  advanced.

The `SEASON_COMPLETED` outbox event wasn't used either. The relay delivers it later, and scoring in the
same transaction means the results exist as soon as the season is complete. A failure is logged and never
blocks completing the season, and an admin can recompute at `/admin/final-table/recompute`.

`FinalTableScorer` wraps `ScoringEngine` and adds the bonuses, so the main game's scoring didn't change.
`calculateScore` throws when a predicted team is missing from the standings, or when the distances add up
to more than the season's maximum. Scoring therefore catches errors for each row, so that one bad row
can't fail the whole season. A row that failed stays locked until a recompute scores it.

A result counts as revealed once the row has been scored. Going by the season's completion instead would
have shown an empty result if scoring had failed. With that rule, a development-only endpoint can score
against the current standings and every page shows its end-of-season form, so those pages didn't have to
wait until May to be seen. The endpoint doesn't exist under the production profile, and is off by default
elsewhere. The standings to score against are always named by the caller, with no default, so that
provisional scores can't end up in a completed season by accident.

The leaderboard has its own query, because the main one is built around contests, phases and rounds.

### Pages

- The editable table is rendered by Alpine, because a swap reorders the rows in place. The result table
  is rendered by the server. The tap-to-swap behaviour is a small shared helper. Reusing the whole
  `predictionPage` component would have brought cooldowns and round navigation with it.
- After the first save, Save is enabled only when the table differs from the last saved one. Swapping two
  teams and back would otherwise move the settled time for no change.
- The leaderboard is at `/final-table/leaderboard`, and each player has a public page at
  `/final-table/u/{publicId}/{seasonShorthand}`.
- The share card is drawn on a canvas in the browser. It has no club crests, because images from another
  site make the canvas impossible to export.
- There is no swap history, because there is no limit for it to explain.
- Guests see the link in the main navigation only while entry is open, so that nobody is invited into a
  game they can't join. Signed-in users find it in the More menu.

### Changes after first use

- Between the lock and the end of the season, each row shows the team's current position and whether it
  is above or below the prediction. No score or total is shown, because that is what the end of the
  season reveals. This is a separate read that saves nothing. Scoring against current standings would
  have written provisional results and revealed them to everyone. The live view must not reuse
  `calculateScore` either, because partial standings in mid-season can push the distances over the
  maximum, and it throws. Live positions are left out of the public page.
- The share card carries the player's display name and the time they settled, taken from the server's
  clock, so that a card can be checked. It shows the date and the time, because that time breaks ties. If
  there is no display name, the wording is generic. The app's usual fallback is the email address, which
  doesn't belong on an image made for posting. Names are cleaned when read, because a stricter rule at
  sign-up wouldn't fix existing ones, and a canvas paints whatever text it is given.
- My Table links to the game beside What-If while entry is open. It was not promoted in the navigation
  for signed-in users, because it is a side game. An earlier link in the pre-season banner was dropped,
  because that banner disappears when predictions open, just before the lock.
- The FAQ explains the scoring without assuming the reader knows the main game, because a guest can start
  with this one. The page says "season kickoff" and not "gameweek 1" for the same reason.

Limiting entry to players in the main contest was considered and rejected. The worry was having two kinds
of player, and that impression came from where the link sat. It would also have tied the game to contest
entries, which it doesn't use anywhere. Limits on saving and sharing were rejected too. The card is drawn
in the browser, so there is no request to limit.
