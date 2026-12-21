# Review A: core-logic, core-xr, orbitdash-logic, app-spatialdash, app-launcher

Reviewer scope: pre-release v0.1 (XREAL Aura / ARCore phones / Preview). No source files were edited.
Library behaviour was checked against `/tmp/apiscan/src-*` (SceneCore 1.0.1, Compose XR 1.0.0-rc02,
SceneView/ARSceneView 4.82.1).

Legend: **CONFIRMED** = checked against library source, by running, or by tracing the code end to
end. **PLAUSIBLE** = likely, but not proven without a device.

Test run (`scripts/verify.sh :core-logic:test :orbitdash-logic:test :app-spatialdash:testDebugUnitTest :app-launcher:testDebugUnitTest`):
`core-logic:test` and `orbitdash-logic:test` were UP-TO-DATE (they passed before). `app-spatialdash:testDebugUnitTest`
**hangs** (see B4). I killed it after 8 minutes so the shared Gradle lock would be released, so
`app-launcher:testDebugUnitTest` did not run in this pass.

---

## BLOCKER

### B1. XR: the stage pad, and every model under it, is never attached to the scene graph, so nothing 3D shows on Aura. CONFIRMED
- **Where:** `core-xr/.../XrStage.kt:214`
  `val e = GltfModelEntity.create(session, gltf, Pose(centre, Quaternion.Identity))`
- **What's wrong:** In SceneCore 1.0.1, `GltfModelEntity.create(session, model, pose, parent: Entity? = null)` defaults `parent` to **null**. Per the docs (`src-scenecore-1.0.1/.../GltfModelEntity.kt:182-186`): *"If `null`, the entity is created but not attached to the scene graph, meaning it will be invisible."* All model entities are children of the pad (`XrStage.kt:140`), so they are invisible too. `createAnchorable` only reparents after the user drags the pad, and nobody can drag something they cannot see.
- **Failure scenario:** On Aura in Full Space, any app that uses `DemoStage(XR)` (Wobblestack, Roomcraft, the sample) shows its panels but no 3D content at all.
- **Fix:**
  ```kotlin
  val e = GltfModelEntity.create(session, gltf, Pose(centre, Quaternion.Identity), session.scene.activitySpace)
  ```

### B2. XR: the app crashes right after the user grants SCENE_UNDERSTANDING_COARSE, and on every `stage.reset()`. CONFIRMED
- **Where:** `XrStage.kt:196-198` (pad `LaunchedEffect(session, sceneGranted, state.resetRequests)` calls `pad?.dispose()`), and `XrStage.kt:137-150` (`SideEffect` reuses `entities[pm.key]`).
- **What's wrong:** `Entity.dispose()` disposes all children recursively (`src-scenecore-1.0.1/.../Entity.kt:313-320`: `childrenToDetach.forEach { it.disposeInternal() }`). The model entities in `entities` are children of the old pad, so they get disposed with it, but they stay in the map under the same geometry key. When the new pad arrives, the `SideEffect` calls `e.setPose(...)`. That goes through `rtEntity`, then `checkNotDisposed()`, which throws `DisposedException` (`Entity.kt:53-58, 90-94`). The exception is thrown inside `SideEffect`, which crashes the app.
- **Failure scenario:** First launch on Aura. The pad is created at once with `sceneGranted=false`. The permission dialog appears, the user taps Allow, `sceneGranted` becomes true, the pad is rebuilt, and the app crashes. The same happens whenever an app calls `stage.reset()` in XR.
- **Fix:** Don't take children down with the pad. Before disposing the old pad, either reparent the entities or drop them:
  ```kotlin
  LaunchedEffect(session, sceneGranted, state.resetRequests) {
      val old = pad
      pad = null
      ... create e ...
      entities.values.forEach { (_, ent) -> ent.parent = e }   // move children to the new pad
      old?.let { it.parent = null }                            // detach (dispose() is deprecated + RestrictTo)
      pad = e
  }
  ```
  Alternatively, call `entities.values.forEach { it.second.dispose() }; entities.clear()` before `old.dispose()`, so the `SideEffect` creates new entities. Also, don't recreate the pad on a permission change at all. Swap the component instead: `e.removeComponent(oldMovable); e.addComponent(MovableComponent.createAnchorable(...))`.

### B3. Orbit Dash: Network alerts are inverted. CRITICAL alerts fire at t=0 on a Normal day and clear during an outage. CONFIRMED
- **Where:** `orbitdash-logic/.../Dashboard.kt:92` (`MetricType.NETWORK -> 100.0 to 10.0 // Inverted for outage`) together with `Alerts.kt:26-27`. `checkThreshold` only knows about thresholds where high is bad (`value >= criticalThreshold`).
- **Failure scenario:** In Normal day at 1x, at t=0 (simulated midnight), Lobby network is about `2000*0.1*0.4 = 80` Mbps ±10%. That is ≥ 10, so all four zones raise a **Critical** network alert in the first second. When the user picks "Network outage", the values drop to about 4 Mbps, below `warning - hysteresis = 90` and below 10, so the alerts **clear**. The scripted outage alert (PRODUCT-PLAN §4.3) never fires, and the Normal day demo opens with four red critical alerts.
- **Fix:** Add a direction to the thresholds and test it:
  ```kotlin
  data class Threshold(val warning: Double, val critical: Double, val lowIsBad: Boolean = false)
  // in checkThreshold: val v = if (t.lowIsBad) -value else value; val w = if (t.lowIsBad) -t.warning else t.warning; ...
  // hysteresis = abs(warning) * 0.1, applied on the "good" side.
  MetricType.NETWORK -> Threshold(warning = 100.0, critical = 10.0, lowIsBad = true)
  ```
  Add `DashboardTest`: Normal day for 60 s gives no network alert; NETWORK_OUTAGE gives a CRITICAL network alert within 20 s. The current `alerts are generated during simulation` test only asserts `assertNotNull(alerts)`.

### B4. `:app-spatialdash:testDebugUnitTest` never finishes. The infinite ticker runs under `runTest`. CONFIRMED (run + jstack)
- **Where:** `OrbitDashViewModel.kt:63-78` (`init { startTicker() }` with `while (true) { ...; delay(1000) }` on `viewModelScope`), and `OrbitDashViewModelTest.kt:20-22` (`Dispatchers.setMain(StandardTestDispatcher())`).
- **Evidence:** The test executor sat at 99% CPU for more than 7 minutes in `setting speed updates speed in state`. The stack shows `TestCoroutineScheduler.advanceUntilIdleOr` (TestBuilders.kt:370) driving `OrbitDashViewModel.advanceOneTick`, then `updateAlerts`, then `sortedByDescending`. Virtual time runs forever, and the alert list grows with it (see m14).
- **Failure scenario:** PRODUCT-PLAN §7 requires that all unit tests pass. Any CI or release job hangs, and while it hangs it holds `/tmp/xr-gradle.lock`, which blocks every other agent's build.
- **Fix:** Make the ticker injectable and stoppable:
  ```kotlin
  class OrbitDashViewModel(seed: Long = 42L, private val autoStart: Boolean = true, private val tickMs: Long = 1000L) : ViewModel() {
      init { if (autoStart) startTicker() }
      internal fun stopTicker() { tickerJob?.cancel() }
      internal fun tickForTest() = advanceOneTick()
  ```
  In tests, construct with `autoStart = false` and call `tickForTest()`. Or start the ticker in `backgroundScope` (e.g. `startTicker(backgroundScope)`), which `runTest` cancels on its own.

### B5. Orbit Dash phone and Preview: tapping any slab opens an empty "Slab" sheet. CONFIRMED
- **Where:** `app-spatialdash/.../OrbitDashScreen.kt:199-201` (`selectedPanelId = pick.partId`), and `:426` (every slab's part id is `"slab"`).
- **Failure scenario:** The user taps the Trend slab. `PanelBottomSheet(panelId = "slab")` looks up `state.layout.panels.find { it.id == "slab" }`, gets null, and renders the title "Slab" with no content (`:369-399`). This is the main phone interaction in §4.1 ("tapping a slab opens the full panel as a bottom sheet").
- **Fix:** `selectedPanelId = pick.modelKey` (`PlacedModel.key` is the panel id, see `:431`).

---

## MAJOR

### M1. Preview: orbit, zoom and twist don't move the camera unless something else recomposes. CONFIRMED (Compose semantics)
- **Where:** `core-xr/.../SceneViewStage.kt:204-223`. `yaw`, `pitch` and `distance` are only read inside `SideEffect { ... }` and written from the gesture lambda.
- **What's wrong:** Reads inside `SideEffect` happen in the apply phase. The snapshot read observer doesn't record them, so writing `yaw` never invalidates `PreviewStage`, and the camera only moves when the parent happens to recompose. In Orbit Dash that is once per second (VM tick), so dragging moves the camera at 1 Hz. An app that doesn't recompose would leave the camera frozen. This is the definition-of-done path ("each app reaches its main interaction in Preview").
- **Fix:** Drive the camera directly, without composition:
  ```kotlin
  fun applyCamera() { val eye = ...; cameraNode.position = eye.toF3(); cameraNode.lookAt(target.toF3()) }
  orbit = { pan, zoom, twist -> yaw -= ...; pitch = ...; distance = ...; applyCamera() }
  LaunchedEffect(Unit) { applyCamera() }
  ```
  Alternatively, read the values in the body (`val eye = remember(yaw, pitch, distance) { ... }`) and use `eye` in the `SideEffect`.

### M2. AR: `StageState.status` (the coach marks) depends on incidental recomposition. CONFIRMED (same mechanism as M1)
- **Where:** `SceneViewStage.kt:325-337`. `tracking`, `frame` and `session` are only read inside `SideEffect`, and `onSessionUpdated` (`:377-381`) only writes them.
- **Failure scenario:** The coach line stays on "Move your phone slowly..." after planes are found, or stays on PLACED after tracking is lost, until the parent recomposes for some other reason.
- **Fix:** Compute the status in `onSessionUpdated` (main thread, once per frame) and assign `state.status` only when it changes. Write `tracking` there too, and remove the `SideEffect` status block. Also, `frame` doesn't need to be a `mutableStateOf`. A plain `var` holder avoids pointless snapshot writes at 60 Hz.

### M3. Phone (AR/Preview): taps on overlay buttons go through to the 3D stage. CONFIRMED (code + Compose pointer semantics)
- **Where:** `SceneViewStage.kt:144` (`awaitFirstDown(requireUnconsumed = false)`) and `:155-159` (up handling ignores `isConsumed`). The `pointerInput` sits on the outer `Box` (`:244`, `:353`) that also contains `overlay()`.
- **What's wrong:** The overlay children get the Main pass first, and buttons consume the down and up. The parent still accepts the down (`requireUnconsumed=false`) and calls `onTap(down.position)` on release.
- **Failure scenario:** In Orbit Dash AR, before placement, tapping "Toggle view", "Reset layout" or a mode chip also hit-tests the plane under the button and **places the arc there**. After placement, tapping a button over a slab also opens that slab's bottom sheet. The same applies to every app's toolbar.
- **Fix:** Put the gesture modifier on the `SceneView`/`ARSceneView` modifier, which is a sibling under the overlay, instead of the container. As a further guard, use `awaitFirstDown(requireUnconsumed = true)` and skip `onTap` when `event.changes.any { it.isConsumed }` on the up event.

### M4. XR: `MovableComponent.createAnchorable` is used, but the session is never configured for plane tracking, so the pad never snaps to tables or floors. CONFIRMED
- **Where:** `XrStage.kt:220-222`. There is no `session.configure(...)` anywhere in the repo (grep finds no `PlaneTracking`).
- **Evidence:** `src-scenecore-1.0.1/.../MovableComponent.kt:516-520`: *"This functionality requires [Session] to be called with PlaneTrackingMode.HORIZONTAL_AND_VERTICAL ... If not granted, the anchorable functionality will be disabled."* EXECUTION §A.1 requires this config.
- **Fix:** Once permission is granted (and before you create the anchorable):
  ```kotlin
  runCatching { session.configure(session.config.copy(planeTracking = PlaneTrackingMode.HORIZONTAL_AND_VERTICAL)) }
      .onFailure { Log.w(TAG, "plane tracking unavailable", it) }
  ```
  (EXECUTION shows the `Config.Builder(session.config).setPlaneTracking(...)` form for runtime 1.0.0. Use whichever one the probe compiled.) Handle the `SessionConfigureResult` (permission not granted / unsupported) and fall back to `createSystemMovable`.

### M5. XR: every pinch release on the pad, including the end of a drag, fires `onSurfaceTap`. CONFIRMED by code, PLAUSIBLE on device
- **Where:** `XrStage.kt:107-111` and `:224`. Any `Action.UP` is treated as a tap, and nothing checks how far the pointer moved from DOWN to UP. MovableComponent and InteractableComponent both receive the pinch.
- **Failure scenario:** In Roomcraft or Wobblestack on Aura, the user drags the pad onto a table. On release, `onSurfaceTap` fires at the release point and places or moves an object unintentionally. `onDrag` is documented as "or a pinch-drag on XR" (`Stage.kt:46`) but is never called in XR.
- **Fix:** Record the DOWN ray and timestamp. On UP, report a tap only if the angle between rays is under 2 degrees and less than 300 ms passed. Suppress taps while a move is active by adding an `EntityMoveListener` to the movable (`onMoveStart` sets `moving = true`, `onMoveEnd` sets it back to false).

### M6. On Aura in Home Space, the dark phone theme is used, so panels and backgrounds render transparent. CONFIRMED
- **Where:** `core-xr/.../Theme.kt:99` (`opticalSeeThrough: Boolean = isSpatial()`, which is `isSpatialUiEnabled`). Both manifests start in `XR_ACTIVITY_START_MODE_HOME_SPACE_MANAGED`. `LauncherScreen.kt:43-55` paints `0xFF0B0F17 → 0xFF1A1F2E`. `SceneViewStage.kt:243` paints the Preview backdrop `0xFF253049 → 0xFF0B0F17`. `StageConfig.groundColor = 0xFF1B2333` (`Stage.kt:108`).
- **Failure scenario:**
  - The launcher never requests Full Space, so on Aura it always shows the dark phone UI as a nearly invisible window. Only the white text floats.
  - In any demo where the user picks Preview, `requestHomeSpace()` is called (`DemoStage.kt:92-95`), the theme flips to dark, and the Preview backdrop and ground disc disappear on the optical see-through display.
  - This breaks EXECUTION §A.1 ("avoid dark panel backgrounds in XR mode").
- **Fix:** Key the OST style on the device, not the space:
  ```kotlin
  opticalSeeThrough: Boolean = LocalSpatialConfiguration.current.hasXrSpatialFeature
  ```
  In `PreviewStage`, take the backdrop and ground colours from the palette: a transparent backdrop plus a light ground (e.g. `0x99DCE6FF`) when `palette.isOpticalSeeThrough`. In the launcher, replace the hard-coded gradient with `Backdrop { }`, which is already OST-aware (`Theme.kt:293`).

### M7. Launcher in XR: the hero title, subtitle and unsupported-capability icons are white on near-white glass, so they can't be read. CONFIRMED
- **Where:** `app-launcher/.../LauncherScreen.kt:110` (`Color.White`), `:117` (`Color(0xB3FFFFFF)`), `:285` (`Color(0xB3FFFFFF)`). The XR glass is `0xE6F4F7FF` (`Theme.kt:104`).
- **Fix:** Use `Suite.palette.onGlass` and `Suite.palette.onGlassMuted`. Fixing M6 makes this path the default on Aura, so this fix is required together with M6.

### M8. Orbit Dash on Aura: the Home Space and pre-Full-Space state is a blank window with a spurious permission prompt and no way out. In Full Space there is no way back to Home Space. CONFIRMED
- **Where:** `OrbitDashScreen.kt:52` (`mode == XR && isSpatial()`, otherwise `PhonePresentation`). `PhonePresentation` calls `DemoStage(mode = XR, ...)` (`:194`), and `DemoStage` drops the `overlay` in XR (`DemoStage.kt:114-132`). `XrStage.kt:96` launches the SCENE_UNDERSTANDING request.
- **Failure scenario:** At launch, Aura starts in Home Space. Orbit Dash shows a main panel with no UI (no mode switcher, no "Enter Full Space"), and the user gets a scene-understanding permission dialog for a plane feature Orbit Dash never uses. If `requestFullSpace()` fails, or the user later returns to Home Space from the system UI, the screen is a dead end. `XrPresentation` has no Home Space or Preview control, which EXECUTION §A.1 asks for ("offer a way back to Home Space").
- **Fix:**
  ```kotlin
  when {
      modeState.mode == DemoMode.XR && isSpatial() -> XrPresentation(...)
      modeState.mode == DemoMode.XR -> EnterFullSpaceCard(onEnter = { scope.launch { activity.requestFullSpace() } })   // no DemoStage
      else -> PhonePresentation(...)
  }
  ```
  In `XrPresentation`, add the required Orbiter (§4.2 "one orbiter (scenario and speed)") on the Controls or Overview panel, holding the scenario and speed chips plus a "Home Space" button (`activity.requestHomeSpace()`). Also: in `XrStage`, only request the permission when `config.xrAnchorToTables || config.xrAnchorToFloors`.

### M9. Orbit Dash: speed is applied twice. 10x runs 100 simulator ticks per second, and 10 samples share each timestamp. CONFIRMED
- **Where:** `OrbitDashViewModel.kt:82-91` (`repeat(10) { orchestrator.tick(); timeSource.advance(1000) }`) and `Dashboard.kt:66-75` (`orchestrator.tick()` itself does `repeat(10) { simulator.tick() ... }` at TEN_X without advancing the clock).
- **Failure scenario:** At 10x the chart's 15-minute history buffer (`capacity = 900`, `Dashboard.kt:55`) fills in 9 s of wall time. Every 10 points share one timestamp, so the chart draws vertical spikes, the window queries hold 10x too many points, and the Downsampler's `distinctBy { timestampMs }` throws away 90% of them, including min and max (see M10). The VM test only asserts `simulatorTimeMs > 0`, so it doesn't catch this.
- **Fix:** One owner for speed. Keep it in the orchestrator, and give it the clock so each sub-tick advances 1 s:
  ```kotlin
  // Dashboard.kt
  repeat(ticksToAdvance) { (timeSource as? FakeTimeSource)?.advance(1000L); val s = simulator.tick(); history.addSamples(s); checkAlerts(s) }
  // VM
  private fun advanceOneTick() { orchestrator.tick(); publish() }
  ```
  A better design injects an `advance(ms)` clock interface instead of the cast. Add a test: at 10x, one VM tick gives 10 samples per stream with timestamps strictly increasing by 1000.

### M10. Downsampler doesn't preserve the global min and max, and can drop the last point. CONFIRMED
- **Where:** `orbitdash-logic/.../Downsampler.kt:40` and `:43` (`minIdx !in result.indices`). This compares a sample index to the indices `0..1` of the *result* list. Also `:49` (`take(maxPoints)` after a sort can drop `last`), and `:79` (`distinctBy { it.timestampMs }`).
- **Failure scenarios:**
  1. Global min at sample index 1: `1 in 0..1`, so it's skipped. Its bucket only adds `bucketMax`, so the min is lost. This violates §4.3 "preserves the global min and max".
  2. `maxPoints = 3` with min and max distinct and interior: `result` holds 4 points, sorted by time, and `take(3)` drops the last sample.
  3. Duplicate timestamps (M9): `distinctBy` can drop the min or max.
- **Fix:**
  ```kotlin
  val keep = sortedSetOf(0, samples.lastIndex, minIdx, maxIdx)
  // buckets: add both bucketMin and bucketMax indices while keep.size < maxPoints
  return keep.take(maxPoints).map(samples::get)   // indices sorted, first/last always included because they're added first and maxPoints >= 4 checked
  ```
  Handle `maxPoints == 3` explicitly (keep first, last, and whichever extreme has the larger deviation). Add tests with the min at index 1, the max at `lastIndex-1`, and `maxPoints = 3`.

### M11. Orbit Dash phone and Preview: the slabs are placed out of view (Preview) or 1.2 m above the table (AR). CONFIRMED (computed)
- **Where:** `ArcLayout.kt:35-37` (radius 2.5 m, centerY 1.2 m) is used directly as stage-local slab poses (`OrbitDashScreen.kt:405-432`). The Preview camera defaults are `StageConfig` (target y=0.15, distance 1.1, pitch 28 degrees).
- **Computation:** The eye is at about (0.49, 0.67, 0.84). The nearest slab, at (0.86, 1.2, -2.35), sits about 9 degrees *above* the horizon, while the camera looks 28 degrees *down*. That puts it about 37 degrees off-axis, outside SceneView's default vertical half-FOV (about 22 degrees). On launch, Preview shows an empty ground disc. In AR the arc sits 2.5 m behind the tapped point and 1.2 m above it.
- **Fix:** Use a phone-scale arc for slabs, for example `layout.copy(radius = 0.45f, centerY = 0.12f, rowSpacing = 0.12f)` with slab size `Vec3(panel.width * 0.25f, panel.height * 0.25f, 0.01f)`. Or keep the layout and set `PlacedModel(scale = 0.18f)`. Set `StageConfig(previewTarget = Vec3(0f, 0.12f, -0.3f), previewDistance = 1.3f)`. Use `panel.width/height` instead of the hard-coded `0.6 × 0.4`.

### M12. Orbit Dash: acknowledging an alert doesn't grey out the row. CONFIRMED
- **Where:** `Models.kt:76` (`var acknowledged` in a data class), `Alerts.kt:75-78` (mutates in place), and `OrbitDashViewModel.kt:129-131` (publishes a new list holding the *same* instances).
- **What's wrong:** The old list held in `StateFlow` holds the same mutated objects, so `old == new`, the StateFlow doesn't emit, and `alerts` doesn't change. Even if a recomposition happens (`unackCount` changes), `AlertRow(alert)` receives the same unstable instance and strong skipping skips it, so `animateFloatAsState(if (alert.acknowledged) ...)` never re-evaluates. The count drops but the row stays bright and clickable-looking, which fails §4.1 step 5.
- **Fix:** Make `Alert` immutable (`val acknowledged`). In `AlertManager.acknowledgeAlert`, replace the element: `alerts[i] = alerts[i].copy(acknowledged = true)` (same for `activeAlerts`). Then the VM list differs and emits. Add a VM test that acknowledging changes `alerts.value.first { it.id == id }.acknowledged`.

### M13. Orbit Dash: the scenarios don't produce their alerts "on cue" (§4.1 step 4, §4.3 manual). CONFIRMED (by computation)
- **Where:** `Simulator.kt:59-61`. Time starts at 0 (midnight) and runs 1:1, so a 30 s demo always sits in the night baseline. The thresholds are in `Dashboard.kt:90-93`.
- **Computation:** Energy maxes at `150 * 1.0 * 1.0 = 150 kW` at the daytime peak, against a warning of 300, so it never fires. Occupancy maxes at 50 against a warning of 200, so it never fires. At night, Heatwave puts Rooftop at `23*1.3 ≈ 30` (the only real alert). Network is broken (B3). After B3 is fixed, Normal day produces no alert, and Outage only produces one if the inverted logic is right.
- **Fix:** Start the clock at 10:00 (`FakeTimeSource(10 * 3_600_000L)`). Scale the thresholds to the model, per zone or per building total (e.g. energy warning 120 / critical 140 per zone, occupancy warning 40 / critical 48). Script one deterministic event per scenario at a fixed tick (e.g. Normal: Lab energy spike at t+15 s; Heatwave: Rooftop > 30 at t+10 s; Outage: Network < 10 at t+5 s). Add tests: "each scenario produces ≥1 alert within 30 ticks at 1x".

### M14. Orbit Dash: required features are missing or faked (PRODUCT-PLAN §4.1-§4.2). CONFIRMED
FIX-LIST mentions the sparkline and asks to check persistence. Results of that check, plus further gaps:
- **No layout editing at all.** There is no move, resize, hide, or arc-radius slider. "Reset layout" (`OrbitDashScreen.kt:231`) resets a layout that can't change.
- **No persistence.** No SharedPreferences or DataStore is used anywhere in `app-spatialdash`. `ArcLayoutEngine.serialize/deserialize` (`ArcLayout.kt:139-148`) are never called.
- **KPI trend arrows are fake:** `calculateTrend(value) = value > 100 → UP` (`Panels.kt:170-173`). `Stats.calculate` (the tested windowed trend with dead band) is never used by the app. Fix: have the VM publish `Map<MetricType, WindowStats>` from `Stats.calculate(history.getSamplesInWindow(...))` and render `stats.trend`.
- **Sparkline is a static diagonal line** (`Panels.kt:143-168`). This is a known FIX-LIST item, listed here for completeness. Feed it `Downsampler.downsample(window, 20)` per metric.
- **KPIs show the Lobby zone only** (`OrbitDashViewModel.kt:103-115`), not the building. Sum energy, occupancy and network across zones and average climate.
- **Phone slabs have no pinned title or value overlay** (§4.1 "pinned title/value overlay"). `stage.projector` is never used. Add `Text` overlays at `stage.projector.project(slabTopCentre)`, re-read on `stage.frame`, and cap it to the 5 labels.
- **No XR Orbiter** (see M8).

### M15. Orbit Dash 2D view: `LazyVerticalGrid(Modifier.weight(1f))` inside `Column(...verticalScroll(...))`. PLAUSIBLE
- **Where:** `OrbitDashScreen.kt:266-285`.
- **What's wrong:** Under `verticalScroll` the Column has an infinite max height, so the weighted child gets no bounded space. Depending on the measure policy, the lazy grid is measured at 0 height (the 2D view shows only the title) or throws "measured with an infinity maximum height". Either way, the "Toggle view" button leads to a broken screen.
- **Fix:** Remove `.verticalScroll(...)` from the Column (the grid already scrolls) and keep `weight(1f)`. Or drop the grid and use a `FlowRow` inside the scrolling Column.

### M16. AR placement and teardown: ARCore exceptions are not caught. PLAUSIBLE
- **Where:**
  - `SceneViewStage.kt:398-410`: `session.createAnchor(...)` throws `NotTrackingException` or `SessionPausedException` when a tap lands as tracking drops or the activity pauses.
  - `:320`: `DisposableEffect { onDispose { anchor?.detach() } }` runs while ARSceneView closes the session on its `ARCore-teardown` thread (`src-arsceneview/.../SessionTeardown.kt`), which races native calls on two threads when the user switches AR to Preview.
- **Fix:** Wrap `placeAnchor` in `runCatching { ... }.getOrNull()` and use `hit.createAnchor()` (it keeps the trackable association), then apply the yaw by wrapping the anchor in a node instead of building a new Pose. In `onDispose`, drop the `detach()` (closing the session invalidates its anchors), or wrap it in `runCatching`.

---

## MINOR

### m1. Onboarding reducer is off-spec and unused. CONFIRMED
`core-logic/.../Onboarding.kt:45-50`: `SwitchToPreview` is ignored in `PERMISSION_NEEDED`, so the user can't "always switch to Preview" from the permission state. `:70-72`: `TrackingRestored` always goes to `READY_TO_PLACE`, which loses a placement (the plan says `Placed <-> TrackingLost`). Fix: keep a `wasPlaced` flag, or add a `TRACKING_LOST_PLACED` stage, and add `SwitchToPreview` to every non-preview branch. No app uses `reduce()`, because DemoStage uses `StageStatus` plus `coachLine`. Either wire it in or note it as library-only. Tests encode the current behaviour (`OnboardingTest.trackingRestoredFromLost`).

### m2. XR coach mark never shows. CONFIRMED
`XrStage.kt:161` sets `StageStatus.PLACED` as soon as the pad exists, so `coachLine(XR)` ("Pinch and drag the glowing pad onto a table", `Theme.kt:268`) never appears. Set `READY_TO_PLACE` after creation and `PLACED` from `EntityMoveListener.onMoveEnd` (or when `pad.parent is AnchorEntity`).

### m3. XR pad is dark navy, so it is see-through on Aura. CONFIRMED (by EXECUTION §A rule)
`Stage.kt:112` `xrPadColor = 0xCC2E3A55`. Only the 1 cm cyan rim is visible, so users can't find the grab target. Use a light, translucent emissive surface, e.g. `0x99BFEFFF` with `emissive = true`.

### m4. XR: GltfModel cache and keys. PLAUSIBLE
`XrStage.kt:61-69, 113-127`: every highlight set produces a new `GltfModel` that is never closed until the stage is disposed, and every highlight toggle disposes and recreates the entity (a one-frame flicker plus a JNI round trip). The asset key `"ardemos-${gk.hashCode()}"` is a 32-bit hash used as the SceneCore cache key, so a collision silently reuses the wrong model. `GltfModel.create(session, ByteArray, key)` is `@RestrictTo(LIBRARY_GROUP) // Hasn't passed API review` (`GltfModel.kt:124-127`). Fix: key by a SHA-1 of the GLB bytes. Do highlights as a node-level material override, or a separate emissive overlay entity, instead of separate assets. Note the RestrictTo risk in the README.

### m5. XR SideEffect re-applies every node pose on every recomposition. CONFIRMED
`XrStage.kt:149-157` makes `setPose`, `setScale`, `setEnabled` and one `node.localPose =` call per part, for every model, on every recomposition. That adds up to hundreds of JNI calls per frame in apps that read `stage.frame`. Cache the last applied `PlacedModel` per key and skip it when it's unchanged (`if (prev === pm) continue`).

### m6. GLB accessor min/max is rounded to 6 decimals. CONFIRMED by reasoning
`GlbWriter.kt:166-167, 210`: `%.6f` can move `min/max` off the exact float values, which glTF-Validator reports as `ACCESSOR_MIN_MISMATCH` / `ACCESSOR_MAX_MISMATCH` errors (Filament tolerates it). Very small values (<5e-7) are written as `0.0`. Fix: `private fun f(v: Float) = if (v.isFinite()) v.toString() else "0.0"` (Kotlin's shortest round-trip repr; exponents like `1.0E-7` are valid JSON numbers). Also, cones emit 32 zero-area triangles at the apex (`GlbWriter.kt:79`). Skip `tri(bottomRing[s], topRing[s], topRing[s + 1])` when `coneTop`.

### m7. `Quat.toMatrix4()` is row-major while `projectToScreen` expects column-major. CONFIRMED
`Vec3.kt:19-24` vs `Projection.kt:8,21`. It is unused today, but passing it to Filament or GL gives the inverse rotation. Rename it to `toRowMajorMatrix4()` or transpose it to column-major, and add a test.

### m8. Stats dead band breaks for zero or negative averages. CONFIRMED
`Stats.kt:33` `threshold = firstHalfAvg * 0.05`. Climate below 0 °C gives a negative threshold, which reports UP or DOWN for flat data. An average of 0 (night occupancy) reports any noise as a trend. Use `max(abs(firstHalfAvg) * 0.05, metricEpsilon)`.

### m9. Locale-dependent formatting. CONFIRMED
`Formatter.kt:30,41,50` and `Alerts.kt:72` use `String.format` without a locale, so a German or French phone shows "21,5 °C" and "1,2k Mbps" and the formatter tests become locale-sensitive. Use `String.format(Locale.US, ...)`.

### m10. LineChart divides by zero on flat data. CONFIRMED
`Panels.kt:249` `range = max - min`. One sample (the first second) or a paused flat series gives NaN coordinates and an empty chart. Use `val range = (maxValue - minValue).takeIf { it > 1e-6f } ?: 1f`.

### m11. ZoneTile status disagrees with the alert thresholds. CONFIRMED
`Panels.kt:442-446` uses `metric.maxRange * 0.6/0.8` (for example 6000/8000 Mbps), so a zone in a CRITICAL alert still shows "Normal". Share the threshold table with `checkAlerts` (B3 fix).

### m12. Bottom sheet dismisses on any tap inside it. CONFIRMED
`OrbitDashScreen.kt:336-350`: the scrim's `clickable(onDismiss)` also gets taps on non-interactive parts of the sheet. Add `Modifier.pointerInput(Unit) { detectTapGestures { } }` (or `clickable(enabled = false) {}`) on the sheet Box.

### m13. Arc layout: rows differ only in radius, and the XR row is wider than Aura's field of view. PLAUSIBLE
`ArcLayout.kt:89-103`: the second row has the same `y` and sits 0.5 m behind, so it shows through or behind the gaps instead of wrapping as the plan describes. Offset `y` by `-(rowIdx * (panelHeight + gap))`. In XR (`OrbitDashScreen.kt:154-158`), 5 panels at about 2.5 m of total width on a 1400 dp curve span about 100 degrees, which is more than the Aura's roughly 70 degree diagonal FOV, so Controls and Zones start out of view. Use two rows (3 + 2) or move Controls into the Orbiter (M8).

### m14. AlertManager grows without bound and is re-sorted every tick. CONFIRMED
`Alerts.kt:9` and `OrbitDashViewModel.kt:130`. Cap it at about 100 (drop the oldest acknowledged first) and keep the list ordered newest first on insert.

### m15. Launcher details. CONFIRMED
- `LauncherScreen.kt:126`: `installed` is remembered once and never refreshed when the user installs a demo and comes back. Re-check on `Lifecycle.Event.ON_RESUME` (`LifecycleResumeEffect`).
- `DemoLauncher.kt:38-41`: `startActivity(ACTION_VIEW)` without `try/catch (ActivityNotFoundException)` crashes on devices with no browser. `launch()` (`:25`) should be guarded the same way.
- `DeviceChecker.kt:26`: the first `checkAvailability` often returns `UNKNOWN_CHECKING`, which reports ARCore as "not supported" on first launch. Poll as `rememberDemoModeState` does.
- The hub never requests Full Space, so its `SpatialLayout` branch (`LauncherScreen.kt:31-42`) can't be reached on Aura. Either request Full Space or rely on the M6 fix for Home Space.

### m16. `Panel.visible` is a `var` in a serializable data class held in state. CONFIRMED
`ArcLayout.kt:18`. This is the same in-place-mutation hazard as M12 once layout editing (M14) lands. Make it `val` and use `copy`.

### m17. `SeededHash.unit` returns [0, 1] inclusive, and the hash has weak low bits. PLAUSIBLE
`SeededHash.kt:4-8`. Use a SplitMix64 finaliser (`z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9; z = (z xor (z ushr 27)) * 0x94D049BB133111EB; z xor (z ushr 31)`) and `(z ushr 40) / 2^24f` to get [0, 1).

---

## Verified OK (no action)
- Quaternion multiply, `rotate`, `inverse` and `compose` are correct. The OBB slab picking in local space is correct, and `StageMath.worldParts` applies model scale to size and offset correctly.
- XR ray to stage-local: `InputEvent.origin/direction` are documented as activity space (`InputEvent.kt:30-32`), and `pad.getPose(Space.ACTIVITY)` plus a divide by `getScale(Space.ACTIVITY)` matches that.
- AR anchor yaw: `atan2(dx, dz)` with `Quats.yaw` turns stage +Z toward the camera (correct).
- GLB: header, chunk alignment, padding, buffer views and accessors are valid. Winding is CCW from outside for box, cylinder, cone and sphere (checked by cross products). Ellipsoid normals use the gradient (correct). Cone slope normal is correct. `baseColorFactor` and `emissiveFactor` are converted from sRGB to linear (correct). The node per part and root layout matches `GltfModelEntity.nodes` order.
- SceneView `Quaternion.toRotation()` and the Node rotation both default to ZYX order (consistent).
- `Orbiter` outside a Subspace falls back to inline content when spatial UI is off (`Orbiter.kt:135-141`), so `EdgeOrbiter` is safe on phones. `Subspace` is a no-op without the XR feature.
- `requestFullSpace` and `requestHomeSpace` return `Unsupported` without XR and never throw except on cancellation, so the `runCatching` is fine.
- ARSceneView 4.82.1 handles the camera permission and ARCore install with its own overlays (`cameraPermissionOverlay`, `arCoreAvailabilityOverlay` defaults).
- No "Jenga" and no emoji in the in-scope modules.

---

## Summary

**Counts:** 5 BLOCKER, 16 MAJOR, 17 MINOR.

**Top 5 must-fix:**
1. **B1:** parent the XR pad to `session.scene.activitySpace`. Today nothing 3D appears on Aura.
2. **B2:** stop disposing the pad's child entities when the pad is rebuilt. Today the app crashes as soon as the user grants SCENE_UNDERSTANDING, and on `stage.reset()`.
3. **B3 + M13:** fix the inverted Network alert and scale the scenario thresholds. Today Normal day opens with 4 critical alerts and Outage clears them.
4. **B4:** make the Orbit Dash ticker injectable. Today `testDebugUnitTest` hangs forever and blocks the shared Gradle lock.
5. **B5 + M3:** open the slab sheet by `modelKey`, and stop overlay taps leaking into the AR/Preview stage.

Close behind: M1 (the Preview camera doesn't follow gestures), M6/M7 (dark theme on Aura in Home Space, unreadable launcher text in XR), and M4 (plane tracking is never configured, so anchoring is dead).
