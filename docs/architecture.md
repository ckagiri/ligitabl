# Architecture

How the backend is layered, which dependency rules hold, how they're enforced, and where the code
still falls short of them. Read this before adding a use case, a port, or a new adapter package.

The shape is clean architecture kept light. Use cases are the core, adapters depend on them, and
ports exist only where the core meets the outside world and translates its types. Most of the
value comes from one rule held strictly, dependency direction, rather than from layers of
interfaces.

Several of these rules, the dependency rule and command-query separation among them, are also set out
in [The Codex of the Eternal Spire](https://github.com/ckagiri/codex-of-the-eternal-spire/blob/main/the_codex_volume_1.md).

## Modules

- **`model`**: the domain and its persistence.
  - `domain`: entities, value objects and pure rules such as `Season`'s state predicates and the `StandingsCalculator`, in one package per context:
    - `identity`: users, credentials, tokens.
    - `league`: competitions, seasons, rounds, matches, teams, standings.
    - `prediction`: season and final-table predictions, swaps, scoring, what-ifs.
    - `contest`: contests and entries.

    `league` and `identity` depend on no other context; `prediction` and `contest` depend only on `league`. `AbstractModel` stays in `domain` itself. The domain doesn't depend on `repo`, `infra`, `query` or `outbox`, and neither it nor `repo` imports Spring or jOOQ. Entities (`AbstractModel` subclasses and `User`) are equal by id; an unsaved one equals only itself. Compare fields in tests with `usingRecursiveComparison()`. Entities have no public setters: a state change is a method named for what happens (`Round.markFinalized()`, `Contest.toggleJoining()`), and adapters, the demo seeder and tests that need another shape build a copy with `toBuilder()`.
  - `query`: read models that repos return for views, such as leaderboard rows and `UserContestView`. They aren't entities.
  - `outbox`: `OutboxEvent`.
  - `repo`: repository interfaces. These are the persistence ports, so `app` has no second layer of them.
  - `infra`: the jOOQ implementations. `db` holds the generated jOOQ code.
  - In `app`, only `config/RepositoryConfig` touches `infra`, to wire it.
- **`app`**: the application server. It holds the use cases plus every adapter: JSON and Thymeleaf controllers, schedulers, runners, notifications and auth.

## Package layout (app module)

- `usecase/<feature>/<slice>/`: one use case plus its Command/Query/Result/Error types, or the few use cases of one small flow (`auth/passwordreset`: request + reset).
  - Helpers and DTOs shared by a feature's slices go in `usecase/<feature>/shared/`. Ones shared across features go in `usecase/shared/`.
  - Features may depend on each other in one direction, never in a cycle. When two features need the same type, move it to `usecase/shared/`.
  - Nothing sits directly in `usecase/<feature>/`.
  - A use case is a `*UseCase` class whose only public methods are `execute` overloads. When one use case has more than one trigger, each gets an `execute` overload with its own input type: `EnqueueSegmentResultsEmailsUseCase` takes a round payload or a season-completed payload.
  - Contract types (commands, queries, results, errors) are top-level files in the slice, never nested in the use case.
- `rest/<feature>/`: JSON controllers and HTTP-only DTOs.
- `web/…`: Thymeleaf controllers and view helpers.
- `scheduling/…`: schedulers that trigger use cases.
- `runners/…`: self-contained CLI tools (importer, demo seeding, standings calc). These keep their own use cases.
- Outbound adapters: `client` (football-data, Turnstile), `notification` (Slack, email, outbox), `auth` (Spring Security, OAuth2, impersonation).
- `config`, `shared` (`Either`, `UseCase`, error types), `logging`.
  - `CompetitionDefaults` is a plain record that 26 use cases import, yet it lives in `config`. That's fine while `config` has no rule. Move it if `config` ever gains one.

Use case input and output types, and when to group or build large records, are covered in [Backend Development Guide](./backend-dev.md).

## Commands and queries

A use case either changes state or answers a question, never both. This is command-query separation,
applied to whole use cases.

- **Commands** change state. They're named for the action: `MakeSwapUseCase`, `RenameContestUseCase`. An input record is a `*Command`.
- **Queries** write nothing, and neither do the helpers they call. Most are named `Get*`, `Compute*` or `Preview*`. An input record is a `*Query`.

Either kind can take plain arguments instead of a record when there are only a few.

A command may still return a value: the error, or what the caller needs to show next, such as the new
join code or the time of the next swap. It doesn't load a page's worth of data. When a request needs
both, the adapter calls two use cases: `WhatIfController` runs `ComputeWhatIfUseCase`, then
`SaveWhatIfPredictionUseCase`.

This isn't CQRS. Commands and queries share one database and the same repos, so a query sees a write
as soon as it commits. `model.query` gives reads their own shapes, not their own store.

Rule 2 below is the same split seen from the adapters: a write needs a use case, apart from the
exemptions listed there, and a read for a view doesn't.

## Dependency rules

**1. Adapters depend on `usecase`, never the reverse.**
This covers `rest`, `web`, `scheduling` and `runners`. If a use case needs something from an adapter package, move that class into `usecase`.

**2. Writes and business rules go through a use case. Reads for a view don't have to.**
An inbound adapter may read a repo directly to assemble a view: a lookup for a page header, a dropdown, a redirect target. Any write, and any business rule, goes through a use case however small it is. "Unlink Google only if a password is set" is a rule even when the write is a single `userRepo.unlinkGoogle`.

A rule that depends only on one entity's state belongs on the entity, as with `User.canUnlinkGoogle()`. The use case checks it before writing, and the view reads it to decide what to show, so the two can't drift. A use case earns its own class when there is something to do: a write, a transaction, or more than one repo or port to coordinate. A view that only asks the entity a question doesn't need one.

The build checks the write half. An adapter (anything outside `usecase` and `runners`) that calls a repo method whose name doesn't start with a read verb (`find`, `exists`, `count`, `sum`, `is`, `has`, `get`) fails `AdapterRepoWriteRuleTest`. A new read verb counts as a write until it's added there. Three writes are exempt, by class and method, because no rule sits behind them:
- outbox delivery bookkeeping in `OutboxRelayJob` and `OutboxEventProcessor`: the outbox mechanism itself;
- `deleteExpired` in the two token cleanup jobs: housekeeping;
- `clearResults` in `DevFinalTableController`: dev only.

A rule hidden inside a read, such as choosing which users a batch applies to, can't be found that way and stays review-only.

**3. Outbound adapters are reached through ports.**
This covers `client`, `notification` and `auth`. The use case depends on an interface and the adapter implements it. The port and the types in its signature live in `usecase` (shared ones in `usecase/shared/…`), so the dependency points from the adapter to the core.
- Examples: `MatchFeed`, `AdminAlerts`, `TokenGenerator`, `EmailProvider`, `EmailTemplateRenderer`.
- Outbox event types, and the payloads use cases write (`usecase/shared/outbox`), follow the same rule.

**4. A port belongs where the core meets the outside world and translates its types.**
`MatchFeed` returns `FeedMatch` records with our `MatchStatus`, never football-data's DTOs or status strings. Don't put an interface between two adapters: a runner or scheduler uses `client.*` directly, so the importer calls the football-data client with no gateway interface in between.

**5. Transactions belong on the use case.**
A scheduler or controller that needs one is holding logic that belongs in a use case. This also sidesteps the self-invocation trap described in [Background Jobs](./background-jobs.md).

The outbox is the exception. `OutboxEventProcessor.processOne` holds one transaction per event, so a handler's work and the event's `markSent` commit together. The use cases it calls don't declare `@Transactional`: they run inside that transaction. A proxy of their own would mark the shared transaction rollback-only on any runtime exception, which bypasses the processor's `markFailed`.

## How the rules are enforced

| Rule | Enforced by | Strength |
|---|---|---|
| 1. `usecase` doesn't depend on `rest`, `web`, `scheduling`, `runners` | `UseCaseDependencyRuleTest` | Build fails |
| 3. `usecase` doesn't depend on `client`, `notification`, `auth` | `UseCaseDependencyRuleTest` | Build fails |
| Features under `usecase` don't depend on each other in a cycle | `UseCaseDependencyRuleTest` | Build fails |
| Every `*UseCase` has an `execute` method and no other public methods or nested public types | `UseCaseEntryPointRuleTest` | Build fails |
| `notification` and `client` don't depend on `model.repo` | `OutboundAdapterRuleTest` | Build fails |
| 2. Adapters don't call repo writes, bar three exemptions | `AdapterRepoWriteRuleTest` | Build fails |
| `model`: context direction; `domain` free of `repo`, `infra`, `query`, `outbox`; `domain` and `repo` free of Spring and jOOQ | `ModelDependencyRuleTest` | Build fails |
| Every `@Scheduled` method is monitored or exempt | `ScheduledJobRegistryTest`, `ManualSchedulingAuditTest` | Build fails |
| A use case is a command or a query, never both | Review | None |
| 2. No business rules in adapters | Review | None |
| 4, 5 | Review | None |
| When to use `Left` or an exception, and `UseCaseError` or a sealed type ([rules](./dev/functional-either.md)) | Review | None |

The dependency rules are ArchUnit tests over compiled classes, in test scope. Name a package in a rule through `AppClasses.pkg` or `AppClasses.slicesOf` (or `pkg` in `ModelDependencyRuleTest`), never a string literal: it throws for a package that no longer exists, so a rule can't go stale after a rename and silently match nothing. A new context under `domain` fails the build until it's added to `ModelDependencyRuleTest` with the contexts it may depend on.

## Current state

**What holds:**
- `usecase` has no references to any adapter package, and the build enforces it.
- Features under `usecase`, `shared` included, have no dependency cycles, and the build enforces it.
- `model`'s contexts depend in one direction, and `domain` and `repo` are free of Spring and jOOQ. The build enforces both.
- Adapters don't write through repos outside the three named exemptions, and the build enforces it.
- Query use cases write nothing.
- Use cases expose only `execute` overloads, and their contract types are top-level.
- Error types are sealed, and so is every result type that models more than one outcome, so `switch` is exhaustive. A result that only carries success data is a record or a `@Value` class.
- Expected failures are `Either` values rather than exceptions. Use cases read the time from an injected `Clock`.
- Use case tests are cheap because of all the above.

**Where it's weaker:**
- **Business rules leak at the edges.** Adapters with repo access are where rules creep in outside `usecase`: a scheduler choosing who to email, a controller checking account state before calling a use case. The build stops an adapter writing, but not deciding something with what it reads.
- **Rule 2's business-rule half relies on review alone,** and a review-only rule erodes.
- **Command-query separation relies on review.** Nothing fails if a query starts writing. One name already misleads: `ComputeWhatIfUseCase` is a query, but its input is `WhatIfCommand`.
- **Shared helpers are where coupling builds up.** `usecase` has 16 helper classes (`*Support`, `*Service`, `*Helper`, `*Enricher`) beside 92 use cases. `*Support` especially tends to become the place logic goes when nobody wants to write a use case. Prefer a use case or a domain method.
