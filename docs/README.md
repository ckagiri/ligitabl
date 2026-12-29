# Project Docs

- Architecture: [Architecture](./architecture.md): layers, dependency rules, enforcement, known gaps. Read before adding a use case, port or adapter.
- Backend dev guide: [Backend Development Guide](./backend-dev.md)
- Frontend dev guide: [Frontend Development Guide](./frontend-dev.md)
- API reference: [API Endpoints](./api-endpoints.md)
- Prediction page: [Prediction Page UI States & Banners](./prediction-page-ui.md)
- Final Table: [Share card and saved state](./final-table-share.md)
- Leaderboard: [Leaderboard Persistence](./leaderboard.md)
- Debugging guide: [Debugging Test Failures](./debugging-tests.md)
- Browser tests: [Browser Tests](./ui-tests.md): Playwright suite for `/my-table`, `/leaderboard` and the contest pages. Read before adding a `*UiIT`.
- Error handling: [Functional Either](./dev/functional-either.md)
- Scheduled work: [Background Jobs](./background-jobs.md) — read before adding a `@Scheduled` method

## Common commands

- Core app tests (skip `*IT`): `make test-app-core`
- App integration tests (`*IT`): `make test-app-it`
- Full app suite: `make test-app-all`
- Browser tests: `make test-ui` (`make ui-install` first)
- Start the app (fast): `make run-app-fast`
- Reset dev DB + seed: `make dev-reset`
- Format code: `make format`

## Environment files (`.env`)

The root `Makefile` is safety-first and uses explicit environments.

- Default is `ENV=test` (uses `.env.test`).
- Use `ENV=dev` (uses `.env.dev`) for daily development.
- Use `ENV=prod` (uses `.env.prod`) only with explicit confirmation.

Optional per-environment local overrides (gitignored): `.env.test.local`, `.env.dev.local`, `.env.prod.local`.

Handy commands:

- `make env-check`
- `make env-info` (or `make env-info ENV=dev`)
