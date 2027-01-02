# Prediction Page UI States & Banners

This document explains the UI state management and banner logic for the predictions page (`/predictions/user/me`, `/predictions/user/guest`). Round navigation and refresh reload the page fragment via HTMX through `/my-table`.

> **Note on copy**: banner text and emojis shown here are illustrative — the wording is tuned continually based on feedback. The *conditions* and *sentiment* are the contract; the exact strings live in the templates.

The browser tests in `app/src/test/java/com/ligitabl/app/ui/mytable/` pin the behaviour described here. See [ui-tests.md](ui-tests.md).

## Table of Contents

- [Game Mechanics Overview](#game-mechanics-overview)
- [Season Phases & Setup Mode](#season-phases--setup-mode)
- [Registration](#registration)
- [Round States](#round-states)
- [Season Completion](#season-completion)
- [Edit Modes](#edit-modes)
- [What the Script Is Told](#what-the-script-is-told)
- [Banner Display Logic](#banner-display-logic)
- [Decision Tree](#decision-tree)
- [Swap Rules](#swap-rules)
- [Round Navigation Logic](#round-navigation-logic)
- [Interactive vs Historical View](#interactive-vs-historical-view)
- [My Season](#my-season)
- [Examples by Scenario](#examples-by-scenario)
- [Implementation Files](#implementation-files)

## Game Mechanics Overview

### Core Concepts

**Round Lifecycle:**

1. **Open** — users can create and modify predictions
2. **Locked** — matches in progress, predictions locked (with exceptions, see below)
3. **Completed** — all matches finished, awaiting scoring
4. **Finalized** — results scored; brief window before the season pointer advances
5. **Advanced** — season pointer moved to the next round (or, on the last round, the season is complete)

**Swap Allowances** (how many swaps a single submission may contain):

| Context                              | Swaps allowed | Counts toward cooldown?                    |
| ------------------------------------ | ------------- | ------------------------------------------ |
| One-time setup, in play              | any number | Never counted as swaps, but saving starts the cooldown |
| One-time setup, pre-season           | any number | Never counted as swaps, but saving starts the cooldown |
| Pre-season swap, after the setup     | 1             | Yes — 24h cooldown. Not in the swap history |
| Opening-round window (each new round)| up to 2       | Yes — cooldown starts after                |
| Regular swap                         | 1             | Yes — 24h cooldown                         |

### One-Time Setup

Signing up or in registers the player (see [Registration](#registration)). Their table then has `SeasonPrediction.setupAvailable = true` until they save it once.

- `POST /seasonprediction` (`CreatePredictionUseCase`) saves the setup. It takes any number of swaps, including none, and records none of them in the swap history.
- Saving sets `lastSwapAt = now`, even with no swaps, so the 24h cooldown starts.
- It also makes the saved table the player's `initialRankings`, sets `rankingsRound` and `openingCommittedRound` to the round it is first scored in (0 in pre-season), and clears `setupAvailable`.
- That round is the current one while it is open, and the next one once it has locked: see [Registration](#registration).
- Until it is saved, opening and regular swaps are refused with `UseSetupFirst`.
- An untouched setup doesn't stop the table playing: it is scored as it stands.

### Pre-Season Swap

**Condition:** the season is in pre-season, the setup is used and the cooldown is over (`SeasonPrediction.preSeasonSwapEligibility`)

- `POST /seasonprediction/preseason-swap` (`PreSeasonSwapUseCase`) makes one swap and restarts the 24h cooldown.
- It changes both `currentRankings` and `initialRankings`, and isn't recorded in the swap history.
- The table stays at round 0, so the player still has round 1's opening window, even with a cooldown running.
- It doesn't look at the rounds: they may not be configured yet.

### Next Swap Bonus

**Condition:** the setup is used, the season is in play and `lastSwapAt == null` (`UserPredictionViewData.nextSwapFree`)

Saving the setup always sets `lastSwapAt`, so the "✨ Next Swap Available!" banner only reaches players who joined with no swaps before the setup existed. Their first real swap is free (no 24h wait). After it's used, the cooldown applies.

### Opening-Round Swap

Once the setup (or an older player's next-swap bonus) is spent, each new round grants a one-time opening window:

**Condition:** the user has swapped before, the **target round** is `OPEN`, and `openingCommittedRound < targetRound` (`SeasonPrediction.openingSwapEligibility`, asked through `EditModeResolver`).

- The target round (`SeasonPrediction.swapTargetRound`) is the next round for a user who joined, or saved their setup, while the current one was locked, and the current round for everyone else.
- `openingCommittedRound == 0` marks rows older than that column. For those, the window is open when `rankingsRound` is not the target round.
- The window ignores a 24h cooldown still running from the round before.

- Allows **up to 2 swaps** in a single Update; cooldown starts after.
- `SeasonPrediction.swapEligibility` enforces ordering: after the setup and any bonus, the opening window must be used before cooldown swaps (`UseOpeningWindowFirst`), otherwise the 24h `CooldownActive` check applies.
- Submitting commits `openingCommittedRound` to the target round, closing its window.

### Swap Cooldown

- 24 hours (`SeasonPrediction.SWAP_COOLDOWN`), keyed off `lastSwapAt`.
- A player who has never swapped has no cooldown.
- Status indicator shows "Cooldown active - Xh remaining", with the time from `SwapCooldownText.remainingTime`.

## Season Phases & Setup Mode

The season has a derived 4-value phase, `SeasonState` (`Season.getSeasonState()`), computed from `completed`, `startDate`/`endDate`, `preSeasonOpensAt`, and `predictionsOpenAt`:

| Phase        | Template flag | Meaning                                                                 |
| ------------ | ------------- | ----------------------------------------------------------------------- |
| `IN_PLAY`    | `isInPlay`    | Season active, predictions open — the normal state                      |
| `PRE_SEASON` | `isPreSeason` | Upcoming season promoted, pre-season open, predictions not yet open     |
| `OFF_SEASON` | `isOffSeason` | Between seasons (completed & past end, or before start with nothing open) |
| `INACTIVE`   | `isInactive`  | Fallback — none of the above apply (e.g. successor season not configured). Treated like setup mode. |

**Setup mode** is orthogonal to the phase: `Season.isInSetupMode()` = `mainContestId == null` (the main contest is detached into `detachedContestId` while an admin reconfigures fixtures). Template flag: `seasonInSetupMode`.

**Season-level banners** (in `predictions.html`, around the access banners):

- 🛠️ **Setup mode** — `seasonInSetupMode && !isGuest`: "an admin is reconfiguring this season's fixtures. Swaps and new entries are paused."
- 🛠️ **Inactive** — `!seasonInSetupMode && isInactive && !isGuest`: "This season isn't active right now."
- ✅ **You're Registered!** (green) — `isPreSeason && !isGuest && joinedAtRound != null`: the setup copy while it can still be saved, otherwise "Your table is set", with the swap allowance, or the time left on a cooldown. Both show when predictions open, with a countdown.
- 🚀 **Pre-Season CTA** (indigo) — `isPreSeason` for everyone else, guests above all: sign up to save the table, with a countdown ("Competition starts in N days" via `daysToPredictions` / `predictionsAboutToStart`).
- 🌙 **Off-Season** (slate) — `isOffSeason`: pre-season countdown (`daysToPreSeason` / `preSeasonAboutToStart`) or "dates haven't been announced yet."

**Gating**: the access-banners fragment and the round-state header indicators only render when `isInPlay || isOffSeason`. Pre-season and setup/inactive states rely on their own banners.

A debug panel dumping all flags is available via `?debug=1`.

## Registration

`EnsureRegisteredUseCase` is the only code that creates a player's `SeasonPrediction` and main-contest `Entry`. A player who already has a table keeps it.

**What calls it**

- `RegisterOnSignIn`, after signup, form login, Google sign-in and a remember-me login. It is best effort: a failure is logged and the sign-in goes ahead. REST login doesn't register the player, and neither does an admin impersonating them.
- `CreatePredictionUseCase`, for a player whose sign-in didn't register them. If the setup is then refused, they stay registered with it unused.

Nothing registers a player who doesn't sign in.

**Where the player starts**

| Season | `rankingsRound` and `Entry.joinedAtRound` | Starting table |
| ------ | ----------------------------------------- | -------------- |
| Pre-season | 0 | The season's initial rankings |
| In play, current round open | The current round | Standings from two rounds back (the initial rankings before round 3) |
| In play, current round locked or later | The next round | Same |

Nobody is registered, by any route, when the season is completed, in setup mode, neither in pre-season nor in play (`SeasonNotOpen`), or has no table to start from because its initial rankings aren't loaded (`NoStartingTable`). Signing in after the last round has locked is too late as well (`Ended`).

**Round 0 is a bookkeeping marker, not a scoring exclusion.** `FinalizeRoundUseCase` fetches predictions with `rankingsRound <= round.position` (on a recompute, also anyone with a submission for that round, because swaps move `rankingsRound` forward), so a pre-season table is fully scored from the first finalized round. If the player never returns, it plays as it is.

**Saving the setup while the round is locked.** It counts from the next round (`SeasonPrediction.setupRound`). If the player is already in the locked round, `CreatePredictionUseCase` first stores the table they have as that round's `RoundSubmission`. `FinalizeRoundUseCase` scores a stored submission rather than taking a new one, so the locked round's score can't change. Until it is scored, the public page and the leaderboard's player details show the stored table, and the player's own page shows the new one. Once the last round has locked the setup is refused (`Ended`).

**The setup on the page.** `GetUserPredictionUseCase.buildCurrentRoundView` shows the player's own table. The edit mode is `SETUP` until it is saved. Once the last round has locked there is no round left for it, so the mode is `NONE` and the table is read-only. A guest draft is imported only in `SETUP`, and login clears it once the setup is used. It replaces any unsaved draft of the player's own, because it is always newer.

**Unsaved drafts.** The player's changes are kept in localStorage under `ligitabl.prediction.<userId>` until they are saved or the round changes. A read-only table ignores them and shows the saved order. Logging out clears them; an expired session doesn't.

**Starting again from newer standings.** A player who registered some rounds ago has an older table than someone registering today would get. In `SETUP`, `latestStandings` holds that newer table when it is made of real standings and in a different order. The page then offers to start from it. `PreviewRankingsSupport.getPreviousRoundRankings` picks the starting table for registration and for this offer.

**After a pre-season setup.** The player gets one swap every 24 hours until predictions open, and can rearrange the table while the cooldown runs. When round 1 opens, they have the opening-round window like everyone else. A pre-season player who hasn't saved keeps the setup into round 1.

**Older rows.** Pre-season registrations once recorded their swaps under `round = 0` and left `lastSwapAt` null. `SeasonPrediction.latestSwapAt()` reads both.

## Round States

`RoundStatus` precedence (`GetUserPredictionUseCase.resolveRoundStatus`): `advanced` → `finalized` → match-derived (`open`/`locked`/`completed`). Lowercased into template var `roundState`.

An open round locks at its first kickoff, even while the feed still reports the match as `SCHEDULED` (`Round.computeStatusAt`, through `RoundSupport.resolveStatus`). Finalization and sync use the feed's statuses alone.

| State       | Description                          | User Actions                                              |
| ----------- | ------------------------------------ | --------------------------------------------------------- |
| `open`      | Round open for predictions           | Create prediction, swap (subject to cooldown/windows)     |
| `locked`    | First match has kicked off           | The setup can be saved, for the next round. Swaps only for players in the next round. Others can rearrange the table but not submit |
| `completed` | Matches finished, scoring pending    | Same as locked                                            |
| `finalized` | Results scored, pointer not yet moved | Same as locked; brief transitional state                  |
| `advanced`  | Pointer moved on (mid-season) or season complete (last round) | Read-only                        |

**Header state indicator** (shown only when `isCurrentRound && (isInPlay || isOffSeason)`):

- 🟢 **Open** (green) — `roundState == 'open'`
- 🔒 **Locked** (yellow) — `roundState == 'locked' || 'completed'`
- ⏳ **Finalizing** (orange) — `roundState == 'finalized'`
- 📊 **Finalized** (blue) — `roundState == 'advanced' && isLastRound` (season done)

The header also shows a **source indicator pill** when `source != 'USER_PREDICTION'` ("Current Gameweek Standings" / "Previous Gameweek Baseline" / "Last Season Baseline") and a **Refresh** button that reloads the fragment via HTMX.

## Season Completion

`seasonCompleted` is **derived, not stored** (`GetUserPredictionUseCase.buildViewData`):

```java
boolean seasonCompleted = currentRoundStatus == RoundStatus.ADVANCED && currentRound == lastRound;
```

- `lastRound = season.getMaxRounds()`.
- Mid-season, advancing a round moves `currentRoundId` forward, so the finalized round becomes historical naturally. The **last** round has nowhere to advance to — `currentRoundId` stays on it, and its `ADVANCED` status is the "season is done" signal.
- `RoundAdvancementService` deliberately leaves `season.completed` for an admin to set explicitly; the UI never reads it for this.
- Related flags: `isLastRound` (`currentRound == lastRound`), `notLastRound`, `isCurrentRoundLast`, `isLastRoundOpen`. Once the last round stops being open, editing is over for good (`RequestContext.lastRoundClosed()`).

## Edit Modes

`EditMode` says what the player can submit right now. Guest is a separate `isGuest` flag, not a mode.

| Edit mode | Swap limit | Meaning |
| --------- | ---------- | ------- |
| `SETUP`   | none       | The one-time setup can be saved now. Also a signed-in user with no entry, viewing a current round that can still be joined |
| `PRE_SEASON_SWAP` | 1  | Pre-season, with the setup used and the cooldown over |
| `OPENING` | 2          | The opening window of the round they play next is unused |
| `REGULAR` | 1          | The cooldown is over, or they have never swapped |
| `NONE`    | 0          | Nothing can be submitted: cooldown active, target round not open, season completed, not in play or in setup mode, or a historical round |

`EditModeResolver` decides it, for this page and for `GET /api/seasonprediction`. It covers the season's phase and setup mode as well as the round and the cooldown, so nothing downstream gates it again. It also says why a regular swap is refused, and when a cooldown ends. `SwapEligibilityConsistencyTest` checks that it agrees with the use cases that take the submission.

`UserPredictionViewData` carries the mode with two more answers:

- `canRearrange`: taps move teams. True in every mode but `NONE`. In `NONE` it is still true for a player whose setup is used, while the season is in pre-season or in play, out of setup mode and its last round hasn't closed, so **they can rearrange the table during a cooldown or a locked round, with submit disabled**.
- `nextSwapFree`: see [Next Swap Bonus](#next-swap-bonus).

## What the Script Is Told

The prediction editor's data attributes, read by `predictionPage` in `assets/js/ligitabl.js`:

| Attribute | Value | What it controls |
| --- | --- | --- |
| `data-edit-mode` | `editMode` | Whether submit can be enabled, the swap limit, which endpoint takes the submission, and the guest-draft import |
| `data-can-interact` | `canRearrange` | Whether taps move teams. The template uses the same flag to render the actions footer |
| `data-round-open` | `isRoundOpenForPrediction` | Which "why you can't submit" notice shows |
| `data-is-last-round` | `isLastRound` | Hides the "resumes when the next round opens" notice |
| `data-latest-order` | `latestOrderJson` | The table "Start from the GWn standings" switches to |

`Ligitabl._EDIT_MODES` holds each mode's limit and endpoint. In `NONE` the limit is 1, for planning the next single swap. The guest page always uses `SETUP`, so it has no limit.

Round flags, computed once in `UserPredictionsController.handleSuccess`:

- `isFutureRoundPrediction` = `rankingsRound != null && rankingsRound > currentRound` (they joined during a locked round and play from the next one, so they may keep swapping)
- `isRoundOpenForPrediction` = `roundState == 'open' || isFutureRoundPrediction`
- `isRoundLockedOrBeyond` = `roundState in {locked, completed, finalized}`
- `isHistoricalView` = `!isCurrentRound || (isCurrentRound && seasonCompleted)`

## Banner Display Logic

All access banners live in `fragments/access-banners.html` and render only when `isInPlay || isOffSeason`. Season-phase banners (setup, inactive, pre-season, off-season) are covered in [Season Phases & Setup Mode](#season-phases--setup-mode).

### 1. Guest Banner (yellow, "Guest Preview")

**Condition:** `isGuest == true`. Message varies:

- **Current round + open**: "Tap teams to swap and build your table — no swap limit. Sign up to save and join the competition."
- **Current round + locked/completed/finalized, not last round** (`isRoundLockedOrBeyond && notLastRound`): "👋 Matches In Progress — Tap teams to swap and build your table for the next gameweek. Sign up…"
- **Current round is last + locked/completed/finalized** (`isCurrentRoundLast && isRoundLockedOrBeyond`): "This is the final round. Matches are in progress and the season is completing. Sign up to join future competitions."
- **Current round + season completed**: "This season has completed. You can browse the results. Sign up to join future competitions."

### 2. One-Time Setup Banner (green)

**Condition:** `editMode == 'SETUP' && roundState != 'locked'`. The locked banner has its own wording for the setup.

"✨ One-Time Setup — You're in from Gameweek N! Make as many swaps as you like, then save. You only get this once."

- A player who joined in an earlier round doesn't see "You're in from Gameweek N!"
- Once the round is completed, before the next one opens, a player already in round N sees "It's scored from Gameweek N+1. Gameweek N keeps the table you have now." instead of "You're in from Gameweek N!"
- With an imported guest draft (localStorage `ligitabl.guestPrediction`), it adds "We've brought over your guest table."

The shared wording is `copy` in `fragments/setup-copy.html`, which the locked and pre-season banners use too. It expects an Alpine `imported` boolean in scope, and every caller declares it with the same `x-data`/`x-init`.

**Submit button labels** (`fragments/prediction-actions.html`, shared `submit-button` fragment):

| State | 0 swaps | n > 0 swaps |
| ----- | ------- | ----------- |
| `SETUP` | "Save My Setup" | "Save My Setup (n)" |
| otherwise | "Update Prediction" (disabled) | "Update Prediction (n)" |

The setup can be saved at 0 swaps, as the table stands. Its button opens a confirmation first (`confirm-setup`), because there is only one: "Keep Editing" or "Save Setup".

When a save is refused, the reason shows above the button (`submit-error`). It can't be dismissed: it stays until the next save starts or the page reloads.

**"Start from the GWn standings"** (`start-from-latest`) sits above the table when `latestStandings` is set, and hides while the table already matches it. "undo last" then steps back as far as those standings, and "reset all" returns to the player's own table.

### 3. Next Swap Bonus Banner (green)

**Condition:** `nextSwapFree`

It doesn't check the round, so a user who has never swapped sees it on a locked round too. There it replaces the locked banner, although submit is disabled unless they are playing from the next round.

- Default: "✨ Next Swap Available! Make your next swap without waiting 24 hours. After this, the 24h cooldown applies."
- Locked + future-round prediction (`roundState == 'locked' && isFutureRoundPrediction`): adds "Matches are in progress. Your prediction will be scored next round."

### 4. Opening Swap Banner (amber)

**Condition:** `editMode == 'OPENING'`

"⚡ Opening Swap Available — Make up to 2 swaps and hit Update — cooldown starts after."

### 5. Swap Available Banner (green)

**Condition:** `editMode == 'REGULAR' && !nextSwapFree`

"✅ Swap Available — Make a swap and hit Update — cooldown restarts after." Shown once the cooldown has run out. A next-round player sees it together with the locked banner.

### 6. Locked State Banner

**Condition:** `!isGuest && isCurrentRound && roundState == 'locked' && !nextSwapFree`

Variant selected via `lockedVariant`:

| Variant            | Condition                                 | Style  | Message                                                                 |
| ------------------ | ----------------------------------------- | ------ | ----------------------------------------------------------------------- |
| `seasonCompleting` | `isLastRound`                             | yellow | "🔒 Season Completing — This is the final round. Matches are in progress and predictions are locked." |
| `setup`            | `editMode == 'SETUP'`                     | blue   | "👋 Matches In Progress — Make as many swaps as you like, then save. You only get this once. It's scored from Gameweek N+1." A player already in round N also sees "Gameweek N keeps the table you have now." |
| `futureRoundSwap`  | `isFutureRoundPrediction && canRearrange` | blue   | "👋 Matches In Progress — Your prediction will be scored next round. You can still make swaps." After a setup saved during the lock: "Gameweek N keeps the table you had before." |
| `locked` (default) | otherwise                                 | yellow | "🔒 Round Locked — Matches are in progress. Predictions are locked until results are finalized." |

### 7. Scoring Banner (yellow)

**Condition:** `!isGuest && isCurrentRound && (roundState == 'completed' || roundState == 'finalized') && !seasonCompleted && editMode != 'SETUP'`

- Default: "⏳ Scoring — Scoring predictions. Points will be available shortly."
- In `SETUP` only the setup banner shows: it says which gameweek the setup counts from.

### 8. Historical Round Info Banner (blue)

**Condition:** `(!isCurrentRound || seasonCompleted) && !isGuest`

Also covers viewing the current (last) round once the season is complete — with a receipt/document icon when `seasonCompleted && viewingRound == lastRound`, a clock-stack icon otherwise.

- Scored: "**Gameweek N** — You scored **X** points this round." (+ score emoji)
- No score: "**Gameweek N** — Results pending." This is what a user who hasn't joined sees on any past round.

A joined user with no result for the round gets a 404 page instead ("You have no result for round N").

### 9. Status Indicator (Cooldown)

**Condition:** `cooldownRemaining != null`, which is only so when the cooldown is what stops a swap

- 🟡 **Cooldown active - Xh remaining**

There is no "ready" counterpart: each state where the user can swap has its own banner. It is hidden when the round isn't open for the user's prediction (e.g. locked in on the current round).

## Decision Tree

```
Season in setup mode or inactive? (non-guest)
├─ YES → 🛠️ Setup/Inactive banner; swaps and joins paused (edit mode NONE)
│
Season phase?
├─ PRE_SEASON → 🚀 Pre-Season CTA (guest) or ✅ You're Registered (has an entry, setup used or not)
├─ OFF_SEASON → 🌙 Off-Season banner (+ access banners below)
└─ IN_PLAY / OFF_SEASON → access banners:
    │
    Is user a guest?
    ├─ YES → Guest Banner (message varies by round state / last round / season completed)
    │
    └─ NO (authenticated)
        ├─ Setup can be saved + round not locked?
        │  └─ YES → "✨ One-Time Setup" banner (green)
        │
        ├─ Next swap bonus (older player who has never swapped)?
        │  └─ YES → "✨ Next Swap Available!" banner (green)
        │
        ├─ Opening-round window available?
        │  └─ YES → "⚡ Opening Swap Available" banner (amber)
        │
        ├─ Regular swap allowed, and not the bonus?
        │  └─ YES → "✅ Swap Available" banner (green)
        │
        ├─ Current round + locked (and no bonus)?
        │  └─ YES → Locked banner variant:
        │      ├─ last round → "🔒 Season Completing"
        │      ├─ setup can be saved → "👋 Matches In Progress" (blue)
        │      ├─ setup unused, waiting for the next round → "🔒 Round Locked — setup unlocks next" (yellow)
        │      ├─ future-round prediction → "👋 Matches In Progress — can still swap" (blue)
        │      └─ otherwise → "🔒 Round Locked" (yellow)
        │
        ├─ Current round + completed/finalized + season not complete, and no setup to save?
        │  └─ YES → "⏳ Scoring" banner
        │
        └─ Historical round, or current round with season complete?
           └─ YES → "Gameweek N — You scored X points" banner
```

The branches are independent, so more than one banner can show. See [Notes](#notes).

## Swap Rules

### Core Principle

`EditMode` is the whole answer to "what can they submit?". The page and REST show it, and each use case checks the same `SeasonPrediction` rules again when a submission arrives.

### The Future-Round Exception

When a user predicts during a locked round, their prediction activates next round (`rankingsRound > currentRound`). They may keep swapping while matches are in progress — their prediction isn't being scored this round. This is why `isRoundOpenForPrediction` includes `isFutureRoundPrediction`.

### Server-Side Enforcement (`SeasonPrediction.swapEligibility`)

Checked in this order against the target round:

```
target round not OPEN                     → RoundNotOpen
setupAvailable                            → UseSetupFirst (save the one-time setup first)
lastSwapAt == null                        → FirstSwapFree (older rows only)
opening window unused for the round       → UseOpeningWindowFirst
lastSwapAt + 24h > now                    → CooldownActive
otherwise                                 → CooldownElapsed (swap allowed)
```

### Scenario Trace: Setup Saved, Round Open

| Step                            | Edit mode | Banner / indicator        |
| ------------------------------- | --------- | ------------------------- |
| Setup not saved yet             | `SETUP`   | ✨ One-Time Setup          |
| Setup saved (any swaps or none) | `NONE`    | 🟡 Cooldown active         |
| New round opens                 | `OPENING` | ⚡ Opening Swap Available  |
| After opening swaps             | `NONE`    | 🟡 Cooldown active         |
| Cooldown expires                | `REGULAR` | ✅ Swap Available          |

### Scenario Trace: Setup Used During Locked Round (Future-Round Prediction)

GW 22 is locked (`currentRound = 22`, `roundState = 'locked'`). The user registered during it (`rankingsRound = 23`), or before it and still has the setup, which moves them to 23 when saved:

| Step                        | Edit mode | Banner                                    |
| --------------------------- | --------- | ----------------------------------------- |
| Setup not saved yet         | `SETUP`   | 👋 Matches In Progress (setup copy)       |
| Setup saved (cooldown)      | `NONE`    | 👋 Matches In Progress + 🟡 Cooldown       |
| Cooldown expires            | `REGULAR` | 👋 Matches In Progress + ✅ Swap Available |

The table can be rearranged at every step.

### Scenario Trace: Own Prediction, Current Round Locked In

`rankingsRound <= currentRound`, `roundState = 'locked'`: the edit mode is `NONE`, but the table can still be rearranged and the footer is there with submit disabled. No status indicator. The banner is the yellow "🔒 Round Locked", or "✨ Next Swap Available!" for a user who has never swapped.

On the last round the table is fixed and there is no footer.

## Round Navigation Logic

Round navigation (Previous/Next + dropdown, `fragments/round-navigation.html`) is only rendered for non-guests. It reloads via HTMX: `GET /my-table?round=N` targeting `#prediction-page`.

### MinRound

```html
minRoundForNav = ${joinedAtRound != null && joinedAtRound <= currentRound
    ? joinedAtRound : currentRound}
```

`joinedAtRound` is the main-contest `Entry.joinedAtRound` — the round the user joined at, clamped to ≥ 1 in `GetUserPredictionUseCase`. It is **not** `SeasonPrediction.rankingsRound`: since swaps update `rankingsRound` (it marks the round `currentRankings` belong to), `rankingsRound` is no longer a stable join marker and must not drive navigation.

1. **No entry** (`joinedAtRound` is null) → only the current round.
2. **Has a prediction** → can page back to `joinedAtRound`, capped at `currentRound`.
3. Pre-season registrations carry `Entry.joinedAtRound = 0` permanently (saving the setup doesn't change it), but round-0 rows are scored from round 1 — the clamp maps 0 → 1.
4. The `<= currentRound` cap means future join rounds (prediction made during a locked round for the next round) never appear.

### MaxRound

Always `currentRound` — future rounds never appear in the dropdown, even when a prediction targets one.

### Jump to Current

`showJumpToCurrent = !isCurrentRound` — appears when viewing a historical round.

## Interactive vs Historical View

The table switches on `isHistoricalView = !isCurrentRound || (isCurrentRound && seasonCompleted)`:

- **Interactive table** (`!isHistoricalView`): the current round while the season is ongoing — open, locked, completed, finalized. Whether it takes taps is separately gated by `canRearrange`, and submitting by `editMode`.
- **Historical view** (`isHistoricalView`): past rounds, or the current (last) round once the season completes. Static table with hit indicators, a colour key counting the picks in each band, total hits/score/zeroes, season best, and sprint best (`fragments/prediction-historical-view.html`).

Mid-season finalized rounds become historical naturally when the pointer advances; only the last round stays "current" after finalization — that's the `seasonCompleted` case.

Also on the page: a results banner loaded via HTMX (`/my-table/latest-result-banner`) when `isCurrentRound && !isGuest`, and a collapsible swap-history section when the user has swaps for the viewed round.

## My Season

`/my-table/season` charts the signed-in player's own gameweeks in the current season. Nobody else can see it. A visitor who isn't signed in goes to `/my-table`.

- **Links:** the "My Season" pill on My Table, shown once the player has a past gameweek, and the More menu, always there when signed in.
- **Which gameweeks:** scored ones, up to the same cut-off as the leaderboards. A finalized gameweek stays out until the season moves past it.
- **Range:** opens on the last two sprints with a scored gameweek, or shows the season, one sprint, or From one sprint's start to another's end (`SeasonRange`). It is in the link (`?from=10&to=14`), widened to whole sprints. A range with nothing scored gets the opening one. Only sprints with a scored gameweek are offered, and nothing is until there are two.
- **Points line:** the axis covers the scores in view, not zero to the maximum. A missing gameweek breaks the line. Hovering a dot labels it with its points; clicking, tapping or the arrow keys also change the summary above, the only place with the grade. Two dashed lines are the average scores for the same gameweeks as the two columns below, grey for the left and indigo for the right. Each covers its own gameweeks, or the full width when one sprint is picked. The key names their sprints, or their gameweeks while there is only one sprint.
- **Sprint boxes:** solid when it is all that is showing, tinted when it is part of a longer range. Tapping one always shows just that sprint.
- **Bands:** the same four as the results banner, from `RoundResult.hitDistribution()`. Each row says what its band means, such as "2–3 places off".
- **Teams:** the five with the most points lost in the range and the five with the fewest. With fewer than ten teams the lists shrink, so no team is in both.
- **Small bars:** one per gameweek in the range, paler for those in the left average. Hovering or tapping one says what that gameweek cost.

Two averages sit beside each row, headed with the gameweeks they cover. The right one is the last sprint in view and the left one is the rest of the range. A single sprint has no rest, so its left one is the sprint before it, or the last one the player has scores in. After gameweek 18:

| Showing | Left | Right |
| --- | --- | --- |
| Opening range (S3 and S4) | GW10–14 | GW15–18 |
| Season | GW1–14 | GW15–18 |
| GW5 to GW14 | GW5–9 | GW10–14 |
| S3 | GW5–9 | GW10–14 |
| S1 | none | GW1–4 |

That left average is the only thing on the page from outside the range. The points line draws it too, and its axis stretches to fit.

## Examples by Scenario

### 1. Guest, Current Round Open

`isGuest`, `roundState = 'open'` → Guest Banner ("build your table — no swap limit… Sign up"), interactive localStorage-backed table, comparison options, Sign Up CTA footer. No round navigation.

### 2. Pre-Season, Setup Not Used

`isPreSeason`, `SETUP` → ✅ You're Registered with the setup copy and countdown, interactive table, submit saves the one-time setup (round 0). Guests see the 🚀 Pre-Season CTA. No access banners (not in play).

### 3. Pre-Season, Setup Used

`isPreSeason`, `NONE` → ✅ You're Registered banner with predictions-open date and countdown. The table is fixed and there is no footer.

### 4. New Player, Round Open

`SETUP`, `roundState = 'open'` → "✨ One-Time Setup" banner, interactive table, submit asks for confirmation and saves the setup.

### 5. New Player During Locked Round

`SETUP`, `roundState = 'locked'` → blue "👋 Matches In Progress" locked-banner variant (`setup`); user can still submit; prediction activates next round.

### 6. Older Player Who Has Never Swapped

`REGULAR`, `nextSwapFree` → "✨ Next Swap Available!" banner; one free swap, then 24h cooldown.

### 7. New Round Opens, Bonus Already Spent

`OPENING` → "⚡ Opening Swap Available" banner; 1–2 swaps in one Update, then cooldown. A cooldown still running from the last round doesn't block it.

### 8. Future-Round Prediction During Locked Round

`rankingsRound > currentRound`, `roundState = 'locked'` → blue "👋 Matches In Progress — you can still make swaps", plus "✅ Swap Available" or the cooldown indicator. A user who has never swapped sees only "✨ Next Swap Available!".

### 9. Current-Round Prediction, Round Locked

`rankingsRound <= currentRound`, `roundState = 'locked'` → yellow "🔒 Round Locked"; table can be rearranged, submit disabled, no indicator.

### 10. Matches Completed, Scoring

`roundState = 'completed'` or `'finalized'`, `!seasonCompleted` → "⏳ Scoring" banner; table can be rearranged, submit disabled. A player who starts in the next round also sees "✨ One-Time Setup" and can save it.

### 11. Last Round Advanced (Season Complete)

`roundState = 'advanced'`, `isLastRound` → `seasonCompleted = true`; header shows 📊 Finalized; historical view of the final round with "Gameweek N — You scored X points" banner (receipt icon); guests see "This season has completed." and keep a playable table.

### 12. Viewing a Historical Round

`!isCurrentRound` → "Gameweek N — You scored X points" (or "Results pending"), historical view, round navigation with Jump to Current.

### 13. Setup Mode

`seasonInSetupMode` → 🛠️ banner; the edit mode is `NONE`, so there is no setup, bonus or opening banner, no status indicator, no swaps and no actions footer, whatever the round state. With the main contest detached, a joined user is treated as having no entry, so they see the baseline table and not their own. Guests see no difference.

## Implementation Files

**Templates**

- `app/src/main/resources/templates/predictions.html` — page, header indicators, season-phase banners, navigation, table wiring
- `app/src/main/resources/templates/fragments/access-banners.html` — all access banners + status indicator
- `app/src/main/resources/templates/fragments/setup-copy.html` — the one-time setup wording, shared by the setup, locked and pre-season banners
- `app/src/main/resources/templates/fragments/swap-instructions.html`, `fragments/prediction-actions.html` — swap-limit copy, submit button, setup confirmation, "Start from the GWn standings"
- `app/src/main/resources/templates/fragments/round-navigation.html`, `fragments/prediction-table.html`, `fragments/prediction-historical-view.html`
- `app/src/main/resources/templates/my-season.html`, `fragments/my-season-range.html`, `fragments/my-season-trends.html` — My Season; its scripts are `Ligitabl.mySeasonPage` and `Ligitabl.trendRow`

**Controllers / Use Cases**

- `app/.../web/predictions/userpredictions/UserPredictionsController.java` — builds every template flag (`handleSuccess`)
- `app/.../usecase/prediction/getuserprediction/GetUserPredictionUseCase.java` — `seasonCompleted` derivation, `showAsHistorical`, the current-round and historical views
- `app/.../usecase/prediction/shared/EditModeResolver.java`, `EditMode.java`, `EditState.java` — what can be submitted now, and why not
- `app/.../usecase/prediction/shared/PreviewRankingsSupport.java` — the starting table
- `app/.../usecase/prediction/createprediction/CreatePredictionUseCase.java` — saves the one-time setup
- `app/.../usecase/prediction/ensureregistered/EnsureRegisteredUseCase.java`, `RegisterOnSignIn.java` — create the table and entry
- `app/.../usecase/prediction/makeswap/MakeSwapUseCase.java`, `.../roundopeningswap/RoundOpeningSwapUseCase.java` — single and opening-window swaps
- `app/.../usecase/prediction/getmyseason/GetMySeasonUseCase.java`, `app/.../web/predictions/myseason/PointsChart.java` — My Season's figures, and where the line and dots go
- `app/.../usecase/round/finalizeround/FinalizeRoundUseCase.java` — round submissions/results, `countSwapsInRound`

**Domain (model module)**

- `model/.../domain/league/Season.java`, `SeasonState.java` — season phases, setup mode
- `model/.../domain/prediction/SeasonPrediction.java` — swap rules (`swapEligibility`, `openingSwapEligibility`), `openingCommittedRound`

## Notes

- Banner copy and emojis in this doc are illustrative; conditions are authoritative.
- Usually one banner shows at a time. These show together:
  - "✨ One-Time Setup" and "⏳ Scoring": setup not saved, matches finished, playing from the next round.
  - "👋 Matches In Progress" and "✅ Swap Available": next-round player, cooldown over.
  - "Gameweek N" and "🌙 Off-Season": last round over and the season closed.
- Guests never see round navigation, the status indicator, or the actions footer.
- `seasonCompleted` = last round is current and `ADVANCED`; `season.completed` itself is an explicit admin action the UI doesn't read.
- Thymeleaf best practices (explicit boolean comparisons, `th:block` around `th:if` + `th:replace`) are documented in `docs/backend-dev.md`.
