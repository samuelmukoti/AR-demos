# Kitewake · deviations from PLAN.md

One line each. Pragmatic calls made during implementation, and anything cut.

- Engine: metre points (1/m) are not multiplied by the chain or Duet; only event points (spools, rows, turns, grazes, overflow) are.
- Engine: a fork with no choice is an ordinary impact, so an active Shell or hit immunity absorbs it (the plan says "costs a hit"); it still breaks no chain when protected.
- Engine: a "perfect turn" (seam pulse) is defined as taking the gold branch.
- Engine: when the centre lane is blocked both neighbours are equally central, so the tie goes to the row-parity side (even row id → left), the same side the spool trail uses.
- Engine: with the specified dimensions a comb can never be grazed (folded crown 0.38 vs comb edge 0.62 = 0.24 m > 0.12 m); kept as specified rather than changing the geometry.
- Engine: stance changes split at tick boundaries (a command takes effect at the start of its tick, expiry after that tick's sweep), which keeps the swept test exact and linear inside each tick.
- Engine: training also freezes on the Shell activation prompt (31.5 s) and on the first fork (36 s), so every teaching beat waits for the player; auto-demonstration after 3 s (180 frozen ticks) covers both.
- Engine: dwell (eye/head) commands are passed to `Run.tick` separately from direct commands instead of through one mixed list, so "direct beats dwell" holds even inside one tick.
- Engine: hand recogniser waits for 50 ms of fresh history after any evidence reset before it can classify, so a reacquired or gap-split hand never produces a flick from a position jump.
- Engine: pinch is also suppressed while the hand is displaced more than 35 mm from rest (plan: "palm within 35 mm of rest"), and while a flick is latched.
- Recipes: the visible-part budget is computed as all always-on pools + 4 obstacle rows of the heaviest template + 12 of the heaviest reward + one floater variant = 198 parts (≤ 200); spools and capsules are 2 parts each and masts 1 part to fit.
- Recipes: 91 pooled roots in total (≤ 96).
- App: M2 (Preview) and M3 (phone AR) landed in one commit, because the stage dispatcher, HUD and AR placement share the same files; both gates were run on that commit.
- App: on ARCore phones the game opens in Preview with AR one tap away (ModeSwitcher), like Spotlight; AR placement adds friction to a quick retry loop. XR devices still start spatial.
- App: swipes fire as soon as they pass 32 dp with 1.25× dominance inside 350 ms, instead of on lift-off, for lower latency; one swipe per pointer.
- App: tapping a spool's projected icon to focus it works in Preview; in AR and XR the Focus button (and gaze in XR) targets the nearest eligible spool instead.
- App: arrow buttons are off by default on phones (swipe is primary) and can be enabled in Settings or the pause card; they are always shown in the XR control panel.
- App: the countdown is three 0.7 s beats driven by the renderer's frame clock; the simulation does not tick during it.
- XR: session features are configured with `session.config.copy(handTracking = …, eyeTracking = …, deviceTracking = …, planeTracking = …)` (the API the rest of the suite already compiles against) rather than `Config.Builder`; each feature is tried separately and only the failing one is dropped.
- XR: CUT the 3D menu tokens (triangle / sun) with 850 ms gaze dwell. Menus stay on spatial panels driven by pinch, point and the puck; gaze is used in play for fork beacons and spool focus. Reason: time, and it needs a second spatial scene before a run exists.
- XR: hand calibration is optional before Start (buttons always work); after a hand-loss pause, 400 ms of stable neutral counts as the explicit Resume and starts the countdown.
- XR: look calibration shows the gold beacon at centre, then left and right at 1.5× the fork-beacon offset, 400 ms each; a failure restarts from centre rather than disabling look.
- XR: HUD and control panel offsets (HUD +300 dp up, controls −330 dp down) and the pad offset (0.32 m below and 0.15 m nearer than the recommended content box centre) are first guesses that need tuning on an Aura.
- XR: hand joints are read from `Hand.state.value` on every `session.state` update and timed with `CoreState.timeMark`; a 2 s window with no tracked hand marks Hands as "Not seen" in the status line without disabling the feature.
- App: the merged manifest gained INTERNET from a rendering/AR dependency; it is removed with `tools:node="remove"` so the app stays offline as planned. ACCESS_NETWORK_STATE and WAKE_LOCK from libraries are left in place.
- App: frame-budget fallback measures simulation + transform submission per frame (p95 over 120 frames, 5 ms budget) and degrades sparks → half scenery → ghost after 2 s over budget; it never removes gates.
- Hub: Kitewake card added (gold accent, folded-wing illustration); Hub bumped to 0.2.0 / code 2. The README points to building the 0.2.0 APKs from source until a release is cut (no tag or release was created).
