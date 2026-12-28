# Background Jobs

How scheduled work is written, guarded, and monitored in this repo. Read this before adding a
`@Scheduled` method — several of the rules here are enforced only by a comment or a convention, and
the one that was not written down is what caused the outage described at the bottom.

## The job table

| Job | Trigger | Heartbeat | Declared max interval |
|---|---|---|---|
| `MatchSyncScheduler` | self-armed chain | `matchSync` | 30h |
| `OutboxRelayJob#relay` | `fixedDelay` 15s | `outboxRelay` | 5m |
| `OutboxRelayJob#recoverStuckProcessing` | `fixedDelay` 5m | — | covered by `relay` |
| `SeasonActivationJob` | `fixedDelay` 15m | `seasonActivation` | 45m |
| `SeasonInPlayJob` | `fixedDelay` 15m | `seasonInPlay` | 45m |
| `MatchdayAdvancementScheduler` | cron 06:00 | `matchdayAdvancement` | 26h |
| `JoinReminderJob` | cron 09:00 | `joinReminder` | 26h |
| `EmailVerificationTokenCleanupJob` | cron 02:00 | — | low stakes |
| `PasswordResetTokenCleanupJob` | cron 02:00 | — | low stakes |
| `RoundAdvancementService` | one-shot, DB-backed | — | see below |

"Declared max interval" is the longest **legitimate** gap, not the nominal schedule. Match sync
polls every 6h normally but legitimately backs off to 24h when a season is complete, so it declares
30h. `JobHeartbeat` then adds grace on top: `max(interval × 1.5, interval + 5m)`.

Jobs without a heartbeat are a deliberate choice, recorded in `ScheduledJobRegistryTest`'s
`KNOWN_UNMONITORED` map with the reason. The two cleanup jobs are already guarded with Sentry and
their failure means slow bloat on tables of daily-expiring rows — cheaper than an alert path that
will eventually false-fire.

## Rules for a new job

1. **Prefer `@Scheduled(fixedDelay)` or `@Scheduled(cron)`.** Spring re-queues these for you, so
   they cannot stop on their own.
2. **Never hand-roll a self-rescheduling chain.** If you think you need one, read the incident
   below first. `ManualSchedulingAuditTest` pins the two classes allowed to do it.
3. **Guard the whole body.** Use `ScheduledJobRunner.runSafely` (pings a heartbeat) or
   `runGuarded` (no heartbeat). An exception escaping to the pool reaches only the last-resort
   handler in `SchedulingConfig`.
4. **Declare a heartbeat, or declare that you are not.** `ScheduledJobRegistryTest` fails the build
   until you do one or the other.
5. **Use `Sentry.captureException` explicitly.** See the trap below.
6. **`@ConditionalOnProperty` with `matchIfMissing = true`** unless the job must be opt-in. Note the
   trade-off in "Known gaps".

## Trap: `log.error` does not reach Sentry from `scheduling`

`logback-spring.xml` declares `com.ligitabl.app.scheduling` with `additivity="false"`, listing only
the Console and Logtail appenders. `sentry-logback` auto-attaches its appender at **root**, which
that logger bypasses.

So inside `scheduling`, `log.error(...)` alone reaches Console and Better Stack but **never
Sentry**. Every failure path needs an explicit `Sentry.captureException(e)`. This silently
de-instrumented five failure paths across four files before it was found.

The outbox enqueuers used to live under a second logger like this (`notification.outbox`). They're
now use cases in `usecase/notification/…` and log through root, so their errors reach Sentry, but
their INFO lines no longer ship to Better Stack. Keep job bodies in use cases and this trap stays
confined to the thin triggers.

## Trap: the watchdog must not be a `HealthIndicator`

`JobWatchdog` alerts and nothing more. Making it a `HealthIndicator` would aggregate it into
`/actuator/health`, which is what the container healthcheck polls — so a stalled background job
would restart-loop a container that is otherwise serving users perfectly well.

A stalled job is an alert, not an outage. Recovery stays a human decision.

## Monitoring

Three layers, because none is sufficient alone:

1. **Sentry** — catches a job that throws.
2. **`JobWatchdog`** — catches a job that goes quiet without throwing. Scans every 5 min, alerts via
   Slack + admin email with a 6h per-job cooldown, reset on the next successful run.
3. **Better Stack absence alerts** — the only layer that survives the JVM dying. Configured in their
   UI, not in this repo:
   - no `Next sync scheduled for` in **36h** → match sync is stalled
   - no `[JOB_HEARTBEAT_SUMMARY]` in **30min** → the watchdog itself is dead

⚠️ Better Stack shipping depends on `LOGTAIL_TOKEN` being set on the server.
`application-prod.yml` defaults it to empty, so log shipping is silently a no-op if it is missing.
Confirm logs are arriving before relying on either rule.

Scheduling logs ship at **INFO** (root ships at WARN), which is what makes absence alerting on an
INFO heartbeat line possible.

### Turning alerting off

`JOB_WATCHDOG_ENABLED`, `SLACK_NOTIFICATIONS_ENABLED` and `JOIN_REMINDER_ENABLED` are GitHub Actions
**variables** (Settings → Secrets and variables → Actions → Variables), read by `deploy.yml` when it
writes `.env.prod`. Set one to `false` there — the value is bare, no quotes — and redeploy; no commit
needed.

All three default to `true` when the variable is absent, so an unset, empty or misspelled variable
leaves the feature **on** rather than silently off. That direction is deliberate: a typo that
disables alerting is the failure mode this whole document exists because of.

Leave the variables absent in the normal case. Anything present in that UI then means someone
deliberately turned a feature off.

For an emergency switch-off without a deploy, edit `.env.prod` on the server and
`docker compose ... up -d`. That lasts only until the next deploy, which rewrites the file.

## The incident this came from

On **2026-09-06 17:30:29** match sync stopped and stayed stopped for five days. Found by noticing
the `pl-admin` Slack channel had gone quiet — not by any alarm.

`MatchSyncScheduler` re-arms itself. When all matches completed, `SyncFrequencyCalculator` returned
`Duration.ZERO`, so the next run was scheduled at the *same instant*; it fired on another pool
thread while the current run was still inside `result.fold(...)`, hit the `if (running)` guard, and
**returned without re-arming**. The original run then cleared `running`, but the only queued task had
already discarded itself. The chain was orphaned permanently — only a restart recovered it.

Nothing noticed because the pool's `ErrorHandler` wrote to `System.err` (reaching neither Logback nor
Sentry), nothing asserted "a sync should have happened by now", and the healthcheck only tested
Tomcat, which was serving pages fine the whole time.

The rest of that work is in [Task 89](history/tasks-86-91.md#task-89-match-sync-stopped-and-nothing-noticed).

Regression guards: `MatchSyncSchedulerTest#reentrantSkip_stillSchedulesNextSync` (behavioural),
`ManualSchedulingAuditTest` (stops a third self-arming site appearing unexamined).

## The stale-feed incident (2026-10-24)

The sync loop was healthy all day, but football-data never reported that day's four matches as
in play. At ~20:00 UTC it briefly reported them FINISHED with scores, then flipped them back to
`TIMED` with null scores. The sync copied both: the matches went FINISHED and then back to SCHEDULED,
keeping the scores (null scores are skipped). It kept polling every minute, posting a Slack cadence
message each time, until someone noticed.

Guards added:

- `MatchUpdateHelper` ignores FINISHED → SCHEDULED/LIVE from the API (reported once per match to
  Sentry). Score corrections while the API still says FINISHED are still applied.
- `SyncFrequencyCalculator` puts a past-kickoff match in the `OVERDUE` phase (1 min, notifies once on
  entry), and in `STALE` after 3h (15 min). Entering `STALE` sends a red alert (Slack + email):
  "Match data feed looks stale".
- When the overdue kickoff was on an earlier day, the sync fetches from that date (it used to fetch
  TODAY only, so such a match could never update).

**Recovery when the feed is stale:** enter the result through the match admin (transition to FINISHED
with a score). Outside setup mode this now recalculates standings from that match's round to the
current round. The guard stops the next sync reverting it. If the API later reports a different
FINISHED score, that score wins and standings recalculate.

## Known gaps

- **A job silently disabled by an unset env var is not detected.** `JoinReminderJob` has
  `havingValue="true"` with no `matchIfMissing`, and `JOIN_REMINDER_ENABLED` defaults to `false` in
  `application.yml` and `docker-compose.prod.yml`. It runs in production only because `deploy.yml`
  writes `true` to `.env.prod`. If that line went missing, the bean would vanish with no log line.
  `JobHeartbeat` correctly does not alert on a job that never registered (a deliberately disabled job
  is not a sick job), which leaves "disabled by accident" as a separate question. A `@SpringBootTest`
  wiring assertion was considered and skipped: it needs a distinct Spring context, and
  `AbstractPostgresIT` documents the connection pressure that caused.
- **The deploy check stops at the health endpoint.** `deploy.yml` fails when the app never becomes
  healthy, but it doesn't check that jobs are registered or that any page works.
