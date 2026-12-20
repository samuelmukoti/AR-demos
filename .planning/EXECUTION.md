# Execution brief (authoritative; overrides PRODUCT-PLAN.md / TECH-PLAN.md where they conflict)

Read in this order: this file, then `PRODUCT-PLAN.md` (WHAT), then `TECH-PLAN.md` (HOW). The working
probe project in `.planning/probe/` compiled into an APK in this container. Copy its build-file
patterns and API usage, which are known to compile.

Release goal: GitHub Release **v0.1** of the public repo `samuelmukoti/AR-demos`, with signed
APKs for the 4 demo apps plus the launcher. Quality bar: an MVP that impresses ("mind-blowing"):
polished Compose UI, a rich procedural 3D look, smooth animations, no dead ends.

## A. Target devices (hard requirement)

1. **XREAL Aura (Android XR, wired optical see-through glasses, with a compute puck) is a first-class
   target.** Android XR runs Android 14+, and XREAL recommends API 35+. Aura has **no camera passthrough**
   and **no classic ARCore** (`com.google.ar:core` / SceneView `ARScene` will NOT work there). Input is
   hand tracking (pinch/point), plus the touchpad on the puck.
   On Aura and other Android XR devices the app must use the **Jetpack XR** path:
   - `androidx.xr.compose:compose:1.0.0-rc02`: `Subspace`, `SpatialPanel`, `Orbiter`,
     `LocalSpatialCapabilities`, `LocalSession`.
   - `androidx.xr.scenecore:scenecore:1.0.1`: `GltfModel` and `GltfModelEntity` for 3D content, built
     from **GLB bytes produced at runtime by our pure-Kotlin PartSpec→GLB writer** (no asset files).
     Use `InteractableComponent` / `MovableComponent` for pinch-to-select/move where practical.
   - `androidx.xr.arcore:arcore:1.0.0` + `androidx.xr.runtime:runtime:1.0.0`: plane tracking
     (`Config.Builder(session.config).setPlaneTracking(PlaneTrackingMode.HORIZONTAL_AND_VERTICAL)`,
     `Plane.subscribe(session)`, `PlaneLabel.TABLE/FLOOR`), `androidx.xr.arcore.hitTest(session, ray)`,
     anchors. Needs runtime permission `android.permission.SCENE_UNDERSTANDING_COARSE` (declare it,
     request it in XR mode only).
   - Request **Full Space** when 3D content is shown (multiple panels and 3D entities), and offer a way back
     to Home Space.
   - Optical see-through: black renders as transparent. Use bright, saturated, light-emitting colours
     and avoid dark panel backgrounds in XR mode (use translucent light surfaces, high contrast text).
2. **ARCore phones**: SceneView `io.github.sceneview:arsceneview:4.82.1` + `com.google.ar:core:1.58.0`
   (`ARScene`, primitive nodes `CubeNode`/`CylinderNode`/`SphereNode`/...).
3. **Anything else** (emulator, unsupported phone): Preview mode (SceneView non-AR `Scene` + orbit
   camera), so the demo never dead-ends.
Mode choice at runtime: `LocalSpatialCapabilities.current.isSpatialUiEnabled` → XR; else
`ArCoreApk.checkAvailability` OK → AR; else Preview. The user can always switch to Preview.

## B. Toolchain (overrides TECH-PLAN §0.1 and §1, as verified by the probe)

- SDK: `sdk.dir=/workspaces/fine-flint/android-sdk` (user-writable; has android-36 and android-37.1).
  `local.properties` is gitignored.
- `compileSdk { version = release(37) { minorApiLevel = 1 } }`, `targetSdk = 36`, `minSdk = 26`
  (Aura is API 34+, so 26 installs on it and keeps phones).
- Use the probe's `gradle/libs.versions.toml` (AGP 9.5.3, Kotlin 2.5.0, Compose BOM 2026.12.00,
  core-ktx 1.20.0, lifecycle 2.11.1, ktor 3.6.3, coroutines 1.11.0, serialization 1.13.0) and ADD:
  `xrRuntime = "1.0.0"`, `xrArcore = "1.0.0"` (`androidx.xr.runtime:runtime`, `androidx.xr.arcore:arcore`).
- AGP 9 built-in Kotlin: never apply `org.jetbrains.kotlin.android`, and don't use `kotlinOptions`/`composeOptions`.
- Bytecode 17 everywhere. JUnit 4.
- **Builds: ONLY via `scripts/verify.sh <tasks>`** (JDK 21, no daemon, `flock /tmp/xr-gradle.lock`).
  The container has a 1000-pid cap with about 950 in use, so only ONE Gradle build may run at a time.
  Never run `./gradlew` directly, never start a Gradle daemon, and never run builds in parallel.
  Build only the modules you own (e.g. `scripts/verify.sh :roomcraft-logic:test :app-designstudio:assembleDebug`).
- Release: every app has a `release` build type, signed via a signing config read from
  `keystore.properties` (gitignored) with keys `storeFile, storePassword, keyAlias, keyPassword`.
  If that file is absent, fall back to the debug signing config so the build still works.
  `ndk { abiFilters += listOf("arm64-v8a") }` for release (Aura and modern phones),
  `isMinifyEnabled = false` for v0.1 (avoid R8 breakage of Filament/Ktor reflection).
  `versionName = "0.1.0"`, `versionCode = 1`.

## C. Module map (TECH-PLAN §4, plus Aura)

`:core-logic` (JVM), `:core-xr` (AAR), `:wobblestack-engine` (JVM), `:relay-server` (JVM),
`:roomcraft-logic`, `:spotlight-logic`, `:orbitdash-logic` (JVM), `:app-wobblestack`,
`:app-designstudio` (Roomcraft), `:app-showcase` (Spotlight), `:app-spatialdash` (Orbit Dash),
`:app-launcher` (XR Demo Hub). Delete `app/`, `app-jenga/` (after porting nothing; it is a rewrite),
the core-xr draft files, and the stale docs listed in TECH-PLAN §4.

Application IDs: `com.samuelmukoti.ardemos.wobblestack`, `.roomcraft`, `.spotlight`, `.orbitdash`,
`.hub`. Kotlin packages: `com.ardemos.<module>` (e.g. `com.ardemos.core.logic`, `com.ardemos.core.xr`,
`com.ardemos.wobblestack.engine`, `com.ardemos.roomcraft`).

## D. Shared contracts owned by unit 0 (frozen once unit 0 lands)

`:core-logic`: `Vec3`, `Quat`, `Pose3`, `Ray`, `Aabb`, `PartSpec(id, primitive, size, localPose, color,
emissive)`, `Primitive {BOX, CYLINDER, SPHERE, CONE}`, `PartColor(argb)`, `Model(id, parts)`,
`TimeSource`/`FakeTimeSource`, `SeededHash.unit(seed, i)`, onboarding `OnboardingState` + `reduce`,
`projectToScreen`, `pickParts(ray, parts)`, and **`GlbWriter.write(model): ByteArray`** (glTF 2.0
binary; per-part mesh with POSITION/NORMAL/indices, a PBR material per colour, emissive supported,
one node per part with TRS so parts can animate). The GLB writer must be JVM-tested to be valid.
`:core-xr`: `DemoMode {XR, AR, PREVIEW}`, `rememberDemoMode()`, `DemoStage(...)` that renders a list of
`PlacedModel(model, pose, scale, highlighted)` in all three modes (SceneView primitives in AR/Preview;
SceneCore `GltfModelEntity` from GLB bytes in XR), with world tap/pinch → `onPick(modelId, partId)` /
`onPlace(pose)`, `SpatialOrFlat`, `XrPanel`, `SuiteTheme` (light-on-dark for phones, translucent light
for OST glasses), `PermissionGate` (camera for AR, scene understanding for XR).

## E. Rules for every coding agent

- Own only your listed directories. If a shared contract is missing something, add it in a
  backwards-compatible way and say so in your hand-back.
- Every logic acceptance criterion in PRODUCT-PLAN for your app becomes a JUnit test.
- Never put "Jenga" in user-facing strings, labels, comments or docs.
- No asset files and no `.glb` paths. Generate everything procedurally.
- No emoji as icons (use Material icons / vector drawables). Adaptive icons as vector XML.
- Before hand-back: run your module tests plus `assembleDebug` for your app through `scripts/verify.sh`,
  and include the tail of the output. Commit your work with a clear message (git user is already
  configured; don't push). Report honestly what is unverified.
