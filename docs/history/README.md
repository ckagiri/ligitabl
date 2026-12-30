# Task history

What each past task changed and why, starting in November 2025. Work was planned as numbered
tasks, and each file covers a range of them.

These entries are a record. They describe the code as it was when the task shipped, and later tasks have
changed some of it. For how the app works now, read [Architecture](../architecture.md) and the other files
in [docs](../).

Notes for reading the entries:

- The `app` module was called `api` until [Task 514](tasks-86-91.md#task-514-rename-the-api-module-to-app).
  In earlier entries, `api/` and `com.ligitabl.api` are what is now `app/` and `com.ligitabl.app`.
- Numbers aren't always in date order. Tasks 512 to 516 were done between Tasks 89 and 91.
- Entries were written from task notes. Where the two were found to disagree, the entry follows the code.
- Task 37 had no notes of its own and was reconstructed from two drafts.

To add a task, write its entry when it ships and add it to the list below. Tasks from 94 on start a new file.
The repository is public, so leave out open problems, security gaps and anything about real users.

## [Tasks 1–20](tasks-01-20.md)

- [Task 1: Read competitions](tasks-01-20.md#task-1-read-competitions)
- [Task 2: Seasons and rounds in the model](tasks-01-20.md#task-2-seasons-and-rounds-in-the-model)
- [Task 3: Read rounds](tasks-01-20.md#task-3-read-rounds)
- [Task 4: jOOQ repositories for competitions, seasons and rounds](tasks-01-20.md#task-4-jooq-repositories-for-competitions-seasons-and-rounds)
- [Task 5: Foreign key names, JSONB mapping and database tests](tasks-01-20.md#task-5-foreign-key-names-jsonb-mapping-and-database-tests)
- [Task 6: Seed the reference data](tasks-01-20.md#task-6-seed-the-reference-data)
- [Task 7: Matches by round](tasks-01-20.md#task-7-matches-by-round)
- [Task 8: Demo league, and matches identified by slug](tasks-01-20.md#task-8-demo-league-and-matches-identified-by-slug)
- [Task 9: Import matches from football-data.org](tasks-01-20.md#task-9-import-matches-from-football-dataorg)
- [Task 10: Standings model](tasks-01-20.md#task-10-standings-model)
- [Task 11: Initial rankings on the season](tasks-01-20.md#task-11-initial-rankings-on-the-season)
- [Task 12: Sign-in with JWT or Basic auth](tasks-01-20.md#task-12-sign-in-with-jwt-or-basic-auth)
- [Task 13: Roles](tasks-01-20.md#task-13-roles)
- [Task 14: Contests, default season and first standings](tasks-01-20.md#task-14-contests-default-season-and-first-standings)
- [Task 15: Round status and prediction tables](tasks-01-20.md#task-15-round-status-and-prediction-tables)
- [Task 16: Seed a season, join a contest, make a swap](tasks-01-20.md#task-16-seed-a-season-join-a-contest-make-a-swap)
- [Task 17: Match sync and round advancement in the background](tasks-01-20.md#task-17-match-sync-and-round-advancement-in-the-background)
- [Task 18: Rebuild the match importer](tasks-01-20.md#task-18-rebuild-the-match-importer)
- [Task 19: Leaderboard](tasks-01-20.md#task-19-leaderboard)
- [Task 20: Registration](tasks-01-20.md#task-20-registration)

## [Tasks 21–42](tasks-21-42.md)

- [Task 21: Sign-in and navigation in the web UI](tasks-21-42.md#task-21-sign-in-and-navigation-in-the-web-ui)
- [Task 22: Round matches, standings and standings calculation](tasks-21-42.md#task-22-round-matches-standings-and-standings-calculation)
- [Task 23: Match admin and season setup mode](tasks-21-42.md#task-23-match-admin-and-season-setup-mode)
- [Task 24: Fixes after match admin](tasks-21-42.md#task-24-fixes-after-match-admin)
- [Task 25: Web controller for the predictions page](tasks-21-42.md#task-25-web-controller-for-the-predictions-page)
- [Task 26: Latest result banner](tasks-21-42.md#task-26-latest-result-banner)
- [Task 27: Leaderboard page](tasks-21-42.md#task-27-leaderboard-page)
- [Task 28: Separate match sync from finalization](tasks-21-42.md#task-28-separate-match-sync-from-finalization)
- [Task 29: Gameplay and leaderboard fixes](tasks-21-42.md#task-29-gameplay-and-leaderboard-fixes)
- [Task 30: Delay between finalization and advancement](tasks-21-42.md#task-30-delay-between-finalization-and-advancement)
- [Task 31: Choose the football-data.org request by match state](tasks-21-42.md#task-31-choose-the-football-dataorg-request-by-match-state)
- [Task 32: Hits in the leaderboard user window](tasks-21-42.md#task-32-hits-in-the-leaderboard-user-window)
- [Task 33: Typed leaderboard phases and clean-up on forced sign-in](tasks-21-42.md#task-33-typed-leaderboard-phases-and-clean-up-on-forced-sign-in)
- [Task 34: Interface changes from user feedback](tasks-21-42.md#task-34-interface-changes-from-user-feedback)
- [Task 35: Five swaps in a first prediction](tasks-21-42.md#task-35-five-swaps-in-a-first-prediction)
- [Task 36: Forgotten password](tasks-21-42.md#task-36-forgotten-password)
- [Task 37: Gmail SMTP and AWS SES trials](tasks-21-42.md#task-37-gmail-smtp-and-aws-ses-trials)
- [Task 38: Google sign-in and account linking](tasks-21-42.md#task-38-google-sign-in-and-account-linking)
- [Task 39: Profile settings and account menu](tasks-21-42.md#task-39-profile-settings-and-account-menu)
- [Task 40: Mailgun and error pages](tasks-21-42.md#task-40-mailgun-and-error-pages)
- [Task 41: Previous round standings for users without a prediction](tasks-21-42.md#task-41-previous-round-standings-for-users-without-a-prediction)
- [Task 42: Round advancement that survives a restart](tasks-21-42.md#task-42-round-advancement-that-survives-a-restart)

## [Tasks 43–64](tasks-43-64.md)

- [Task 43: Form column in the standings table](tasks-43-64.md#task-43-form-column-in-the-standings-table)
- [Task 44: Rate limiting in the app, and Umami analytics](tasks-43-64.md#task-44-rate-limiting-in-the-app-and-umami-analytics)
- [Task 45: Ship production logs to Better Stack](tasks-43-64.md#task-45-ship-production-logs-to-better-stack)
- [Task 46: Rate limiting in nginx](tasks-43-64.md#task-46-rate-limiting-in-nginx)
- [Task 47: Sentry error monitoring](tasks-43-64.md#task-47-sentry-error-monitoring)
- [Task 48: Sync matches and finalize a round from the UI](tasks-43-64.md#task-48-sync-matches-and-finalize-a-round-from-the-ui)
- [Task 49: Limit the opening swap to 2](tasks-43-64.md#task-49-limit-the-opening-swap-to-2)
- [Task 50: Match admin modal](tasks-43-64.md#task-50-match-admin-modal)
- [Task 51: Private contests (mini-leagues)](tasks-43-64.md#task-51-private-contests-mini-leagues)
- [Task 52: Off-season and pre-season](tasks-43-64.md#task-52-off-season-and-pre-season)
- [Task 53: Setup mode and refinalizing rounds](tasks-43-64.md#task-53-setup-mode-and-refinalizing-rounds)
- [Task 54: Prepare for the 2026/27 season](tasks-43-64.md#task-54-prepare-for-the-202627-season)
- [Task 55: Prediction flow cleanup and SeasonState](tasks-43-64.md#task-55-prediction-flow-cleanup-and-seasonstate)
- [Task 56: Season admin page and round lifecycle buttons](tasks-43-64.md#task-56-season-admin-page-and-round-lifecycle-buttons)
- [Task 57: Simplify conditions in the prediction templates](tasks-43-64.md#task-57-simplify-conditions-in-the-prediction-templates)
- [Task 58: Season scoping and leaderboard URL fixes](tasks-43-64.md#task-58-season-scoping-and-leaderboard-url-fixes)
- [Task 59: Impersonate a user](tasks-43-64.md#task-59-impersonate-a-user)
- [Task 60: Contest renewal](tasks-43-64.md#task-60-contest-renewal)
- [Task 61: Public prediction sharing](tasks-43-64.md#task-61-public-prediction-sharing)
- [Task 62: Renew from the contest list, and contest timestamps](tasks-43-64.md#task-62-renew-from-the-contest-list-and-contest-timestamps)
- [Task 63: Score tiers, result banner and smaller fixes](tasks-43-64.md#task-63-score-tiers-result-banner-and-smaller-fixes)
- [Task 64: Contest page polish and round navigation fix](tasks-43-64.md#task-64-contest-page-polish-and-round-navigation-fix)

## [Tasks 65–85](tasks-65-85.md)

- [Task 65: Admin users list and account cleanup](tasks-65-85.md#task-65-admin-users-list-and-account-cleanup)
- [Task 66: Cloudflare Turnstile on registration](tasks-65-85.md#task-66-cloudflare-turnstile-on-registration)
- [Task 67: Email verification](tasks-65-85.md#task-67-email-verification)
- [Task 68: Circuit breaker and polling for match sync](tasks-65-85.md#task-68-circuit-breaker-and-polling-for-match-sync)
- [Task 69: Slack notifications](tasks-65-85.md#task-69-slack-notifications)
- [Task 70: Admin matches page](tasks-65-85.md#task-70-admin-matches-page)
- [Task 71: Rate limiting per client](tasks-65-85.md#task-71-rate-limiting-per-client)
- [Task 72: A simpler match importer](tasks-65-85.md#task-72-a-simpler-match-importer)
- [Task 73: Live match minute and a refresh button](tasks-65-85.md#task-73-live-match-minute-and-a-refresh-button)
- [Task 74: Round-results email and the outbox](tasks-65-85.md#task-74-round-results-email-and-the-outbox)
- [Task 75: Join reminders and auto-join on round lock](tasks-65-85.md#task-75-join-reminders-and-auto-join-on-round-lock)
- [Task 76: Homepage refresh, About and FAQ](tasks-65-85.md#task-76-homepage-refresh-about-and-faq)
- [Task 77: What-If page](tasks-65-85.md#task-77-what-if-page)
- [Task 78: What-If saving, sharing and recap](tasks-65-85.md#task-78-what-if-saving-sharing-and-recap)
- [Task 79: Logins that survive a deploy](tasks-65-85.md#task-79-logins-that-survive-a-deploy)
- [Task 80: Auto-join when the season starts](tasks-65-85.md#task-80-auto-join-when-the-season-starts)
- [Task 81: Emails for a top-three finish](tasks-65-85.md#task-81-emails-for-a-top-three-finish)
- [Task 82: Season dates take a clock](tasks-65-85.md#task-82-season-dates-take-a-clock)
- [Task 83: Design for a pre-season invitation](tasks-65-85.md#task-83-design-for-a-pre-season-invitation)
- [Task 84: The remaining clock reads](tasks-65-85.md#task-84-the-remaining-clock-reads)
- [Task 85: Final Table Predictor](tasks-65-85.md#task-85-final-table-predictor)

## [Tasks 86–91 and 512–516](tasks-86-91.md)

- [Task 86: Keep the what-if swaps you didn't submit](tasks-86-91.md#task-86-keep-the-what-if-swaps-you-didnt-submit)
- [Task 87: Team view and swap view on the Changes Made card](tasks-86-91.md#task-87-team-view-and-swap-view-on-the-changes-made-card)
- [Task 88: Tap lag and white flash on slow phones](tasks-86-91.md#task-88-tap-lag-and-white-flash-on-slow-phones)
- [Task 89: Match sync stopped and nothing noticed](tasks-86-91.md#task-89-match-sync-stopped-and-nothing-noticed)
- [Task 512: Ports, and business rules out of the adapters](tasks-86-91.md#task-512-ports-and-business-rules-out-of-the-adapters)
- [Task 513: Domain rules onto entities, and context packages](tasks-86-91.md#task-513-domain-rules-onto-entities-and-context-packages)
- [Task 515: Stricter use of Either and UseCaseError](tasks-86-91.md#task-515-stricter-use-of-either-and-usecaseerror)
- [Task 516: Gaps from the architecture review](tasks-86-91.md#task-516-gaps-from-the-architecture-review)
- [Task 91: Browser tests for My Table](tasks-86-91.md#task-91-browser-tests-for-my-table)
- [Task 514: Rename the api module to app](tasks-86-91.md#task-514-rename-the-api-module-to-app)
- [Changes without a task](tasks-86-91.md#changes-without-a-task)

## [Tasks 90, 92 and 93](tasks-90-93.md)

- [Task 92: Halves on the leaderboard](tasks-90-93.md#task-92-halves-on-the-leaderboard)
- [Task 93: Start a longer contest at any upcoming sprint](tasks-90-93.md#task-93-start-a-longer-contest-at-any-upcoming-sprint)
- [Task 90: Registration and swap rules by season phase](tasks-90-93.md#task-90-registration-and-swap-rules-by-season-phase)
- [Changes without a task](tasks-90-93.md#changes-without-a-task)
