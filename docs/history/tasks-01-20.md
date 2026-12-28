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
its controller and any DTO only it uses. Each one was an interface with a separate handler class until
2026-01-04, when the two were merged into one `*UseCase` class.

Anything that can fail returns the project's own `Either`, not Vavr's, with a `UseCaseError` on the left.
Exceptions are kept for the edge and for programming errors: the controller turns a `Left` into a
`UseCaseException`, and `GlobalExceptionHandler` maps it to a status, such as 404 for `NotFoundError`,
400 for `ValidationError` and 409 for `ConflictError`.

## Task 2: Seasons and rounds in the model

2025-11-30

Added `Season`, `Round` and two value objects, with read-only endpoints for seasons:

- `RoundSpan { from, to }` is a range of rounds, counted from 1 and inclusive, such as a quarter of the
  season. A span has to satisfy `1 <= from <= to <= maxRounds`. That was written down as a rule and not
  checked in code.
- `TeamRank { code, position }` is one team's place in a ranking. Standings and predictions are built
  from it.
- `GET /api/competitions/{competitionSlug}/seasons` lists seasons, and adding `/{seasonSlug}` returns
  one. The plan had the list at `/api/seasons`.

A season slug such as `2025-26` is looked up inside its competition, because it is only unique there.

`Season` had a current round from the start, but nothing calculated it yet. The phases were on `Season`
at first, and [Task 5](#task-5-foreign-key-names-jsonb-mapping-and-database-tests) stored them on the
competition.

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
keeps its record-to-domain mapping in one private `RecordMapper`, as `TeamPersistenceAdapter` did.

The repository interfaces are in `com.ligitabl.model.repo` and the adapters in
`com.ligitabl.model.infra`. The adapters are created in `RepositoryConfig`, and the rest of `api` uses
only the interfaces and never calls jOOQ.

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

Seeding can be repeated safely. Each seeder skips a row whose natural key is already there: the slug for a
competition, the competition plus slug for a season, and the season plus position for a round. Primary
keys are random UUIDs, not UUIDs derived from the slug as first written. The round file gives a count
and a name pattern, and the seeder expands it into one row per round.

The module doesn't run Liquibase unless `SEED_RUN_LIQUIBASE` is set, because a normal run expects a
migrated database. Its tests set it.

`DefaultsSeeder` runs last. It made each season's first round the current one, and picked each
competition's latest season by start date as the active one.
[Task 14](#task-14-contests-default-season-and-first-standings) replaced the second rule.

## Task 7: Matches by round

2025-12-13

Added `Match`, `Score`, `MatchStatus` and the `t_match` table, with two endpoints that return a round's
matches in kickoff order:

- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds/{position}/matches`
- `GET /api/rounds/default/matches`, which goes from the default competition to its active season, then
  to that season's current round. Later "default" endpoints follow the same path.

`HierarchyValidator` took over the competition, season and round lookups that each handler had been doing
for itself.

The statuses were `SCHEDULED`, `LIVE`, `FINISHED`, `POSTPONED` and `CANCELLED`. `SUSPENDED` was added on
2025-12-24. A match belongs to a round and two teams, and its score is JSONB, empty until there is one. It
stores both its round and its `matchday`. They usually agree, but a rescheduled match keeps its original
matchday when it moves to another round.

jOOQ code generation became opt-in through the `with-jooq` Maven profile, to keep ordinary builds fast.
They reuse the classes that were generated last, and only a schema change needs a new run. Without one,
the build fails to compile or runs with outdated record classes.

## Task 8: Demo league, and matches identified by slug

2025-12-14

Seeding was split into reference data (`main.yaml`) and a demo competition, "What Premier League"
(`demo-main.yaml`). The demo has 20 teams and a full season of 38 rounds and 380 matches. Its schedule
is a double round-robin made with the circle method, with home and away swapped in the second half.
`make dev-reset-all` rebuilds the database and seeds both.

`Match.name` was removed. A match is identified by its unique slug, `<home-tla>-<away-tla>`, which names
one match in a season because each pair meets once at each ground.

## Task 9: Import matches from football-data.org

2025-12-14

`make import-pl` imports the real Premier League fixtures on top of the seeded data. It starts the API
without a web server and with `workflow.run=true`. `ImportWorkflowRunner` then runs the import and exits
with 0 or 1. Later one-off jobs use the same runner pattern.

The importer never creates seasons or teams. It finds them by `clientId`, the football-data.org id that
seeding stores, and throws an error when one is missing instead of guessing. Seeding therefore has to
run first, and the seed files gained the real ids for the season and each team. A match goes into the
round whose position equals its matchday.

Matches are updated or created by their external id, so the import can be repeated. The first problem
stops the import. Statuses the model doesn't know are stored as `SCHEDULED`, and scores weren't imported.
Imported matches had a longer slug, `<season-slug>-md<matchday>-<home-tla>-<away-tla>`.

`MatchEnricher` was added for the match endpoints. It loads all the teams for a list of matches in one
query instead of one query per match.

This importer was removed on 2025-12-28 and rebuilt in
[Task 18](#task-18-rebuild-the-match-importer).

## Task 10: Standings model

2025-12-20

Added `Standings`, which calculates a league table and stores it as JSONB in `t_standings`. A unique
constraint allows one row per season and round. Each `StandingsTeamRank` holds a `TeamRank` with the
team's played, won, drawn, lost, points and goal figures. A use case and endpoints were left for later.

`RankingStrategy` holds the ranking rules, because leagues break ties differently. The Premier League one
orders teams by points, goal difference, goals scored, head-to-head points, head-to-head away goals, and
then name, so that no two teams share a position. Other strategies compare head-to-head results before
goal difference.

## Task 11: Initial rankings on the season

2025-12-21

A season now defines the table it starts from. `t_season.c_teams` was renamed to `c_initial_rankings`,
and `c_completed`, `c_total_teams` and `c_max_hit_points` were added. The rename is a new changeset,
because one that has been applied is never edited. Two values follow from the number of teams:

- Rounds: `2 × (totalTeams − 1)`, which is 38 for 20 teams.
- Maximum hit points: `2 × (totalTeams / 2)²`, which is 200 for 20 teams.

At this point the seed files stated both numbers for each competition. Since
[Task 14](#task-14-contests-default-season-and-first-standings) the seeder works them out when they are
missing.

The demo competition dropped its own team file and uses the real team list. It became the "Super Premier
League", with 12 teams and 22 rounds. Demo matches got random scores for finished rounds, weighted by a
strength rating for each team, and weekend kickoffs that are never before the season starts. Later rounds
stay `SCHEDULED` with no score.

## Task 12: Sign-in with JWT or Basic auth

2025-12-22

Added users and two ways to authenticate. A JWT Bearer token is the main one. HTTP Basic, checked against
the stored BCrypt hash, was kept for `curl` and scripts. If a request carries both, the Bearer token is
used.

- `POST /auth/login` returns `{ token }`.
- `GET /api/me` returns the signed-in user.

The plan had these at `/api/auth/login` and `/api/auth/me`, with the user included in the login response.
`UseCaseError` gained variants for 401 (not signed in) and 403 (signed in, but not allowed). Business
rules about who may do something belong in the use case, and route rules only cover broad cases such as
admin-only paths.

OAuth, single sign-on and a permissions engine were out of scope. Google sign-in came in
[Task 38](tasks-21-42.md).

## Task 13: Roles

2025-12-22 to 2025-12-23

Users have a set of roles, `PLAYER` and `ADMIN`, stored in `t_user_role`, whose primary key is the user
and role together. The JWT carries them in a `roles` claim, and a filter maps each one to a Spring `ROLE_`
authority. `/api/admin/**` needs `ADMIN`, `/api/player/**` needs `PLAYER`, and `@PreAuthorize` works on
methods.

`t_user` gained `c_email_verified` and `c_public_id`, a short id that is safe to use in URLs and separate
from the primary key. The public id is the principal name for both JWT and Basic, so controllers don't
need to know which one was used.

The plan was not to seed users, and the existing user seeder was deleted. A small `users.yaml` came back
the next day, because the scripted sign-in test needs known accounts. The `seed` tests moved to their own
Testcontainers database, since sharing the local one caused Liquibase checksum mismatches.

## Task 14: Contests, default season and first standings

2025-12-23

A freshly seeded database now has something to show: a chosen active season, a main contest and a table
for round 1. Endpoints, joining and scoring were out of scope.

- `Contest` covers a range of rounds in a season, from `fromRoundPosition` to `toRoundPosition`. It can be
  private, with a join code, and can limit its entries. Only the model and the `t_contest` table were
  added. Joining by code and mini leagues came in [Task 51](tasks-43-64.md).
- `ContestSeeder` creates one public main contest that spans the active season, and stores its id in
  `t_season.fk_main_contest_id`. A contest name is unique within its season, which gives the seeder a
  natural key, so running it again adds nothing.
- `StandingsSeeder` creates the round 1 table from the season's `initialRankings`, with every figure at
  zero. `Standings` gained `finalised` and `finalisedAt`.
- `defaults.yaml` names the active competition and season by slug, and round 1 becomes the current round.
  The old rule, latest season by date, wasn't reliable once there was more than one season, so there is
  no fallback to it. The demo has its own defaults file and gets a contest and a table too.

Seeding became strict, so mistakes stop the run instead of being skipped. An `include:` that points to a
missing file fails, and so do unknown defaults and old key names, which Task 11 had still accepted.
`initialRankings` must have one entry per team, cover positions 1 to `totalTeams` with no gaps or repeats,
and use team codes that exist. The `seed` module also stopped generating demo matches, which moved to
`SeedSeasonUseCase` in [Task 16](#task-16-seed-a-season-join-a-contest-make-a-swap).

Scripts that wipe the database use `.env.test`, which has its own database name and port.
[Task 18](#task-18-rebuild-the-match-importer) removed their fallback to `.env`.

## Task 15: Round status and prediction tables

2025-12-24

Added the schema and domain types for predictions. Repositories and use cases followed in
[Task 16](#task-16-seed-a-season-join-a-contest-make-a-swap).

`t_round` gained `c_status`, one of `OPEN`, `LOCKED` or `FINALISED`, with existing rows set to `OPEN`.
The list grew to five states in [Tasks 28 and 42](tasks-21-42.md). `t_match` gained `c_was_postponed` and
`c_was_suspended`, which record that it happened even after the match status changes.

This diagram shows the four new tables, with the contest, user and season tables they refer to:

```mermaid
erDiagram
    t_season ||--o{ t_contest : has
    t_user ||--o{ t_entry : joins
    t_contest ||--o{ t_entry : has
    t_user ||--o{ t_season_prediction : makes
    t_season ||--o{ t_season_prediction : has
    t_season_prediction ||--o{ t_round_submission : "copied to"
    t_round_submission ||--o| t_round_result : "scored as"
    t_contest {
        uuid pk_id PK
        uuid fk_season_id FK
        int c_from_round_position
        int c_to_round_position
    }
    t_entry {
        uuid fk_user_id FK
        uuid fk_contest_id FK
    }
    t_season_prediction {
        uuid pk_id PK
        uuid fk_user_id FK
        uuid fk_season_id FK
        jsonb c_initial_rankings
        jsonb c_current_rankings
        jsonb c_swaps
        int c_at_round_number
    }
    t_round_submission {
        uuid pk_id PK
        uuid fk_user_id FK
        uuid fk_season_id FK
        uuid fk_season_prediction_id FK
        int c_round_position
        jsonb c_rankings
    }
    t_round_result {
        uuid pk_id PK
        uuid fk_round_submission_id FK, UK
        jsonb c_rankings
        int c_score
        int c_zeroes_count
        int c_swap_count
    }
```

Submissions also have foreign keys to the user and the season, which the diagram lists without lines.

Unique constraints hold the rules about how many rows a user can have:

- An entry is unique per user and contest. It is only a membership, so it has no key of its own.
- A prediction is unique per user and season. It belongs to the season and not to a contest, so one
  prediction counts in every contest the user enters.
- A submission is unique per user, season and round, and has at most one result.

A prediction's initial rankings never change, and swaps only change the current ones. A submission is a
copy of the rankings for one round, so later swaps don't change what is scored. In a result, each team's
`hit` is the distance between its predicted and actual position, so 0 is an exact pick, and
`c_zeroes_count` counts those.

Swap history is kept in `c_swaps` as a list with one item per round:
`{ round, changes: [{ ts, a, b }] }`.

## Task 16: Seed a season, join a contest, make a swap

2025-12-26 to 2025-12-27

`SeedSeasonUseCase`, `JoinContestUseCase` and `MakeSwapUseCase` put the prediction tables to use, with
integration tests for each. `SeedSeasonUseCase` builds a demo season: it creates matches, predictions and
swaps for the seeded users, and finalizes the completed rounds. `POST /api/contest/join` creates the
prediction and the entry for the main contest together, and `POST /api/predictions/swap` swaps two teams.

A user who joins while the current round is open starts in that round, and otherwise in the next one.
Joining is refused when there is no round left. The starting round is stored in `c_at_round_number`, and
each swap moves it to the current round.

A swap needs an open round. The first is free, and after that a user may swap again once 24 hours have
passed since the last one. Exactly 24 hours is enough. Each swap is stored under its round as a pair of
changes written like `ARS:2→3`.

The tests led to two fixes in `MakeSwapUseCase`:

- A team code that doesn't exist (`InvalidTeamCode`) is now a different error from a real team that isn't
  in the user's rankings (`TeamsNotFound`).
- A swap after the season ended reported that no prediction was found, because a completed season looked
  the same as having no active season. A new `SeasonRepo` lookup finds the most recent season whether or
  not it is completed, so the error is now `SeasonCompleted`.

`Entry.joinedAt` wasn't stored at this point. [Task 62](tasks-43-64.md) added it.

Integration tests share one Postgres container, so a helper truncates every table between tests.
Truncating was chosen over deleting in reverse order because it stays correct as tables and foreign keys
are added. It was also chosen over a rolled-back `@Transactional` on each test method, which suits a
shared container less.

## Task 17: Match sync and round advancement in the background

2025-12-30

Added two background jobs, and got `api` compiling again after the first importer was removed. One keeps
matches up to date. The other moves the season's current matchday forward when football-data.org does. It
runs at startup and once a day, and does nothing if the feed is behind the stored matchday.

- `FootballDataClient` calls football-data.org through `WebClient` and returns an `Either`. It retries on
  429 and 5xx responses.
- `SyncMatchesUseCase` matches external matches to stored ones by `clientId`. It had been finding
  existing matches without changing them, and now updates status, kickoff and matchday.
- `MatchSyncScheduler` has no fixed interval. After each run it schedules the next one from the state of
  the matches, from every 3 minutes during live matches to 12 hours when none are coming up. When all the
  round's matches are complete it also triggers finalization, which
  [Task 28](tasks-21-42.md#task-28-separate-match-sync-from-finalization) reworked.
- `AsyncStandingsService` recalculates standings on its own executor when a match finishes, so the sync
  doesn't wait for it. A failure there is logged and doesn't fail the sync.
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
stable than the alternative, a query for a range of dates.

A missing season still stops the import. A match whose round or teams can't be found, or that can't be
saved, no longer does. It is counted and reported, and the exit code is 0 for success, 2 if only some
matches failed, and 1 if the import failed.
Imported slugs went back to `<home-tla>-<away-tla>`, as in the demo league.

`make import-competition COMP=XX` imports any competition. `import-pl`, `import-bl`, `import-sa`,
`import-pd` and `import-fl1` are shortcuts.

Imports don't delete data, so they read `.env` and never `.env.test`. They ignore database settings
already exported in the shell, because a shell that had loaded `.env.test` could otherwise send an import
to the wrong database. Scripts that wipe the database do the opposite: they read only `.env.test`, and
refuse to run without it.

## Task 19: Leaderboard

2026-01-03

`GET /api/contests/main/leaderboard?phase=<FS|Q1|Q2|Q3|Q4>` ranks the players in the default
competition's main contest, over the full season or one quarter. The phase defaults to `FS`, and its
rounds come from the competition's `c_phases`. An invalid phase returns 400, a missing competition, season
or contest returns 404, and a competition with no phases configured returns 500.

Players were ordered by total score, then most zeroes, fewest swaps, best single round, and display name.
[Tasks 27 and 29](tasks-21-42.md) changed this order. Movement compares each player's position with the
one they had a round earlier in the same phase. It is 0 in the phase's first round and for a player who
wasn't ranked before.

The table stops at the last round in the range that has results. A round with only submissions doesn't
count.

## Task 20: Registration

2026-01-04

`POST /auth/register` takes an email, display name and password, and returns 201 with
`{ publicId, email, displayName, roles }`. New users get the `PLAYER` role and an unverified email. An
email that is already registered returns a conflict error.

The display name is trimmed before it is validated. Email and password are validated by creating the
domain types `Email` and `Password.Plaintext`, and failures get the same response format as the rest of
the API.
