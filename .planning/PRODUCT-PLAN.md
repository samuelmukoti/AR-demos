# Product Plan: XR Demo Suite (4 MVP apps)

Scope: WHAT each app does and how it plays. The build/technical plan is a separate document; where
this plan needs something from it, the line starts with **Tech ask**.

## 0. Suite overview

| # | Module (current) | User-facing name | One-line pitch | Flagship capability |
|---|---|---|---|---|
| 1 | `app-jenga` (rename) | **Wobblestack** | Pull a block, stack it on top, do not be the one who topples the tower. | AR tabletop game, AI + remote play |
| 2 | `app-designstudio` | **Roomcraft** | Furnish your real room with true-scale furniture and save the layout. | Plane placement, manipulation, measuring |
| 3 | `app-showcase` | **Spotlight** | Put a product on your table, spin it, recolour it, explode it into parts. | Product visualisation, hotspots |
| 4 | `app-spatialdash` | **Orbit Dash** | A mission-control wall of live data panels floating around you. | Android XR spatial panels |

Build priority if time runs short: Wobblestack, Roomcraft, Spotlight, Orbit Dash, launcher.
The game is the piece the user asked for by name, so it gets the deepest rules and tests.

### Rules that apply to every app

1. **No asset files.** Every 3D thing is a `PartSpec` recipe: a list of primitives (box, cylinder,
   sphere, cone) each with size, local transform, colour and a part id. Furniture, products and
   game blocks are all data. No `modelPath`, no `.glb`.
2. **Three presentation modes, one scene model.**
   - *AR* (ARCore phone): scan, place on a detected plane, interact by touch.
   - *Preview* (no ARCore, emulator, or user choice): same scene on a virtual ground with an
     orbit camera. Every app must be usable in Preview so a demo never dead-ends on "device not
     supported".
   - *XR* (Android XR headset): UI in spatial panels with orbiters, 3D content in a volume.
     Detected at runtime; phones never see it.
3. **Shared AR onboarding state machine** (pure reducer, unit tested):
   `PermissionNeeded -> Scanning -> ReadyToPlace -> Placed <-> TrackingLost`, plus `Unsupported ->
   Preview`. Each state has one coach line ("Move your phone slowly to find a surface").
4. **Labels are 2D overlays.** Text is never rendered into the 3D scene on phones; labels,
   hotspots and dimension tags are Compose overlays pinned by world-to-screen projection.
5. **Logic is pure Kotlin.** Rules, AI, stability, layout, pricing, telemetry and the projection
   and picking maths take no Android or ARCore types, take an injected seed and clock, and are
   JVM unit tested. ViewModels are thin adapters.
6. No emoji as icons, no accounts, no analytics, no real backend except the game relay.

**Tech ask:** a pure-JVM module (suggested `core-logic`) for `PartSpec`, vector/ray maths,
`projectToScreen`, ray-vs-box picking, and the onboarding reducer; `core-xr` keeps the Android and
ARCore parts. `PlacedObject` loses `modelPath` and gains a `specId`.

### Defects in the existing draft that this plan replaces

- Game: a pull ends the turn (pull and place are two turns for two different players); stability
  is a global block count, so which block you pull barely matters; `JengaViewModel.setDifficulty`
  recurses forever; `LoopbackTransport` echoes your own moves back as the opponent's; the AI
  seeds from the wall clock, so tests cannot be deterministic; `Block` is a data class with `var`s.
- Showcase and Design Studio point at `models/*.glb` files that do not exist; the Design Studio
  catalog uses emoji for icons.
- Dashboard telemetry uses `Math.random()` and `System.currentTimeMillis()` directly.

---

## 1. Wobblestack (block-tower game)

**Naming.** "Jenga" is a trademark and must not appear in the app label, UI strings, store text,
art, or doc comments. Proposed name **Wobblestack** (alternates: Teeterstack, Stack Nerve). None of
these has had a trademark search; that is a to-do before any public release. Rename flags:
module `app-jenga` to `app-wobblestack`, package `com.example.jenga` to `com.example.wobblestack`,
classes `JengaGame/JengaAi/JengaViewModel/JengaScreen` to `TowerGame/TowerAi/...`. The rename can
land any time, but the user-facing strings must be clean from the first build.

### 1.1 Rules

- Tower: 18 levels of 3 blocks (54), each level turned 90 degrees from the one below. Slots are
  0, 1, 2 with 1 the middle. Rendered at 2x tabletop size (block 15 x 3 x 5 cm, tower 54 cm tall)
  so blocks are tappable; a size toggle (1x / 2x / 3x) is in MVP.
- A **turn** belongs to one player and has two steps: **PULL** one block, then **PLACE** that same
  block on top. The turn passes only after the place.
- Legal pull: any block on a level strictly below the highest *complete* level.
- Legal place: a free slot on the top level; if the top level is complete, any slot of a new level.
- The tower is checked after the pull and again after the place. If it falls, the player whose
  turn it is loses. Pulling a block that is certain to topple the tower is legal (and losing).
- Win/lose: 2 players, the one who did not topple it wins. 3 or 4 players (pass-and-play), the
  toppler loses and everyone else wins. Resign or disconnect timeout is a loss. If a player has no
  legal pull (not reachable in normal play, defined for totality) that player loses.

### 1.2 Stability and collapse model (pure, deterministic, no physics engine)

Unit of length is one block width; slot offsets are -1, 0, +1 across the level's cross-axis.

1. **Structural rule (certain collapse).** Every level that has blocks above it must keep one of
   the occupancies `{0,1,2} {0,1} {1,2} {0,2} {1}`. Lone edge `{0}` or `{2}`, or empty, falls.
2. **Centre-of-mass rule (certain collapse).** For each level L, take all blocks above it. Their
   centre of mass along L's cross-axis is `sum(offsets of blocks on levels with L's orientation) /
   count(all blocks above)`. It must lie inside L's support span `[minSlot-0.5, maxSlot+0.5]`.
3. **Margin.** `m = min over levels of (distance from that centre of mass to the nearer span edge)
   / 1.5`, so a fresh tower has m = 1 and a level reduced to its middle block has m <= 0.33.
4. **Wobble risk (chance collapse)** for a pull, evaluated on the state after the pull:
   `p = clamp((0.02 + 0.45*(1-m)^2 + 0.012*weakenedLevels + 0.004*levelsAbovePulled)
   * (1.5 - steadiness), 0, 0.95)`; a place uses the same formula times 0.25 with
   `levelsAbovePulled = 0`. `weakenedLevels` counts non-top levels with fewer than 3 blocks.
   `steadiness` is 0..1 (0.5 is neutral). Constants live in one `RulesConfig` and are tuning
   values; tests assert the properties in 1.8, not the numbers.
4b. **Amendment (v0.1, review C M10).** The weakened term is convex:
   `weakenedRisk * weakenedLevels ^ weakenedExponent` with `weakenedExponent = 2.0`
   (`baseRisk 0.003`, `weakenedRisk 0.0005`, `abovePulledRisk 0.002`). The early game is calm,
   risk ramps after about 10 weakened levels, and few games reach the late point where every
   pull is certain and turn order decides the loser. The place step reuses the steadiness of
   its pull, which is recorded in the move log and sent on the wire.
5. **Deterministic roll.** `u = hash(matchSeed, moveIndex)` mapped to [0,1); collapse iff `u < p`.
   No shared mutable RNG, so two devices with the same seed and move list always agree.

The design tension this gives: a middle pull is safe but uses up the level (1 pull); edge pulls
get 2 pulls out of a level but cut the margin. Risk climbs all game through `weakenedLevels`.

The player sees the outcome of this model, not the maths: selecting a block shows a risk chip
(Safe / Risky / Reckless plus the percentage) and tints the block green to red before they commit.
A tower stability meter shows `m`.

**Steadiness input.** The engine takes `steadiness` from day one. MVP UI: after choosing a block the
player holds a "Pull" button while a marker sweeps a bar; release position gives steadiness
(centre = 1.0, ends = 0.0). It gives the human a skill lever and is one small Compose widget. If it
slips, ship with a fixed 0.5 and nothing else changes.

**Collapse visuals.** Scripted, not simulated: a pure function turns (seed, tower state, failing
level) into per-block tumble trajectories; the renderer plays them for about 1.5 s. Cosmetic only.

### 1.3 Core user flow (solo)

1. Home: Play vs Computer / Pass and Play / Play Online / How to Play (4 illustrated cards).
2. Pick difficulty (solo) or player count and names (pass-and-play).
3. Scan the table; a ghost tower footprint follows the reticle; tap to place. "Use Preview"
   is always offered as an alternative.
4. Your turn: tap a block (ray pick). It highlights with its risk chip. Tap another to change.
5. Hold and release "Pull". The block slides out. If the tower falls, go to step 9.
6. Top-level slots glow; tap one to place. Second collapse check.
7. Opponent turn: the AI "thinks" for 0.8 to 1.5 s, its chosen block pulses, then it pulls and
   places with the same animations. The banner always says whose turn it is and which step.
8. Repeat. HUD: turn counter, stability meter, pause menu (restart, resize, re-place, quit).
9. Collapse: tower tumbles, result card (who toppled it, turns survived, tallest tower reached),
   Rematch / Change mode.

### 1.4 AI difficulty

The AI is a pure function `(state, config, seed) -> Turn(pullBlockId, placeSlot, steadiness)`.

| Level | Pull choice | Place choice | Steadiness |
|---|---|---|---|
| Easy | Random among pulls with p < 1; 20% of the time picks the riskiest of 3 samples | Random free slot | 0.35 |
| Medium | Lowest own risk, with small random tie-break noise | Slot that leaves the highest margin | 0.60 |
| Hard | Two-ply: among own pulls within 5 points of its safest, pick the turn (pull + place) that makes the opponent's safest reply as risky as possible | Part of the same search | 0.80 |

No level ever picks a certain-collapse pull while another exists. The thinking delay lives in
the ViewModel, not the engine.

### 1.5 Multiplayer modes

| Mode | MVP status |
|---|---|
| Solo vs AI, 3 difficulties | **Done fully.** |
| Pass and play, 2 to 4 players, one device | **Done fully.** Hand-over card between turns. |
| Online, 2 players, room code via relay | **In MVP, labelled "Beta".** Protocol, session state machine and relay are complete and JVM tested end to end; device-to-device play is unverified here because there is no device. |
| Nearby Connections (offline, same room) | Stubbed: `GameTransport` implementation slot only. |
| Shared physical tower (cloud anchors) | Deferred. Each online player sees the tower on their own table. |
| Matchmaking, accounts, chat, spectators, 3+ online | Deferred. |

**Why a relay and not Nearby.** A relay gives real remote play, is self-hostable as one small JVM
process, and can be run and tested in this environment. Nearby needs Play Services and two phones.
**Tech ask:** a `relay-server` JVM module that only pairs two sockets by room code and forwards
text frames; a WebSocket client `GameTransport`; and an in-memory linked transport pair for tests.
The relay URL is a setting (default points at a LAN/dev address; no hosted service is promised).

**Model: deterministic lockstep.** The host sends the seed and seat order; both devices run the
same engine and exchange only inputs. Each move carries a hash of the resulting state; the
receiver validates the move against its own engine and compares hashes.

### 1.6 Protocol (JSON text frames, one object each, every frame has `"v":1` and `"t"`)

| `t` | From | Fields | Meaning |
|---|---|---|---|
| `hello` | client to relay | `clientId, name` | First frame on connect |
| `create_room` | client to relay | none | Ask for a room |
| `room_created` | relay | `code` (5 chars, no 0/O/1/I) | Host shows the code |
| `join_room` | client to relay | `code` | Join by code |
| `room_joined` | relay | `code, seat, peerName` | Sent to both when paired |
| `peer_left` | relay | `reason` | Other side dropped |
| `game_start` | host | `seed, rulesVersion, firstSeat, towerLevels` | Both build the same tower |
| `preview` | active player | `blockId` or null | Optional: show what the opponent is eyeing |
| `pull` | active player | `moveIndex, seat, blockId, steadiness, stateHash` | Step 1 of a turn |
| `place` | active player | `moveIndex, seat, slot, stateHash` | Step 2 of a turn |
| `sync_request` | either | `haveMoveIndex` | Hash mismatch or rejoin |
| `sync_state` | host | `seed, moves[]` | Full move log; receiver replays it |
| `resign` | either | `seat` | Concede |
| `rematch` | either | `accept` (bool) | Both true starts a new `game_start` |
| `ping` / `pong` | either | `ts` | Keep-alive every 10 s |
| `error` | either | `code, message` | `BAD_VERSION, ROOM_FULL, NO_ROOM, NOT_YOUR_TURN, ILLEGAL_MOVE, DESYNC` |

Session rules: out-of-turn or illegal moves are rejected with `error` and never applied; a hash
mismatch triggers one `sync_request`, a second mismatch ends the match as "connection problem"
(no winner); a silent peer for 30 s forfeits; a version mismatch is refused at `hello` with a
readable message. Collapse is never sent: both sides compute it from the same roll.

### 1.7 Deferred

Real physics, drag-to-pull with finger tracking, hand tracking on headsets, sound design beyond 3
effects (slide, clack, crash), haptics tuning, custom tower sizes, statistics, replays.

**Platform capabilities shown:** plane detection and anchoring, ray picking of small anchored
objects, world-locked game state across tracking loss, pinned overlay labels, real-time networking;
on XR, the tower in a volume at table height with score and turn in a spatial panel beside it.

### 1.8 Acceptance criteria

Unit-testable (must pass on JVM):
- New tower has 54 blocks, 18 levels, alternating orientation, margin 1.0, top level complete.
- A turn is pull then place by the same player; placing without a pull, pulling twice, or acting
  out of turn is rejected and leaves state unchanged. Engine state is immutable between moves.
- Pulls from the highest complete level or above are illegal; placing in an occupied slot is illegal;
  a place on a complete top level starts a new level.
- Structural rule: each of the 5 allowed occupancies stands; `{0}`, `{2}` and empty collapse with
  p = 1 and the mover loses.
- Risk properties: p is in [0, 0.95] for non-certain moves; pulling the middle from a full level is
  never riskier than pulling an edge from the same level; p does not decrease as `weakenedLevels`
  grows; higher steadiness never raises p; place risk <= pull risk for the same state.
- Same seed and same move list give the same final state and hash, on two separate engine instances.
- AI always returns a legal turn; never picks p = 1 when an alternative exists; same seed gives the
  same move; Hard beats Easy in at least 65% of 500 seeded games, Medium beats Easy in at least 55%.
- Balance: over 1000 seeded Medium-vs-Medium games the median length is between 12 and 30 turns
  (this is the test that tunes `RulesConfig`).
- Pass-and-play rotates through 2, 3 and 4 seats correctly and names the right loser.
- Protocol: every message round-trips through JSON; unknown `t` and wrong `v` are rejected cleanly.
- Two sessions joined by the in-memory transport play a full scripted game to the same result; an
  injected illegal move yields `error` and no state change; a dropped frame is healed by
  `sync_request`; 30 s of silence (fake clock) forfeits.
- Relay: two clients pair by code, a third gets `ROOM_FULL`, a bad code gets `NO_ROOM`, frames are
  forwarded unmodified, a disconnect emits `peer_left`.
- Picking: a ray through a block's centre returns that block; a ray through a gap left by a
  removed block returns the block behind it; a miss returns null.
- No string resource, label or comment in the module contains "jenga" (grep test).

Manual (device, later): place tower in under 20 s on a textured table; blocks stay locked to the
table when walking around; a full solo game completes; app survives backgrounding mid-game.

---

## 2. Roomcraft (design studio)

Pitch: furnish your real room with true-scale furniture, arrange it, measure it, save it.

### 2.1 Core user flow

1. Open to scanning; coach line until a floor plane is found.
2. Bottom tray shows the catalog (name, footprint in cm, a flat-colour thumbnail drawn from the
   part recipe). Pick an item; a translucent ghost follows the reticle at true size.
3. Tap to place. The item is selected: ring on the floor, dimension tag above it.
4. Manipulate the selection: one-finger drag moves it on the plane, two-finger twist rotates,
   pinch scales; the inspector offers Colour (6 swatches), Duplicate, Delete, Reset scale.
   Snapping (5 cm grid, 15 degree rotation) is a toggle, default on.
5. The ghost or selection turns red when its footprint overlaps another item; placement is still
   allowed, with an "Overlapping" tag.
6. Measure tool: tap two items (or two floor points) to get a distance tag in metres.
7. Top bar: Undo, Redo, item count, Save. Layouts are named and listed under Open.
8. Opening a layout asks for one tap on the floor to set its origin, then restores every item
   relative to that point.

### 2.2 MVP features

- Catalog of 8 procedural items at real dimensions: chair, dining table, sofa, floor lamp,
  bookshelf, plant, rug, side table. Each is 3 to 12 primitives.
- Place, select, move, rotate, scale (0.5x to 2x), recolour, duplicate, delete, clear all.
- Undo/redo of every edit (at least 30 steps). Snapping toggle. Overlap warning.
- Dimension tags and point-to-point measuring.
- Save, list, open and delete named layouts (local JSON).
- Preview mode with an empty 4 x 4 m floor.

Deferred: wall items and vertical planes, depth occlusion, persistent or cloud anchors (layouts
re-anchor by one tap instead), imported models, textures, lighting estimation, screenshots and
sharing, room scanning, price lists.

**Platform capabilities shown:** plane detection, hit testing, anchors, gesture manipulation of
anchored content, true-scale rendering; on XR, catalog and inspector as two spatial panels and the
room as a full-space scene where items are grabbed and moved directly.

### 2.3 Acceptance criteria

Unit-testable:
- Every catalog recipe is valid: non-empty, positive sizes, unique part ids, bounding box matches
  the declared footprint within 1 cm, lowest point sits at y = 0.
- Scene reducer: add, move, rotate, scale, recolour, duplicate, delete each produce the expected
  scene; scale clamps to [0.5, 2.0]; ids are unique; deleting the selection clears the selection.
- Undo then redo returns an identical scene for every action type; a new edit after undo clears
  redo; history is capped.
- Snapping: positions round to the 5 cm grid and yaw to 15 degrees when on, untouched when off.
- Overlap: two rotated footprints (oriented rectangles) are detected as overlapping or not,
  including touching edges (not an overlap) and containment (an overlap).
- Measure: distance between two points and between two item centres is correct to 1 mm.
- Layout JSON round-trips exactly; a layout re-based on a new origin and yaw keeps all pairwise
  distances; a corrupt or future-version file fails with a readable error and no crash.

Manual: a chair placed next to a real chair looks the same size; items do not drift when walking
around; five items can be placed and arranged in under two minutes.

---

## 3. Spotlight (product showcase)

Pitch: put a product on your table, spin it, recolour it, pull it apart, see what it costs.

### 3.1 Core user flow

1. Opens on a 2D carousel of 4 products (name, tagline, price from).
2. "View in your space" starts scanning; tap a surface to drop the product on a low turntable disc.
3. Drag to spin; it idles with a slow auto-rotate that stops on touch. Toggle True size / Inspect
   (3x) since some products are small.
4. Numbered hotspots float on the product; tapping one opens a callout card (feature title, one
   sentence) and turns the product to face that hotspot toward the viewer.
5. Bottom sheet: colour variants, option toggles, live price. Explode slider pulls the parts apart
   along their axes and labels each part.
6. Compare: add a second product beside the first with a two-column spec table.
7. "Add to bag" updates a bag badge; the bag screen lists configured items and a total. Checkout is
   a mock confirmation screen and says so.

### 3.2 MVP features

- 4 procedural products built from named parts: headphones (band, 2 cups, 2 cushions), smartwatch
  (case, crown, screen, 2 straps), speaker (body, grille, base, ring), camera drone (body, 4 arms,
  4 rotors that spin, camera pod).
- Each product: 3 colour variants, 1 or 2 priced options, 3 to 5 hotspots tied to part ids, an
  explode vector per part, a spec list.
- Turntable rotate with inertia and auto-rotate, size toggle, explode slider, hotspots, variant
  picker with live price, compare two, mock bag with totals.
- Preview mode (studio backdrop) is the default landing view so the demo works before any scanning.

Deferred: real commerce, textures and PBR materials, environment lighting, animation beyond rotors
and explode, sharing, more than two in compare, reviews, search.

**Platform capabilities shown:** tabletop placement and anchoring, world-pinned hotspot overlays,
part-level interaction; on XR, the product sits in a volume the user can walk around, with the
spec/configurator as a spatial panel and the variant picker as an orbiter attached to it.

### 3.3 Acceptance criteria

Unit-testable:
- Catalog validation: unique product, part, variant and hotspot ids; every hotspot references an
  existing part; every part has an explode vector; prices are positive; no asset paths anywhere.
- Price: base plus selected options plus variant surcharge, in integer cents; formatted correctly;
  bag total is the sum of line totals; changing quantity to 0 removes the line.
- Explode: at t = 0 every part is at its rest transform, at t = 1 at rest plus its full vector,
  monotonic in between; at t = 1 no two part bounding boxes overlap.
- Hotspot world position follows product yaw and scale; "face hotspot" computes the yaw that
  points it at the camera by the shorter rotation direction.
- Turntable: inertia decays to zero, auto-rotate resumes only after the idle timeout (fake clock),
  yaw stays normalised to [0, 360).
- Size toggle keeps the product base on the surface at both scales.
- Compare table lists the union of spec keys with a dash for missing values.

Manual: product stays on the table when circling it; hotspots stay attached while it spins;
variant change is visible within one frame.

---

## 4. Orbit Dash (spatial dashboard)

Pitch: a mission-control wall of live data panels floating around you. This is the app that is
headset-first; the phone version is the fallback, not the other way round.

Scenario: one fictional smart building ("Harbour House") with four systems, so the data tells a
story: Energy (kW), Climate (deg C), Network (Mbps), Occupancy (people). All data is simulated.

### 4.1 Core user flow

1. Launch. On a headset the panels appear in an arc at arm's length. On a phone the user scans and
   taps a spot; the arc is centred there, facing them. Preview mode shows the arc in an orbit view.
2. Five panels update once a second: Overview (4 KPI tiles with trend arrows), Trend (line chart
   of the selected metric), Alerts (newest first, severity coloured), Zones (per-zone status list),
   Controls (scenario and speed).
3. Tap a KPI tile to make it the Trend metric. Switch the window: 1 min / 5 min / 15 min.
4. Controls: choose a scenario (Normal day, Heatwave, Network outage), pause, 1x / 10x speed.
   Scenarios make alerts fire on cue, so a demo is repeatable.
5. Tap an alert to acknowledge it; it greys out and the unacknowledged count drops.
6. Edit layout: move, resize or hide panels; arc radius slider; "Reset layout". Layout persists.

Phone presentation: each panel is a world-anchored slab with simple 3D marks (bar columns, a
status-coloured edge) and a pinned title/value overlay; tapping a slab opens the full panel as a
bottom sheet. Headset presentation: each panel is a real Compose spatial panel.

### 4.2 MVP features

- Deterministic simulator (seed + injected clock) for 4 metrics across 4 zones with daily shape,
  noise, and 3 scripted scenarios.
- History buffer, windowed stats (min, avg, max, latest, trend direction), chart downsampling.
- Threshold alerts with hysteresis and severities (info, warning, critical), acknowledge, count.
- 5 panels, metric selection, window selection, pause and speed.
- Arc layout engine, edit mode, persistence, reset.
- XR spatial panels with one orbiter (scenario and speed); phone slabs with bottom-sheet detail.

Deferred: real data sources (MQTT, REST), user-defined panels and thresholds, history export,
multi-building, notifications, voice control, pinning panels to real objects, hand-gesture
shortcuts.

**Platform capabilities shown:** Jetpack XR spatial panels, orbiters and spatial layout, home space
vs full space; on phones, world-anchored multi-object layouts and pinned overlays.

### 4.3 Acceptance criteria

Unit-testable:
- Simulator: same seed and clock give the same series; values stay inside each metric's physical
  range; each scenario produces its scripted event (for example, outage drives Network below its
  critical threshold within 20 simulated seconds); pause stops time; 10x advances 10 ticks per
  second.
- History: ring buffer keeps exactly the configured capacity in order; window queries return only
  samples inside the window.
- Stats: min, avg, max and trend (up, flat, down with a dead band) are correct on fixed data and
  defined for empty and single-sample windows.
- Downsampling: output has at most N points, keeps first and last, and preserves the global min
  and max of the window.
- Alerts: fires once when the threshold is crossed, does not re-fire while above, clears only below
  threshold minus hysteresis, re-fires after clearing; severity escalates warning to critical;
  acknowledging changes the count and survives new samples.
- Formatting: units, rounding and large-number abbreviation (1.2 kW, 21.5 deg C, 870 Mbps).
- Arc layout: N panels at equal angular spacing on radius r, all facing the centre, no two panel
  rectangles overlap for N = 1 to 8, wraps to a second row past the per-row limit; layout JSON
  round-trips; reset returns the default.

Manual: readable at arm's length on a headset; on a phone the arc stays put when turning around;
the three scenarios each produce a visible alert within 30 s at 1x.

---

## 5. What to do with `app/`

**Delete it.** It is the original single-app draft, it is the only module currently in
`settings.gradle.kts`, and everything useful in it (object placement, scene state, toolbar and
library panels) is superseded by Roomcraft and `core-xr`. Before deleting, skim
`SceneState.kt` and `ObjectPlacementManager.kt` for anything worth lifting into Roomcraft's scene
reducer; `HandTrackingManager.kt` is not needed for MVP (hand tracking is deferred everywhere).
The root docs that describe the old app as finished (`PROJECT_COMPLETE.txt`, `QUICK_SUMMARY.txt`,
`GIT_SETUP_COMPLETE.md`, `PUSH_TO_GITHUB.md`, `OVERVIEW.md`) are stale and should be replaced by one
README that lists the four demos; that cleanup belongs in the technical plan.

## 6. Demo launcher

Worth having, but last and small. Recommendation: a fifth module **XR Demo Hub** (`app-launcher`)
with one screen of four cards (name, pitch, capability chips, "AR / Preview / XR" support badges).
A card launches the demo by explicit intent if it is installed and shows "Not installed"
otherwise. On a headset the hub is a single spatial panel. The four demos remain separate
installable apps, as the user asked for. Pure logic to test: the demo registry (4 entries, unique
package names, each pitch under 80 characters) and the installed/not-installed card state.
Deferred: merging all four into one APK (needs the demos converted to library modules).

## 7. Definition of done for the first pass

- All four apps and the hub compile; all unit tests listed above pass on the JVM.
- Each app reaches its main interaction in Preview mode with no ARCore present.
- Wobblestack: solo at 3 difficulties and pass-and-play are complete; online is complete in code
  and tests and labelled Beta.
- No user-facing text contains "Jenga"; no code references a `.glb` or other asset file.
- Not verified in this pass, and must be said plainly in the README: anything that needs a device
  (tracking quality, touch feel, rendering, headset layout, real-network play).
