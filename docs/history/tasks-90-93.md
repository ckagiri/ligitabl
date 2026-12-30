# Tasks 90, 92 and 93

2026-12-29 to 2026-12-30. Previous: [Tasks 86–91](tasks-86-91.md). Index: [README](README.md).

Tasks 92 and 93 add ways to split a season into boards: halves on the main leaderboard, and longer private
contests that start partway through a quarter. They were built on one shared branch and shipped together
(#328), after pinning the pages in browser tests so that the feature showed up as a small edit to them.

Task 90 gives joining and swapping one set of rules for the whole season. It had its own shared branch,
because its parts only made sense to players together. Its browser tests came first too, as
[Task 91](tasks-86-91.md#task-91-browser-tests-for-my-table).

Entries are in the order the work was done.

## Task 92: Halves on the leaderboard

2026-12-29 · #323, #324

The leaderboard has a Halves tab, with H1 (GW 1–19) and H2 (GW 20–38). It appears once GW 20 is the
current round and stays until the season ends. Before that, H1 would only repeat the full season, so
`?phase=H1` returns the same 400 as an unknown phase.

The check uses the current round itself. The rest of the page picks its current board from the last
finalized round, so while GW 20 is under way H1 is still current and H2 is marked as next.

`PhaseRules.halvesOf` works the halves out from the quarters. They aren't stored with the competition's
phases: those are JSON, and an older image couldn't read a stored `HALF` after a rollback. A contest's
"H1" or "H2" label uses the same method, so a half is defined once.

The rows of quarter and sprint chips were near-copies. All three rows now use
`fragments/leaderboard-phase-chips.html`.

Two problems with going back and forward were fixed on the way:

- Back to the plain `/leaderboard` URL changed the URL but left the previous board showing. It now
  restores the board that visit opened on.
- Moving while a board was still loading could leave the page stuck on "Loading…". htmx queued the second
  request against a table that the first response then replaced. A new load now cancels the one running.

My Contests, the podium emails and private contests have no halves.

## Task 93: Start a longer contest at any upcoming sprint

2026-12-29 · #326, #327

A private contest longer than one sprint had to start at a quarter's first sprint. Once Sprint 1 was under
way, the longest contest left was Q2–Q4. Now it can start at any sprint that can still be picked, and end
on that sprint, or at the end of that quarter or a later one. Members still score from the round they join.

A contest from Sprint 2 to Sprint 8 covers only part of Quarter 1. A "partial quarter" board would repeat
Sprint 2, because every quarter has two sprints, so the sprint sits directly under Overall:

```
Overall          GW 5–38
├── Sprint 2     GW 5–9
├── Quarter 2    GW 10–19
├── Quarter 3    GW 20–29
└── Quarter 4    GW 30–38
```

Several places assumed that a contest is made of whole quarters:

- **Overall board:** a contest has one unless its window is exactly one sprint or one quarter.
  `PhaseRules.sprintOrQuarterSpanning` decides, for both the segment menu and the board a contest reopens
  on. Counting the quarters in the window gave the wrong answer for Sprint 2 to Sprint 4.
- **Label:** these windows show a sprint range, such as `S2-8`. They would have been labelled "FS" or "H1".
- **Remembered quarter:** a contest that begins with such a sprint opens on it until its first whole
  quarter is under way, including before the contest starts. The plan was to open on the first quarter
  before the start. A round only counts once it is finalized, so that would have shown an empty Quarter 2
  through the contest's first round.
- **Renewal:** the default end keeps the original's length, rounded up to the end of a quarter. Sprint 2
  to Sprint 4 renews to Sprint 5 to Sprint 8. A one-sprint contest still renews into one sprint by
  default, and the owner can now pick a later end whichever sprint that is.

A one-sprint contest shows its sprint as plain text. It had a menu button that opened a list of one.

A contest has no halves inside it. GW 1–19 is Overall, Quarter 1 and Quarter 2.

## Task 90: Registration and swap rules by season phase

2026-12-29 to 2026-12-30 · #329–#337

What a new player could do used to depend on when they arrived. They had to submit a table to join, with at
most five swaps, and anyone who registered in pre-season went through a separate merge once the season
opened. Now signing up or signing in enters them, and everyone gets one setup with no swap limit:

| When | What a player can do |
|---|---|
| Off-season | Create an account. They are entered when they next sign in, or when the season starts |
| First table, in pre-season or in play | The one-time setup: any number of swaps, saved once |
| Pre-season, after the setup | One swap every 24 hours |
| A new gameweek opens | Up to two opening swaps in one update |
| Rest of the season | One swap every 24 hours |

**Registration.** `EnsureRegisteredUseCase` creates the table and the entry. Every way of signing in on the
site uses it, and so do the auto-join jobs. If it fails, the sign-in still goes through. It refuses until
the season's initial rankings are loaded, because a player registered before then would have kept an empty
table.

**The setup.** `c_setup_available` on the prediction says whether a player still has it. Swaps wait until it
is saved. It starts the 24-hour cooldown, takes the place of that gameweek's opening swaps, and isn't
recorded in the swap history. It can be saved while a gameweek is locked, and then counts from the next
one. A player already in the locked gameweek is still scored in it on the table they had: that table is
stored before the new one replaces it. Once the final gameweek locks, it can't be saved.

The setup stays unlimited in mid-season. A late joiner can copy the live table, but the table moves every
gameweek, and building one gets them used to swapping.

**Existing players.** Those who registered in pre-season and hadn't swapped since predictions opened were
given the setup too (#334). They keep their table until they save it, and their past scores don't change.
Reverting the code doesn't undo that migration.

**Pre-season swaps** (#335) change the initial table as well as the current one. The player stays at round
0, so Gameweek 1's opening swaps are still there. The plan made the table read-only during the wait. It can
be rearranged instead, as it can during a cooldown in the season.

**What a player can edit** is decided in `EditModeResolver`, for both the page and REST.
`SwapEligibilityConsistencyTest` checks that it agrees with the use cases that take the submission.

**Ties** (#329). Fewest swaps used to win a tie, which rewarded not playing. After points and zeroes, the
order is now best single gameweek, then the latest swap. The plan was for the earliest to win, which would
also have rewarded holding back. The time is stored on each round's result when the round is first
finalized, so a later swap can't reorder an old board. The migration filled it in for past rounds, so an
old board can change where swap count had settled a tie. The final-table game still goes to the table
settled earliest.

**Drafts.** Four problems were fixed on the way (#332):

- An unsaved setup was still shown after the gameweek locked, while the saved table was being scored.
- A table built before signing in could lose to an older draft.
- Drafts stayed in the browser after logging out.
- A regular swap sent the first swap tapped, not the net one.

**Wording** (#337). The setup messages were cut to the length of the site's other banners: what you can do,
then what happens next. "Free" went from them, because it read like a price.

`SeasonPrediction.atRoundNumber` is now `rankingsRound` (#336). It is the round the current table belongs
to, and it read like the round the player joined. The column and the REST field keep their names.

See [Prediction page](../prediction-page-ui.md) and [Leaderboard](../leaderboard.md).

## Changes without a task

- The impersonation overlay covered the page for every visitor while a leaderboard or contest board, or
  another round, was loading (#325). `htmx.ajax()` without a source marks `<body>` as the element making
  the request, and the overlay showed under any marked element. It now shows only when it is itself the
  request's indicator.
- `make test-model-domain` compiles again (#325). The `no-jooq` profile left out all of `infra`, and now
  leaves out only the `*PersistenceAdapter` classes.
