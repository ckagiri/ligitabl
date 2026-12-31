# API Endpoints

This document lists the HTTP endpoints exposed by the REST API. It is derived from the `@RestController` mappings under `app/src/main/java`.

Base URL (local dev): `http://localhost:8081`

## Public endpoints

### Status

- `GET /api/status` — lightweight status payload (`status`, `service`, `timestamp`)

### Auth

- `POST /api/auth/login` — login (returns access token)
- `POST /api/auth/register` — register a user (requires `turnstileToken`, a Cloudflare Turnstile token obtained by the caller's own client — this API has no widget of its own; returns `{ publicId, email, displayName, roles }`)

## Authenticated endpoints

These endpoints require an `Authorization: Bearer <token>` header.

### Access / identity

- `GET /api/me` — current user info
- `GET /api/admin` — admin-only
- `GET /api/player` — player-only

### Teams

- `GET /api/teams` — list all teams
- `GET /api/teams?id={uuid}` — get a team by UUID (query parameter)
- `GET /api/teams/{slug}` — get a team by slug (path parameter)
- `POST /api/teams` — create a team
- `PUT /api/teams/{id}` — update a team by UUID
- `DELETE /api/teams/{id}` — delete a team by UUID

Note: Getting by ID uses a query parameter (`id`) to avoid ambiguity with slug in the path.

### Competitions / seasons / rounds

- `GET /api/competitions` — list competitions
- `GET /api/competitions/{slug}` — get competition by slug

- `GET /api/competitions/{competitionSlug}/seasons` — list seasons for a competition
- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}` — get season by slug

- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds` — list rounds in a season
- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds/{position}` — get round by position

### Matches

- `GET /api/competitions/{competitionSlug}/seasons/{seasonSlug}/rounds/{position}/matches` — matches for a given round
- `GET /api/rounds/default/matches` — matches for the default competition's current round

### Standings

- `GET /api/rounds/current/standings` — standings for the default competition's current round
- `GET /api/rounds/{roundPosition}/standings` — standings for a specific round position

### Season prediction

- `GET /api/seasonprediction` — current season prediction for the authenticated user
  - `edit_mode`: what they can submit now, one of `SETUP`, `PRE_SEASON_SWAP`, `OPENING`, `REGULAR` or `NONE`. REST has no endpoint for `PRE_SEASON_SWAP`
  - `swap_limit`: the most swaps that submission may hold, or `null` for no limit
  - `can_swap`: whether `POST /api/seasonprediction/swap` would accept a swap now. When false, `swap_blocked_reason` is one of `NO_PREDICTION`, `SEASON_COMPLETED`, `SEASON_NOT_IN_PLAY`, `SEASON_IN_SETUP_MODE`, `ROUND_NOT_OPEN`, `USE_SETUP_FIRST`, `USE_OPENING_WINDOW_FIRST` or `COOLDOWN_ACTIVE`
- `POST /api/seasonprediction` — save the one-time setup (any number of swaps), registering the user first if needed. While the current round is locked it applies to the next one
- `POST /api/seasonprediction/swap` — make a swap in current prediction

### Leaderboard

- `GET /api/contests/main/leaderboard?phase=Q2` — leaderboard for default competition's main contest
  - `phase` is optional; defaults to the current sprint, or full season if there is no current round
  - `H1` and `H2` return 400 until the second half of the season begins

## Admin endpoints

All admin endpoints require `ADMIN` role.

### Round management

- `POST /api/admin/rounds/current/finalize` — finalize the default competition's current round

### Match management

- `GET /api/admin/rounds/{position}/matches/{matchSlug}` — get match admin details (available actions, current state)
- `POST /api/admin/rounds/{position}/matches/{matchSlug}/transition` — transition match status (e.g., SCHEDULED -> LIVE -> FINISHED)
  - Body: `{ "newStatus": "FINISHED", "reason": "Match completed", "score": { "homeGoals": 2, "awayGoals": 1 } }`
- `POST /api/admin/rounds/{position}/matches/{matchSlug}/reschedule` — reschedule match to a different round
  - Body: `{ "newRoundPosition": 25, "reason": "Weather postponement" }` (reason is optional)

### Season setup

- `POST /api/seasons/{seasonSlug}/setup-mode/enter` — enter setup mode (blocks predictions)
- `POST /api/seasons/{seasonSlug}/setup-mode/leave` — leave setup mode (re-enables predictions)

## Example (curl)

```bash
# 1) Login
token=$(curl -s -X POST http://localhost:8081/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"email":"you@example.com","password":"your-password"}' | jq -r .accessToken)

# 2) Call an authenticated endpoint
curl -s http://localhost:8081/api/me -H "Authorization: Bearer $token" | jq .

# 3) Admin: get match details
curl -s http://localhost:8081/api/admin/rounds/22/matches/ars-vs-che \
  -H "Authorization: Bearer $token" | jq .

# 4) Admin: transition match status
curl -s -X POST http://localhost:8081/api/admin/rounds/22/matches/ars-vs-che/transition \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $token" \
  -d '{"newStatus":"FINISHED","reason":"Match completed","score":{"homeGoals":2,"awayGoals":1}}' | jq .
```
