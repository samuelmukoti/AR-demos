# REVIEW-B: Roomcraft + Spotlight (pre-v0.1)

Scope: `roomcraft-logic/`, `app-designstudio/`, `spotlight-logic/`, `app-showcase/`. I read core-xr only to check
the contract: stage-local metres; `onDrag` fires only when `StageConfig.dragModels == true` **and** the drag
starts on a pickable model; two-finger gestures go to `onTransform` whenever one is supplied and `dragModels`
is true (otherwise they orbit the Preview camera); XR delivers only `onPick` / `onSurfaceTap` on pinch-UP, with
**no `onDrag` / `onTransform`**, and does not draw `overlay`; `StageProjector.project` returns **pixels**.

Tests: `scripts/verify.sh :roomcraft-logic:test :spotlight-logic:test` gives BUILD SUCCESSFUL (all up to date,
exit 0). They pass, but several of them pass vacuously (see R-T and S-T).

Counts: **5 BLOCKER, 24 MAJOR (M1-M22 plus the test groups R-T and S-T), 14 MINOR**. CONFIRMED means I verified it by reading the code path end to end,
or by computing it. PLAUSIBLE means it depends on runtime layout or device behaviour that I could not run.

---

## BLOCKER

### B1. Roomcraft: the catalog is in centimetres but the stage is in metres. Everything is 100x too big, snapping uses a 5 m grid and every item overlaps. CONFIRMED
- `roomcraft-logic/.../FurnitureCatalog.kt:39-460`: all part sizes and poses are in cm (chair seat is `Vec3(45f, 5f, 45f)` at y=45).
- `app-designstudio/.../ui/RoomcraftScreen.kt:70-77`: `PlacedModel(pose = Pose3(item.position), scale = item.scale)` with no 0.01 factor. `onSurfaceTap` points (`:116-121`) are stage metres.
- `roomcraft-logic/.../Snapping.kt:11`: `GRID_SIZE_CM = 5f` is applied to metre positions (`RoomcraftViewModel.kt:92`), so the grid is 5 m.
- `RoomScene.kt:36-44` builds the OBB footprint in cm around a centre in metres. `RoomScene.kt:193` offsets a duplicate by `Vec3(50f,0,0)`, which is 50 m. `StarterLayouts.kt:57` puts chairs 70 m from the table.
- Failure: in Preview (camera at 4.5 m, `:104`) a chair is 45 m wide and 97 m tall, so the camera sits inside the furniture. In AR a chair is a building. The first drag of any item, with snapping on by default, snaps it to (0,0,0) or to a multiple of 5 m. Any two items within about 45 m are flagged "Overlapping". Duplicate sends the copy 50 m away. The manual criterion "a chair placed next to a real chair looks the same size" fails.
- Fix (smallest change, at the app boundary): keep the logic module in cm and convert in both screens:
  ```kotlin
  private const val CM = 0.01f
  pose = Pose3(item.position * CM, Quats.yawDegrees(item.yawDegrees)),
  scale = item.scale * CM,              // XR: item.scale * CM * XR_DOLLHOUSE
  onSurfaceTap = { p -> val cm = p * 100f; ... viewModel.placeItem(id, cm) }
  onDrag  = { d -> d.surfacePoint?.let { viewModel.moveItem(id, it * 100f) } }
  ```
  Also project labels with `item.position * CM`, and format measure distances with `Measuring.formatDistanceFromCm`. Make y = 0 explicit in `moveItem` (do not snap y). Alternative: convert the whole logic module to metres (catalog / 100, `GRID = 0.05f`, duplicate offset 0.5f, starter layouts / 100) and update the tests. Either way, add a VM or screen test that asserts a chair `PlacedModel` has a world-space width of about 0.45.

### B2. Spotlight: hotspot and part labels use pixels as dp and ignore the product's yaw, scale-pose and explode, so they land off the product and do not follow it. CONFIRMED
- `app-showcase/.../ViewerScreen.kt:190, 215, 259`: `.offset(screenPos.x.dp - 14.dp, screenPos.y.dp - 14.dp)`. The projector returns pixels, so on a 2.75x-density phone a hotspot at pixel (540, 900) is drawn at dp (540, 900), which is about 1485 px by 2475 px, off screen.
- `:171-183`: the hotspot point is `localCenter * scale`. It never applies `Quats.yawDegrees(uiState.currentYaw)` or the explode offset (the cushion hotspot stays put while the cushion flies away). `PartLabelsOverlay` `:249-254` also skips yaw and scale.
- Failure: no numbered hotspots are visible on most phones. Where they are visible, they stay still while the product auto-rotates under them, which fails §3.3 manual "hotspots stay attached while it spins".
- Fix:
  ```kotlin
  val rot = Quats.yawDegrees(uiState.currentYaw)
  val local = (explodedPoses[part.id]?.translation ?: part.localPose.translation) * scale
  val stagePoint = productPose.translation + rot.rotate(local)
  val p = stageState.projector.project(stagePoint) ?: continue
  Modifier.offset { IntOffset((p.x - 14.dp.toPx()).roundToInt(), (p.y - 14.dp.toPx()).roundToInt()) }
  ```
  Apply the same fix to `PartLabelsOverlay` and the callout card. Then fix `hotspotWorldPosition` (S5) and call it from here.

### B3. Spotlight: drag-to-spin never reaches the turntable, so the product cannot be spun in AR at all. CONFIRMED
- `ViewerScreen.kt:71-77` and `CompareScreen.kt:~95`: the `StageConfig` has no `dragModels = true`. Core-xr then never calls `onDrag` (`SceneViewStage.kt:147`). In AR the orbit lambda is a no-op (`SceneViewStage.kt:363`). In Preview the drag orbits the camera, so auto-rotate is never paused and inertia never happens.
- Failure: §3.1.3 "Drag to spin; it idles with a slow auto-rotate that stops on touch" does not work in AR, and in Preview it only looks right by accident.
- Fix: `StageConfig(dragModels = true, ...)`. Optionally add a large invisible pickable disc (`pickable = true`, `visible = true`, alpha 0, or a low turntable disc that §3.1.2 asks for anyway) so a drag that starts beside a small watch still spins it. Also see S9: the inertia units are wrong.

### B4. Roomcraft: rotation is never rendered, and a two-finger twist cannot change the yaw while snapping is on. CONFIRMED
- `RoomcraftScreen.kt:73` and `RoomcraftXRScreen.kt:102`: `Pose3(item.position)` drops `yawDegrees`. Rotated items, and the "Reading nook" 45-degree chair, render unrotated. The chairs in "Dinner for four" all face +Z instead of the table.
- `RoomcraftScreen.kt:142-143` with `RoomcraftViewModel.kt:109`: every pointer event computes `snapYaw(item.yaw + delta)`. Per-event deltas are about 0.5 to 3 degrees, below the 7.5-degree rounding threshold, so the yaw snaps straight back. Rotation never progresses with snapping on, which is the default.
- Fix: render `Pose3(pos, Quats.yawDegrees(item.yawDegrees))`. Accumulate the twist in gesture-local state and snap the accumulated value:
  ```kotlin
  var twistAccum by remember { mutableFloatStateOf(0f) }; var twistBase by remember { mutableFloatStateOf(0f) }
  // on first transform event of a gesture: twistBase = item.yawDegrees; twistAccum = 0
  twistAccum += t.rotationDegrees; viewModel.rotateItem(id, twistBase + twistAccum, record = false)
  ```
  Commit one history entry when the gesture ends (see M1).

### B5. Roomcraft: saving a layout whose name contains `/`, or one over 255 bytes, crashes the app. CONFIRMED
- `RoomcraftViewModel.kt:285-294`: `File(layoutsDir, "$name.json").writeText(...)` runs inside `viewModelScope.launch` with no try/catch. A `FileNotFoundException` or `ENAMETOOLONG` propagates to the uncaught handler and the process dies. `refreshLayouts` `:337-352` (`readText`) and `deleteLayout` have the same problem.
- Failure: a user types "Living room / v2" and Save crashes the APK.
- Fix: sanitise to a safe file stem, keep the display name inside the JSON, and wrap the I/O:
  ```kotlin
  val stem = name.trim().replace(Regex("[^A-Za-z0-9 _-]"), "_").take(60).ifBlank { "layout" }
  runCatching { withContext(Dispatchers.IO) { File(layoutsDir, "$stem.json").writeText(json) } }
      .onFailure { _errors.emit("Could not save: ${it.message}") }
  ```
  Expose `_errors` as a `SharedFlow` and show it in a snackbar.

---

## MAJOR (Roomcraft)

### M1. A drag records one undo step per pointer event and wipes the useful history. CONFIRMED
`RoomcraftViewModel.kt:87-99, 104-132`: each `moveItem`, `rotateItem` and `scaleItem` call does `_history.record`. One drag lasting one second produces about 60 records, more than the cap of 30, so every earlier edit is evicted and Undo steps back a few pixels at a time. One `onTransform` event also records twice (rotate plus scale).
Fix: add `beginGesture()` to snapshot the scene and `commitGesture()` to record once if the scene changed. Call them on `DragPhase.START` / `END` and on the first and last transform event. Add `record: Boolean = true` parameters, and skip `record` when `oldScene == newScene`.

### M2. Dragging moves the currently selected item, not the item under the finger. CONFIRMED
`RoomcraftScreen.kt:127-134` and `RoomcraftXRScreen.kt:128-135` use `scene.selectedId`. Core-xr fires `onDrag` (not `onPick`) when a press starts on a model, so a drag on an unselected sofa moves the previously selected chair, or nothing if nothing is selected. The item also jumps so its centre sits under the finger.
Fix: `val id = drag.pick?.modelKey ?: return`. On `START`, call `selectItem(id)` and store `grabOffset = item.position - surfacePoint`. On `MOVE`, `moveItem(id, surfacePoint + grabOffset)`.

### M3. A loaded layout reuses ids, so two items share one id. CONFIRMED
`RoomScene.kt:108`: `RoomSceneReducer.nextId` is a process-global counter starting at 1. Save a layout containing `item_1..item_3`, restart the app, open the layout and add a chair: it becomes `item_1` again. Move, Delete and Select then act on both items, the `PlacedModel` keys collide, and on XR `entities[pm.key]` (`XrStage.kt:137`) keeps only one entity, so one item becomes invisible and unpickable.
Fix: generate ids from the scene, e.g. `val n = (scene.items.mapNotNull { it.id.removePrefix("item_").toIntOrNull() }.maxOrNull() ?: 0) + 1`, or use a UUID. Add a test: load a layout containing `item_1`, add an item, and assert the ids are distinct.

### M4. No selection or "armed" feedback anywhere. CONFIRMED (adds detail to the known ghost gap)
- `RoomcraftScreen.kt:75` and `RoomcraftXRScreen.kt:104`: `highlightedParts = setOf("all")`. No part has the id `"all"`, so selected items look exactly like unselected ones on every renderer.
- `CatalogTray.kt:66`: `borderColor` is computed and never applied. With the ghost hidden (`RoomcraftScreen.kt:90`), the user has no sign that a catalog item is armed.
- Fix: `highlightedParts = model.parts.map { it.id }.toSet()` (or just the main parts), with a softer `highlightColor`. Add `.border(2.dp, borderColor, RoundedCornerShape(16.dp))` to `CatalogCard`. Render the §2.1.3 floor ring as an extra non-pickable `PlacedModel` (a thin emissive cylinder sized to the footprint). Tapping an armed card again should un-arm it.

### M5. Preview: two-finger zoom and twist of the camera are impossible. CONFIRMED
`RoomcraftScreen.kt:102, 135`: `dragModels = true` plus a non-null `onTransform` routes every two-finger gesture to `onTransform`, even with nothing selected (`SceneViewStage.kt:165`). After B1 is fixed, with 4.5 m framing, the user cannot zoom in on a chair.
Fix: `onTransform = if (scene.selectedId != null) { t -> ... } else null`. Core-xr reads the latest callbacks, so this takes effect immediately.

### M6. Overlap maths is wrong: the yaw sign is mirrored and touching edges count as overlap. CONFIRMED
- `RoomScene.kt:66-69`: the corners use `x' = x cos - z sin, z' = x sin + z cos`, which is a rotation by **-yaw**. `Quats.yawDegrees` (the renderer, once B4 is fixed) rotates by +yaw, `x' = x cos + z sin, z' = -x sin + z cos`. A sofa at 45 degrees is tested as if it were at -45 degrees, so the red warnings are wrong for any yaw that is not a multiple of 90. `LayoutCodec.rebase` (`LayoutCodec.kt:106-107`) has the same sign, so a re-based layout rotates positions one way and item yaws the other way. Pairwise distances survive, which is why the test passes, but the arrangement comes out mirrored.
- `Snapping.kt:77`: `max < min` treats equality as "no gap", so two 45 cm chairs at x=0 and x=45 report an overlap. §2.3 says touching is not an overlap. The test at `RoomcraftLogicTest.kt:444-461` adds a 0.1 gap and never tests real touching.
- Rug: every item on the rug is flagged "Overlapping", because the rug is counted.
- Fix: use `Vec2(cx + hw*c + hd*s, cz - hw*s + hd*c)` and the equivalent for the other corners, use `projection1.max <= projection2.min + 1e-4f || ...` for separation, and in rebase use `rx = dx*c + dz*s; rz = -dx*s + dz*c`. Exclude `catalogId == "rug"` (flat items) in `overlappingIds`. Add tests: two chairs exactly touching give no overlap; a 200x85 sofa at 45 degrees vs at -45 degrees with an asymmetric neighbour gives different results; and a rebase by 90 degrees maps an item at +X with yaw 0 to -Z with yaw 90 (`Quats.yawDegrees(90).rotate(+X) = -Z`).

### M7. Aura (XR) Roomcraft can only place, recolour, duplicate and delete. CONFIRMED
`RoomcraftXRScreen.kt:88-136`: the XR stage never emits `onDrag` or `onTransform`, so the `onDrag` at `:128` is dead code. The XR panels have no rotate or scale controls, no Undo/Redo, no Measure, no Snapping toggle, and no way back to Home Space or Preview (EXECUTION §A requires one). Positions are also stored in pad metres while models render at 0.25 scale (`:103`), so a layout saved on Aura opens on a phone with items four times too close together.
Fix:
- Tap-to-move: in `onSurfaceTap`, when `selectedCatalogId == null && scene.selectedId != null`, call `moveItem(selected, p / XR_SCALE)`.
- Add "Rotate -15 / +15" and "Scale -/+" buttons to `InspectorPanel`, which also helps phones.
- Add Undo, Redo, Measure and a "Home Space" button (`activity.requestHomeSpace()` or `modeState.select(PREVIEW)`) to the inspector panel.
- Store positions in room units: `pose = Pose3(item.position * CM * XR_SCALE, ...)` and divide incoming points by `CM * XR_SCALE`.
- Show `coachLine(stage.status, DemoMode.XR)` ("Pinch and drag the glowing pad…") in a panel, because nothing currently tells the user what to do first.

### M8. Aura in Home Space renders an empty phone UI. PLAUSIBLE
`MainActivity.kt:29`: when `mode == XR` but `isSpatial()` is false, which happens at launch (`XR_ACTIVITY_START_MODE_HOME_SPACE_MANAGED`), if the Full Space request is pending or denied, or after the user returns to Home Space, the app shows `RoomcraftScreen` with `DemoStage(mode = XR)`. The XR stage ignores `overlay`, so the panel shows no top bar, tray or inspector.
Fix: in `RoomcraftScreen`, `val mode = if (modeState.mode == DemoMode.XR) DemoMode.PREVIEW else modeState.mode`, plus a "Enter Full Space" button that calls `requestFullSpace()`.

### M9. Opening a layout skips the "tap floor to set origin" step, hides errors, and breaks undo. CONFIRMED
`RoomcraftViewModel.kt:299-317`: the loaded scene replaces the current one at stage coordinates. `LayoutCodec.rebase` is never called from the app (§2.1.8). `LoadResult.Error` is silently ignored (`:311-313`), so the §2.3 "readable error" never reaches the user. History is not recorded first, so Undo after Open jumps to an unrelated older state. `file.exists()` also runs on the main thread.
Fix: set `pendingLayout = result.scene` and show "Tap the floor to place this layout". The next `onSurfaceTap(p)` does `_scene.value = LayoutCodec.rebase(pending, p * 100f, cameraFacingYaw)` after `_history.record(old)`. Emit errors to the snackbar flow. Move the `exists` call into the IO block.

### M10. Measure gives approximate item distances, no feedback until the second tap, and labels pinned at the wrong points. CONFIRMED
- `RoomcraftScreen.kt:108-110`: when an item is picked, the measure point is `pick.point`, the ray's closest approach to the *part* centre (`Stage.kt:145-148`), not the item centre §2.1.6 asks for. Use `scene.items.first { it.id == pick.modelKey }.position`.
- `:195`: nothing is drawn after the first tap. Draw a dot at `points[0]`, and draw a line (Canvas) between the two points, not only the label.
- `DimensionTag` `:336-346`: it projects `item.position` (the floor centre) and offsets the label's **top-left** corner by -80 px. §2.1.3 wants the tag above the item. Project `position + Vec3(0f, footprint.y * scale, 0f)` (in stage units after B1) and centre the label with `Modifier.layout`, or `offset { IntOffset(x - w/2, y - h) }`.

### M11. Phone layout: the inspector covers the catalog tray. CONFIRMED (from the layout code; not run)
`RoomcraftScreen.kt:205-227`: `CatalogTray` (BottomCenter, full width) and `InspectorPanel` (BottomEnd, up to 360 dp, always shown even as a hint card) share the same bottom edge, and the FAB column (BottomStart) overlaps both. On a 360 to 412 dp phone the inspector hides most of the tray, so catalog items cannot be tapped.
Fix: put the inspector in a `Column` above the tray (`Modifier.align(BottomCenter).padding(bottom = trayHeight + 8.dp)`), show it only when `selectedId != null`, and move the FABs above the tray as well.

### M12. AR session failure is not wired, so the user gets a dead screen (both apps). CONFIRMED
`DemoStage(... onArUnavailable = ...)` is never passed in `RoomcraftScreen.kt:96`, `ViewerScreen.kt:80` or `CompareScreen.kt:102`. If ARCore fails (camera permission denied, or an install or update is needed), the AR view stays black with no fallback, despite the "switched to Preview" coach text.
Fix: `onArUnavailable = { modeState.select(DemoMode.PREVIEW) }`.

### R-T. Roomcraft tests that pass vacuously or check the wrong thing (MAJOR as a group). CONFIRMED
`roomcraft-logic/src/test/.../RoomcraftLogicTest.kt`:
- `:74-92`: "bounding box matches declared footprint" is tautological, because `footprint` is computed from `bounds()` (`FurnitureCatalog.kt:83` etc.). Declare literal footprints, e.g. chair `Vec3(45f, 97.5f, 45f)`, and compare.
- `:259-298, 349-374`: the undo test asserts `undo(scene2) == scene2`, which is the wrong model. The redo test only checks not-null. "Undo then redo for every action type" covers only `Add` and never calls redo. Rewrite it as: for each action (Add, Move, Rotate, Scale, Recolour, Duplicate, Delete, ClearAll), `record(s0); s1 = reduce(s0, a); assert undo(s1) == s0; assert redo(s0) == s1`.
- `:464-474`: the "rotated overlap" sofas at 0 and 100 cm overlap whether or not either is rotated. This does not test rotation (see M6).
- `:444-461`: "touching edges" adds a 0.1 cm gap (see M6).
- `:659-670`: the starter-layout overlap test asserts `assertNotNull` on a non-null Set, so it always passes. It hides that "Dinner for four" has the west and east chairs at x = ±70 inside the 150 cm table (`StarterLayouts.kt:57, 89-103`), so the layout loads with red warnings. Set `chairDistance` to `75f + 22.5f + 2f` for the side chairs (they need a separate distance from the z-axis chairs, `45f + 22.5f + 2f`) and assert `overlappingIds(dinnerForFour()).isEmpty()`. Chair under table is not modelled.
- `:541-564`: the round-trip uses `catalogId = "table"`, which does not exist. Missing tests: an unknown `catalogId` in a file, NaN or out-of-range scale, and id uniqueness after a load (M3).

---

## MAJOR (Spotlight)

### M13. Compare is unreachable. CONFIRMED
`SpotlightViewModel.enableCompareMode` (`:145`) has no callers (`grep` over `app-showcase` finds only the definition), so `CompareScreen` can never be shown and §3.1.6 is missing.
Fix: add a "Compare" button in the Viewer `BottomSheet` that opens a product picker (the other three products) and calls `viewModel.enableCompareMode(picked)`. In `CompareScreen.kt` space the products by their bounds (`x = ±(b1.halfWidth + b2.halfWidth + 0.05) * scale`), because at INSPECT the fixed ±0.2 m overlaps the drone.

### M14. Tapping a hotspot does not turn the product, and `faceHotspotYaw` returns radians. CONFIRMED
- `ViewerScreen.kt:200-201` only toggles the selection. §3.1.4 also requires turning the product to face that hotspot toward the viewer. `Turntable` has no `setYaw` or `animateTo`.
- `Hotspots.kt:45-50`: `atan2` gives radians, which `normalizeDegrees` then treats as degrees. For headphones/driver with the camera at +X, the correct answer is 180 degrees but the function returns 3.14 (the "degrees" value is really radians). The shorter-direction wrap never triggers, because |rad| <= 2π < 180.
- Fix:
  ```kotlin
  val yawNeeded = Math.toDegrees((cameraAngle - currentAngle).toDouble()).toFloat()
  return ((yawNeeded % 360f + 540f) % 360f) - 180f   // (-180, 180]
  ```
  Add `Turntable.turnTo(targetYaw, durationMs)`, which sets `lastInteractionTime` and eases toward the target by the shorter delta. In AR, compute the camera position in stage space from the projector or ARCore camera pose. In Preview, use the orbit camera's yaw.

### M15. Size mode does not keep the base on the surface, and the explode pushes parts through the table. CONFIRMED
`ViewerScreen.kt:62-67` places the product at `Vec3(0,0,0)` × `scale`, and `adjustPoseForSizeMode` is never called. `headphones` min.y is -0.0255 and `smartwatch` min.y is -0.06 (`strap_bottom` at y = -0.02 with height 0.08), so at INSPECT (3x) the watch sinks 18 cm into the table. The explode vectors also move parts down: speaker `base` by -0.3 m, watch `strap_bottom` by -0.4 m, headphone cushions by -0.2 m. They are also 5 to 25x the product size (exploded extents: headphones 1.05 m, watch 0.96 m tall, drone 1.4 m), so in Preview (1.1 m camera) parts leave the frame.
Fix: `pose = adjustPoseForSizeMode(product, sizeMode, Pose3(rotation = yawQ))`. Lift the base so that `min over t` of the exploded bounds stays at y ≥ 0 (e.g. add `liftY = max(0, -minExplodedY) * explodeT`). Rescale the explode vectors to about 0.6 to 1.5x the product's largest dimension, and avoid negative y. Add a test that the exploded `min.y` is ≥ 0 at t = 1 and that `adjustPose` plus the product bounds rest on y = 0.

### M16. Hotspot world-position maths applies the translation twice. CONFIRMED
`Hotspots.kt:24-29`: `worldCenter = pose.transformPoint(scaled)` already includes the translation. That result is then rotated about the origin and the translation is added again. With pose `(1,2,3)` and yaw 0 the result is `c + 2T`. `HotspotsTest.kt:76-89` only asserts `pos1 != pos2`.
Fix: `return productPose.translation + Quats.yaw(yawRad).rotate(productPose.rotation.rotate(localCenter * productScale))`. Decide on degrees or radians: the test passes `90f` and `180f` into `Quats.yaw`, which takes radians. Name the parameter `productYawDegrees` and use `Quats.yawDegrees`.

### M17. Turntable inertia is effectively zero, and friction depends on frame rate. CONFIRMED
`Turntable.kt:41`: `angularVelocity = deltaYaw` stores the degrees from the last pointer event (about 2 to 5 degrees) as degrees per second, and `update` integrates `v * dt`. A fling therefore coasts about 0.1 degrees. `:32`: `v *= friction` runs per call regardless of `dt`.
Fix: track `v = deltaYaw / dtSinceLastDrag` (with a clamp) and on update use `v *= friction.pow(dt * 60f)`. In the VM, compute `dt` from the time source instead of the hard-coded 0.016. Add a test that a 300 deg/s fling coasts more than 20 degrees and then stops.

### M18. Bag merges different configurations and loses variant and options. CONFIRMED
`Pricing.kt:63` matches lines on `productId && unitPrice`. Smartwatch "Silver" (+$50) and "Space Black + GPS" (+$50) both cost $479.00, so they merge into one "Chronos X Smartwatch ×2" line. `BagLine` has no `variantId` or `selectedOptions`, so the bag cannot "list configured items" (§3.1.7).
Fix: add `variantId` and `options` to `BagLine`, match on `(productId, variantId, options)`, show "Silver · GPS" in `BagLineCard`, and key `changeQuantity` on the same tuple. Add a test with these two configurations.

### M19. Spotlight XR on Aura. This adds detail to the known FIX-LIST gap. CONFIRMED
On Aura, `ViewerScreen` gets `mode = XR` and core-xr requests Full Space. `DemoStage` drops the whole `overlay` in XR (Back button `:102`, `ModeSwitcher` `:114`, hotspots, part labels, coach line). Only the `BottomSheet` outside the stage remains, and there is no `BackHandler`, so the user cannot get back to the carousel or Home Space. The default variants are near-black (`0x1A1A1A`, `0x2A2A2A`, `0x2C2C2C`) and render transparent on optical see-through glasses, so the default headphones and drone are almost invisible.
Fix (beyond the planned `SpatialLayout` branch): on XR, default to the brightest variant, or brighten part colours (e.g. `lerp(color, white, 0.35)` plus emissive accents) when `isSpatial()`. Put Back and Home Space in the configurator panel.

### M20. No system Back handling, and the AR stage resets every time the user changes screen. CONFIRMED
There is no `BackHandler` in `app-showcase`, so system Back in Viewer, Bag or Compare exits the app. `ViewerScreen.kt:37-38` and `CompareScreen.kt:28-29` create `rememberDemoModeState` and `rememberStageState` per screen. Viewer → Bag → Viewer therefore tears down the AR session, loses the anchor and forces a rescan, and Preview is forced again (`preferPreview`).
Fix: add `BackHandler(uiState.screen != CAROUSEL) { viewModel.navigateToScreen(previous) }` in `MainActivity`. Hoist the mode and stage state into `MainActivity`, or keep the Viewer composed under Bag/Compare.

### M21. The 60 Hz ViewModel loop recomposes the whole app and keeps running in the background. CONFIRMED (cost PLAUSIBLE)
`SpotlightViewModel.kt:61-69`: `while (true) { update; _uiState.value = copy(currentYaw); delay(16) }` runs from `init` for the life of the VM, including on the Carousel, Bag and checkout screens and while the app is backgrounded. `MainActivity` collects the whole `uiState`, so every screen recomposes 60 times a second. In the Viewer that rebuilds the explode maps and model copies every frame.
Fix: keep yaw in its own `MutableStateFlow<Float>` and drive it from a `LaunchedEffect` + `withFrameNanos` inside `ViewerScreen`/`CompareScreen` only. That way it stops automatically when the screen leaves composition or the app stops.

### M22. In AR the placement coach line is hidden behind the bottom sheet. PLAUSIBLE
`ViewerScreen.kt:117-122` puts the `CoachMark` at bottom padding 120 dp, inside the stage overlay. The always-expanded `BottomSheet` (`:144-156`, about 400 dp: price, swatches, two option rows, slider, button) is drawn on top of it, so "Tap a surface to place" is never visible during scanning. `rememberModalBottomSheetState` and `expanded` (`:283-284`) are unused.
Fix: move the coach line to `TopCenter`, and collapse the sheet to a peek row (name, price, "Customize" chevron) until it is expanded.

### S-T. Spotlight tests that pass vacuously (MAJOR as a group). CONFIRMED
- `HotspotsTest.kt:10-25` passes `90f` and `180f` into a function that takes radians and asserts only `!=`. `:48-74` assert only `|yaw| <= 180`, which any radian value satisfies. Assert concrete values instead: for headphones/driver with the camera at +X, expect `faceHotspotYaw == 180 or -180`. For the smartwatch display (+Z) with the camera at +X, expect `+90`. With the camera at -X, expect `-90`. With the product yaw at 90, `hotspotWorldPosition` of a +X point should equal -Z.
- `ExplodeTest.kt:342-349` / `Explode.kt:33, 87`: `transformAabb(part.localBounds(), pose)` transforms bounds that are already translated, so the translation is applied twice. The check uses boxes at `2*rest + offset`. I recomputed with correct OBB→AABB transforms: the current data has no overlaps at t = 1, so this is a broken check rather than broken data. Fix: `Aabb(-size/2, size/2)` and then `transformAabb(..., pose)`.
- There is no test that "no asset paths anywhere" (§3.3). Add a reflection or `toString` scan of `allProducts()` for `.glb`, `.gltf` and `assets/`.
- `configuratorReducer` is tested but unused: the VM duplicates its logic (`SpotlightViewModel.kt:71-121`). Either route the VM through the reducer or delete one copy, so the tests cover the code that ships.

---

## MINOR

1. Drone rotors do not spin (§3.2): `rotorSpinAngle` is unused. In the frame loop, set `rotorN.localPose.rotation = Quats.yawDegrees(rotorSpinAngle(t, 3f))`. CONFIRMED.
2. `ProductCatalog.kt:63, 71, 79+`: the cups and cushions are cylinders "rotated" with `Quats.yawDegrees(90f)`. A yaw about Y does nothing to a Y-axis cylinder, so the ear cups lie flat like pucks. Use `Quats.axisAngle(Vec3(0f,0f,1f), PI/2)`. CONFIRMED.
3. `ProductCatalog.kt:161`: "Aura Pro Headphones" collides with the target device's brand (XREAL Aura) in a public demo. Rename, e.g. "Halo Pro". CONFIRMED.
4. `FurnitureCatalog.kt:483-497`: `withColor` matches nothing for the plant (pot, soil, trunk, foliage) or the bookshelf sides, so recolouring the plant has no effect and the starter layout's plant colour is ignored. Add `"pot"`. CONFIRMED.
5. `LayoutCodec.load` (`LayoutCodec.kt:~70-85`) does not validate `catalogId`, NaN or infinite values, scale range or duplicate ids. `rgb(it)` (`:79`) forces alpha to 0xFF, so the round trip is not exact for non-opaque colours. Validate each item and return `Error("Unknown item 'x'")`, clamp the scale, and use `PartColor(it)`. CONFIRMED.
6. `RoomcraftScreen.kt:157-158`: `canUndo()` and `canRedo()` are plain functions, not state. They only refresh because a scene change happens to recompose the screen. Expose a `StateFlow<Pair<Boolean,Boolean>>` updated on every history change. PLAUSIBLE stale button state.
7. `TopBar.kt:41-96`: the title, six 48 dp buttons and a badge in one Row exceed 360 dp, so the buttons clip on small phones. Move Save, Open and Clear into an overflow menu. PLAUSIBLE.
8. `TopBar.kt:267`: `"${size / 1024} KB"` shows "0 KB" for every layout. The open list (`:215-226`) does not scroll. Use `formatFileSize` and `verticalScroll`. CONFIRMED.
9. `RoomcraftXRScreen.kt:209-288`: the inspector panel content (inspector, layouts, starters, Clear) is about 650 dp in a 600 dp non-scrolling panel, so "Clear All" clips. "Clear All" on XR also has no confirmation. Add `verticalScroll`, reuse the confirmation dialog, and make the panel 720 dp tall. PLAUSIBLE.
10. `InspectorPanel.kt:130`: "Reset scale" uses the Undo icon, which reads as Undo. Use `Icons.Rounded.RestartAlt` or `AspectRatio`. CONFIRMED.
11. Spotlight `PartLabelsOverlay` (`ViewerScreen.kt:266`) shows raw ids ("cup_left"). Add `displayName` to the parts map, e.g. "Left cup". CONFIRMED.
12. Spotlight Viewer has no bag badge and no feedback after "Add to Bag" (§3.1.7). Only the Carousel shows the count. Add a badge on the bag icon and a short snackbar or confirmation pulse. Checkout (`BagScreen.kt:137-150`) does not clear the bag. CONFIRMED.
13. Roomcraft Preview floor is a 2.5 m radius disc. §2.2 says an empty 4 x 4 m floor, so draw a 4 m grid or square. Also the AR coach line disappears after anchoring without telling the user to pick a catalog item. Pass `placeHint = "Pick an item below, then tap the floor"`. CONFIRMED.
14. `RoomcraftViewModel.kt:269-280`: `loadStarterLayout` records history even when the name is unknown. Duplicate always offsets +X in world space, ignoring yaw, and can land outside the floor or on another item. Offset along the item's local +X and check for overlap. CONFIRMED.

No emoji, "Jenga", `.glb` or asset-file references were found in the four modules' sources.

---

## Top must-fix order
1. B1 units (cm vs m). Until this is fixed, nothing in Roomcraft is usable in AR or Preview.
2. B2 hotspot pixel/dp and yaw (Spotlight's signature feature is invisible or detached).
3. B3 `dragModels = true` for the Spotlight spin, then M17 inertia.
4. B4 render the yaw and fix snapped twist, plus M2 drag the picked item and M1 one undo step per gesture.
5. B5 save crash, plus M3 duplicate ids after load.

Then M13 (Compare unreachable), M7/M8/M19 (Aura usability) and M12 (AR fallback).
