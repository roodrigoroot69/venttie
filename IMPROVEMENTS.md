# Improvement Plan — Pet Assistant

Consolidated from the full-codebase audit (2026-07-03), the redesign/idle-animations work, and everything learned validating the permission bridge. Status legend: each item says why it matters and the concrete fix. Ordered by priority.

---

## P0 — Protect the work and the user (do first)

### 0.1 Put the project under git
The project is NOT a version-controlled repo. One bad edit or deletion is unrecoverable (we already had one image-scare). **Fix:** `git init`, commit everything, add `.gitignore` (`build/`, `.gradle/`, `.kotlin/`, `.DS_Store`). Cheap, instant, removes the biggest risk in the project.

### 0.2 Startup save clobbers the pet's saved position (audit #1 — HIGH)
`Main.kt` — the `snapshotFlow { listOf(scale, volume, sounds, character) }` effect emits immediately on launch, before the position-restore effect has moved the window, so the config is rewritten with the default location. A plain "open → quit" session loses the position. **Fix:** `.drop(1)` on the flow, or persist only non-position fields from this path (merge with last-known x/y).

### 0.3 Pending task-event bugs that corrupt the human-in-the-loop flow
- **Task events clobber a pending permission bubble (audit #6):** `PetViewModel.enter/enterTransient` replace `Bubble.Permission` when a task message arrives → the Sí/No window vanishes and the agent blocks until the 30s auto-deny. **Fix:** never replace a `Permission` bubble with an `Info` bubble.
- **Event racing (audit #2):** `WsServer` launches one coroutine per frame on a multithreaded dispatcher; ordering isn't guaranteed and the unsynchronized `transientJob` can leak a stale timer that yanks the pet to IDLE mid-task. **Fix:** handle non-permission events inline in the read loop (launch only for `PermissionRequest`), and confine timer state to one dispatcher.
- **Duplicate requestId race (audit #9):** `PermissionManager.await`'s `finally` can remove a *newer* request's deferred. **Fix:** two-arg `pending.remove(requestId, deferred)`.

### 0.4 Config durability (audit #10, #11)
- Non-atomic `writeText` → a crash mid-write corrupts config (all settings silently reset). **Fix:** temp file + `Files.move(..., ATOMIC_MOVE)`.
- Debounced saves are lost on quit (changes made <350ms before exit vanish). **Fix:** `AppConfig.flush()` called from the exit paths.

---

## P1 — Performance

### 1.1 Sprite memory: ~63 MB of decoded bitmaps for one character
15 corgi PNGs at 1024² decode to ~4 MB each and are cached forever; every new character multiplies this, and the pet window renders at ~220 px. **Fix:** downscale at load time in `Sprites` (e.g. to 512², or 2× the current window size) before converting to `ImageBitmap`; also swap the tray icon to a small pre-scaled variant. ~4× memory reduction, zero visual cost.

### 1.2 Cache static drawBehind work
The settings/picker desk backdrop redraws its dot grid (hundreds of `drawCircle`) and the screen redraws scanlines on every animation frame — and the settings screen animates constantly (bob). **Fix:** `Modifier.drawWithCache` (or render once into an `ImageBitmap`) for the dot grid and scanlines.

### 1.3 Startup niceties (audit #14)
`advertisePort` runs `runBlocking` on the UI thread (freezes first paint while the socket binds) and the `port` file is never deleted on exit (bridges dial a dead/reused port). **Fix:** advertise from `appScope`; delete the file in `WsServer.stop()`.

### 1.4 Audio line leak (audit #7)
`SoundPlayer` never closes the `SourceDataLine` in a `finally`; repeated playback errors exhaust mixer lines until all sound dies. **Fix:** try/finally around open/write/drain in `playSamples` and `playFile`.

---

## P2 — Design & UX coherence

### 2.1 PermissionPrompt is the last un-redesigned window
Settings and the picker got the console identity; the permission window — the most *important* one, it's the human-in-the-loop moment — is still the old flat cream style. **Fix:** restyle with `ConsoleTheme` (desk + device + `PIP · PERMISO` wordmark, Press3D Sí/No buttons — Sí grape, No danger). Small job now that the theme components exist.

### 2.2 Finish the idle-animations set
- Walking art still missing (`walk_1..4.png`, side view facing right — prompts in `openspec/changes/add-idle-animations/art-prompts.md`); the walk code is live and turns on automatically.
- Consider a "vista previa de actividades" in the settings screen (deferred from the change's scope).

### 2.3 Focus-stealing risk in the refocus effect
`Main.kt` — the effect keyed on `ui.bubble` calls `toFront()`/`requestFocus()` on *every* Info-bubble change, not just when an auxiliary window closes; on Windows/Linux this can repeatedly yank focus while the user types elsewhere. **Fix:** derive `auxOpen` and act only on its `true → false` transition (`snapshotFlow` + `distinctUntilChanged`).

### 2.4 Small UX gaps
- Escape doesn't close the settings/picker windows (the mockup specified it).
- `FileDialog` instances are never `dispose()`d (audit #13) and open modally from the UI thread.
- More characters: the art pipeline (prompts → strip-checkerboard script → drop-in folder) is proven; each new pet is 5 state PNGs + optional activity frames.

---

## P3 — Bridge & tooling

### 3.1 Bridge hardening (audit #4, #12)
- `import fcntl` runs before the fail-open guard → every hook errors on Windows. **Fix:** wrap the whole body incl. the import; use `msvcrt` or skip locking on Windows.
- `fire_and_forget` has no `except` → a broken pipe breaks the fail-open guarantee. **Fix:** catch-all → `exit_open()`.
- (Resolved by newer Claude Code: `PostToolUseFailure` **is** now a real hook event — audit #3 no longer applies.)

### 3.2 Permission-bridge activation (user steps, discovered during validation)
Hooks are already installed in `~/.claude/settings.json`; they're dormant because `~/.claude/pet-bridge-disabled` (kill-switch) exists. Also change the `PreToolUse` matcher `"*"` → `"Bash|Write|Edit|NotebookEdit"` so reads don't prompt. Both are user actions (Claude can't self-modify its permission config).

### 3.3 Testing & process debt
- **Zero tests.** The most valuable, cheapest wins: `PetViewModel` (scheduler timing with injected `activitiesFor`, permission-bubble preservation), `PermissionManager` (timeout, duplicate ids), `AppConfig` (legacy config load, atomic write). All were designed injectable.
- **Spec sync debt:** when `customize-pet-appearance-and-sounds` archives, promote its `settings-panel` base spec AND merge the archived console deltas (`archive/2026-07-04-redesign-settings-console/specs/*`) so the visual requirements aren't lost.
- Install the `openspec` CLI so status/instructions tooling works instead of manual artifact reading.

---

## Suggested order of attack

1. **0.1 git init** (5 min, removes existential risk)
2. **0.2 + 0.3 + 0.4** as one `fix-audit-findings` OpenSpec change (state/persistence correctness)
3. **1.1 + 1.4** (memory + audio, small isolated fixes)
4. **2.1 PermissionPrompt restyle** (fast, high visible payoff)
5. **2.2 walking art** (user) + **2.3 refocus keying**
6. The rest as time allows.
