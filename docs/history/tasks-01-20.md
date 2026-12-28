# Tasks 1–20

2025-11-30 to 2026-01-04. Next: [Tasks 21–42](tasks-21-42.md). Index: [README](README.md).

These tasks built the base of the project: the competition, season, round and match model, the jOOQ
repositories, seeding, the football-data.org importer, sign-in and roles, contests, the prediction
tables, and the first leaderboard and registration use cases. The web pages came later.

## Task 1: Read competitions

2025-11-30

`GET /api/competitions` returns all competitions, without paging, and `GET /api/competitions/{slug}`
returns one or a 404. `CompetitionSlug`, `CompetitionRepo` and the handlers copied the pattern already
used for teams. The active season was left out until `Season` existed.

The task also set the use-case layout. Each use case gets its own package holding its query or command,
its controller and any DTO only it uses. Anything that can fail returns the project's own `Either`, and
the controller turns a `Left` into an HTTP status. Each use case was an interface with a separate
handler class until 2026-01-04, when the two were merged into one `*UseCase` class.

## Task 2: Seasons and rounds in the model

2025-11-30

Added `Season`, `Round` and two value objects, with read-only endpoints for seasons:

- `RoundSpan { from, to }` is a range of rounds, counted from 1 and inclusive, such as a quarter of the
  season.
- `TeamRank { code, position }` is one team's place in a ranking. Standings and predictions are built
  from it.
- `GET /api/competitions/{competitionSlug}/seasons` lists seasons, and adding `/{seasonSlug}` returns
  one. The plan had the list at `/api/seasons`.

`Season` had a current round from the start, but nothing calculated it yet.

## Task 3: Read rounds

2025-11-30

Added `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds`, and the same path with
`/{position}` for a single round. Both look up the competition, then the season, then the rounds, and
return a 404 if any of them is missing. Validation runs first, so an invalid request never reaches a
repository.

## Task 4: jOOQ repositories for competitions, seasons and rounds

2025-12-12

Replaced the stubbed repositories with `CompetitionPersistenceAdapter`, `SeasonPersistenceAdapter` and
`RoundPersistenceAdapter`, and added tests that call the endpoints against a real database. Each adapter
keeps its record-to-domain mapping in one private `RecordMapper`, as `TeamPersistenceAdapter` did. The
adapters are created in `RepositoryConfig`, and the rest of `api` uses only the repository interfaces.

## Task 5: Foreign key names, JSONB mapping and database tests

2025-12-12

Foreign key columns were renamed to start with `fk_`, such as `fk_active_season_id` on `t_competition`
and `fk_season_id` on `t_round`. Two JSONB columns were added: `c_phases` on `t_competition`, holding
`RoundSpan` values, and `c_teams` on `t_season`, holding `TeamRank` values. Wrong indentation under
`addForeignKeyConstraint` in the changelogs had been breaking Liquibase parsing without an error, and
was fixed.

The adapters map JSONB with Jackson, so raw JSON never reaches the API layer. The value objects are
Lombok builders marked `@Jacksonized`, which lets Jackson build them without a no-argument constructor.

`PostgresContainerConfig` changed from an abstract base class to a `@TestConfiguration` that tests
import. The Makefile gained separate targets for fast API tests and database tests, and
`make model-codegen-local`, which starts the database, migrates it and generates the jOOQ classes.

## Task 6: Seed the reference data

2025-12-13

A new Spring Boot module, `seed`, fills a freshly migrated database with competitions, seasons, rounds
and teams from YAML files. `make db-seed` runs it.

Seeding can be repeated safely. Primary keys are random UUIDs, and each insert uses
`ON CONFLICT DO NOTHING` on a natural key: the slug for a competition or season, and the season plus
position for a round. The round file gives a count and a name pattern, and the seeder expands it into
one row per round.

The module doesn't run Liquibase unless `SEED_RUN_LIQUIBASE` is set, because a normal run expects a
migrated database. Its tests set it.

`DefaultsSeeder` picked each competition's latest season by start date as the active one.
[Task 14](#task-14-contests-default-season-and-first-standings) replaced that rule.

## Task 7: Matches by round

2025-12-13

Added `Match`, `Score`, `MatchStatus` and the `t_match` table, with two endpoints:

- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds/{position}/matches`
- `GET /api/rounds/default/matches`, which goes from the default competition to its active season, then
  to that season's current round. Later "default" endpoints follow the same path.

The statuses were `SCHEDULED`, `FINISHED`, `POSTPONED`, `CANCELLED` and `ABANDONED`. A match stores both
its round and its `matchday`. They usually agree, but a rescheduled match keeps its original matchday
when it moves to another round.

jOOQ code generation became opt-in through the `with-jooq` Maven profile. Ordinary builds reuse the
classes that were generated last, and only a schema change needs a new run.

## Task 8: Demo league, and matches identified by slug

2025-12-13

Seeding was split into reference data (`main.yaml`) and a demo competition, "What Premier League"
(`demo-main.yaml`). The demo has 20 teams and a full season of 38 rounds and 380 matches. Its schedule
is a double round-robin made with the circle method, with home and away swapped in the second half.
`make dev-reset-all` rebuilds the database and seeds both.

`Match.name` was removed. A match is identified by its slug,
`<season-slug>-md<matchday>-<home-tla>-<away-tla>`.

## Task 9: Import matches from football-data.org

2025-12-14

`make import-pl` imports the real Premier League fixtures on top of the seeded data. It starts the API
without a web server and with `workflow.run=true`. `ImportWorkflowRunner` then runs the import and exits
with 0 or 1.

The importer never creates seasons or teams. It finds them by `clientId`, the football-data.org id that
seeding stores, and throws an error when one is missing instead of guessing. Seeding therefore has to
run first. Matches are updated or created by their external id, so the import can be repeated.

`MatchEnricher` was added for the match endpoints. It loads all the teams for a list of matches in one
query instead of one query per match.

This importer was removed on 2025-12-28 and rebuilt in
[Task 18](#task-18-rebuild-the-match-importer).

## Task 10: Standings model

2025-12-20

Added `Standings`, which calculates a league table and stores it as JSONB in `t_standings`, one row per
season and round. Each `StandingsTeamRank` holds a `TeamRank` with the team's played, won, drawn, lost,
points and goal figures. The ranking rules are pluggable strategies and include the Premier League
tie-breaks. A use case and endpoints were left for later.

## Task 11: Initial rankings on the season

2025-12-21

A season now defines the table it starts from. `t_season.c_teams` was renamed to `c_initial_rankings`,
and `c_completed`, `c_total_teams` and `c_max_hit_points` were added. Two values follow from the number
of teams:

- Rounds: `2 × (totalTeams − 1)`, which is 38 for 20 teams.
- Maximum hit points: `2 × (totalTeams / 2)²`, which is 200 for 20 teams.

The demo competition dropped its own team file and uses the real team list. Demo matches got random
scores for finished rounds, and weekend kickoffs that are never before the season starts.

## Task 12: Sign-in with JWT or Basic auth

2025-12-22

Added users and two ways to authenticate. A JWT Bearer token is the main one. HTTP Basic, checked against
the stored BCrypt hash, was kept for `curl` and scripts. If a request carries both, the Bearer token is
used.

- `POST /auth/login` returns `{ accessToken, user }`.
- `GET /api/me` returns the signed-in user.

The plan had these at `/api/auth/login` and `/api/auth/me`. `UseCaseError` gained variants for 401 and
403. Business rules about who may do something belong in the use case, and route rules only cover broad
cases such as admin-only paths.

OAuth, single sign-on and a permissions engine were out of scope. Google sign-in came in
[Task 38](tasks-21-42.md).

## Task 13: Roles

2025-12-22 to 2025-12-23

Users have a set of roles, `PLAYER` and `ADMIN`, stored in `t_user_role`. The JWT carries them in a
`roles` claim, and a filter maps each one to a Spring `ROLE_` authority. `/api/admin/**` needs `ADMIN`,
`/api/player/**` needs `PLAYER`, and `@PreAuthorize` works on methods.

`t_user` gained `c_email_verified` and `c_public_id`, a short id that is safe to use in URLs and separate
from the primary key.

The plan was not to seed users, and the existing user seeder was deleted. A small `users.yaml` came back
the next day, because the scripted sign-in test needs known accounts. The `seed` tests moved to their own
Testcontainers database, since sharing the local one caused Liquibase checksum mismatches.

## Task 14: Contests, default season and first standings

2025-12-23

A freshly seeded database now has something to show: a chosen active season, a main contest and a table
for round 1.

- `Contest` covers a range of rounds in a season and can be private, with a join code. Only the model and
  the `t_contest` table were added. Joining by code and mini leagues came in
  [Task 51](tasks-43-64.md).
- `ContestSeeder` creates one public main contest that spans the active season, and stores its id in
  `t_season.fk_main_contest_id`.
- `StandingsSeeder` creates the round 1 table from the season's `initialRankings`, with every figure at
  zero. `Standings` gained `finalised` and `finalisedAt`.
- `defaults.yaml` names the active competition and season by slug, and round 1 becomes the current round.
  The old rule, latest season by date, wasn't reliable once there was more than one season.

Seeding became strict, so mistakes stop the run instead of being skipped. An `include:` that points to a
missing file fails, and so do unknown defaults and old key names. `initialRankings` must have one entry
per team, cover positions 1 to `totalTeams` with no gaps or repeats, and use team codes that exist.

Scripts that wipe the database use `.env.test`, which has its own database name and port, and never fall
back to `.env`.

## Task 15: Round status and prediction tables

2025-12-23

Added the schema and domain types for predictions. Repositories and use cases followed in
[Task 16](#task-16-seed-a-season-join-a-contest-make-a-swap).

`t_round` gained `c_status`, one of `OPEN`, `LOCKED` or `FINALISED`, with existing rows set to `OPEN`.
The list grew to five states in [Tasks 28 and 42](tasks-21-42.md). `t_match` gained `c_was_postponed` and
`c_was_suspended`, which record that it happened even after the match status changes.

| Table | Holds | Unique per |
|---|---|---|
| `t_entry` | A user's membership of a contest, with no key of its own | user, contest |
| `t_season_prediction` | Initial rankings, current rankings, swap history and last swap time | user, season |
| `t_round_submission` | A copy of the user's rankings for one round | user, season, round |
| `t_round_result` | The scored outcome: score, exact picks (`c_zeroes_count`) and swap count | submission |

A prediction's initial rankings never change, and swaps only change the current ones. In a result, each
team's `hit` is the distance between its predicted and actual position, so 0 is an exact pick.

## Task 16: Seed a season, join a contest, make a swap

2025-12-26 to 2025-12-27

`SeedSeasonUseCase`, `JoinContestUseCase` and `MakeSwapUseCase` put the prediction tables to use, with
integration tests for each.

A user may swap again once 24 hours have passed since the last swap. Each swap is stored under its round
as a pair of changes written like `ARS:2→3`.

The tests led to two fixes in `MakeSwapUseCase`:

- A team code that doesn't exist (`InvalidTeamCode`) is now a different error from a real team that isn't
  in the user's rankings (`TeamsNotFound`).
- A swap after the season ended reported that no prediction was found, because a completed season looked
  the same as having no active season. A new `SeasonRepo` lookup finds the most recent season whether or
  not it is completed, so the error is now `SeasonCompleted`.

`Entry.joinedAt` wasn't stored at this point. [Task 62](tasks-43-64.md) added it.

Integration tests share one Postgres container, so a helper truncates every table between tests.
Truncating was chosen over deleting in reverse order because it stays correct as tables and foreign keys
are added.

## Task 17: Match sync and round advancement in the background

2025-12-30

Added two background jobs, and got `api` compiling again after the first importer was removed. One keeps
matches up to date. The other moves the season's current matchday forward when football-data.org does.

- `FootballDataClient` calls football-data.org through `WebClient` and returns an `Either`. It retries on
  429 and 5xx responses.
- `SyncMatchesUseCase` matches external matches to stored ones by `clientId`. It had been finding
  existing matches without changing them, and now updates status, kickoff and matchday.
- `AsyncStandingsService` recalculates standings on its own executor, so the sync doesn't wait for it.
- Retry delay and maximum consecutive failures are set with `football-data.sync.*`.
- `ligitabl.scheduling.enabled=false` turns the schedulers off, and tests use it.

The scheduler stops at once on shutdown. Waiting for its tasks to complete made the test process hang,
because delayed tasks were still queued. A global Reactor Netty shutdown hook was removed because of its
side effects in production.

## Task 18: Rebuild the match importer

2025-12-31 to 2026-01-03

Brought back the importer from [Task 9](#task-9-import-matches-from-football-dataorg) with the error
style used elsewhere: expected failures return `Either<ImportError, T>` instead of throwing. It also maps
scores through to `Match.score`, and reads matches from `/competitions/{code}/matches`, which was more
stable than the alternative.

`make import-competition COMP=XX` imports any competition. `import-pl`, `import-bl`, `import-sa`,
`import-pd` and `import-fl1` are shortcuts.

Imports don't delete data, so they read `.env` and never `.env.test`. They ignore database settings
already exported in the shell, because a shell that had loaded `.env.test` could otherwise send an import
to the wrong database.

## Task 19: Leaderboard

2026-01-03

`GET /api/contests/main/leaderboard?phase=<FS|Q1|Q2|Q3|Q4>` ranks the players in the default
competition's main contest, over the full season or one quarter. An invalid phase returns 400, a missing
competition, season or contest returns 404, and a competition with no phases configured returns 500.

Players were ordered by total score, then most zeroes, fewest swaps, best single round, and display name.
[Tasks 27 and 29](tasks-21-42.md) changed this order. Movement compares each player's position with the
one they had a round earlier.

The table stops at the last round in the range that has results. A round with only submissions doesn't
count.

## Task 20: Registration

2026-01-04

`POST /auth/register` takes an email, display name and password, and returns 201 with
`{ publicId, email, displayName, roles }`. New users get the `PLAYER` role and an unverified email. An
email that is already registered returns a conflict error.

The display name is trimmed. Email and password are validated by creating the domain types `Email` and
`Password.Plaintext`, and failures get the same response format as the rest of the API.
