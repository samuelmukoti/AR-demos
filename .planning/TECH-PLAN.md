# Technical Plan: XR Demo Suite

Owner: technical/build planner. Companion to `PRODUCT-PLAN.md`, which decides WHAT gets built. This
file decides HOW it is built and verified. Versions marked (V) were checked against
`maven-metadata.xml` on Google Maven / Maven Central on 2026-12-20. Probe results come from a
scratch build in `/tmp/xrprobe` (section 9).

## 0. Hard environment constraints (read first)

1. **The Android SDK is read-only with only `platforms/android-36` and `build-tools/36.0.0`.**
   `/opt/android-sdk` is root-owned, so `sdkmanager` cannot add `android-37`. That decides the
   whole AndroidX pin set (section 1): Compose UI >= 1.12, material3 >= 1.5, core >= 1.19 and
   lifecycle >= 2.11 all declare `minCompileSdk=37` in their AAR metadata, so they are off-limits.
2. **The container has a 1000-pid cgroup cap (`/sys/fs/cgroup/pids.max`) and about 950 pids are
   used by things outside this project** (about 37 idle docker containers and a headless Chrome).
   A normal Gradle run (client JVM + forked daemon) hits `unable to create native thread`.
   What works: run Gradle **in-process with no daemon fork** and lean JVM flags (section 6). And
   **only one Gradle build may run at a time** in this container. Parallel coding agents must
   serialise builds through `flock /tmp/xr-gradle.lock` (section 6).
3. There is no device or emulator. "Verified" means it compiles, `assembleDebug` succeeds and JVM
   unit tests pass. Everything that needs a camera, a headset or a network peer is unverified and
   the README must say so (product plan section 7).

## 1. Toolchain and version catalog

| Item | Choice | Notes |
|---|---|---|
| Gradle wrapper | **9.8.1** (V) | Distribution downloads from services.gradle.org. Pin `distributionSha256Sum=dce76f55f8e251a3a1f130eb120f30b3d271de2b76c9b0729d316b5a1b6dc01f` |
| AGP | **9.5.3** (V, latest stable; 9.6.0-rc01 and 9.7.0-alpha01 exist, do not use them) | AGP 9 has **built-in Kotlin**: do **not** apply `org.jetbrains.kotlin.android`, and drop `kotlinOptions {}` and `composeOptions {}`. AGP 9.5.3 bundles KGP 2.2.10 and is lifted to 2.5.0 by putting KGP on the root classpath (below) |
| Kotlin | **2.5.0** (V) | Plugins `org.jetbrains.kotlin.jvm`, `.plugin.compose`, `.plugin.serialization`, all 2.5.0 |
| JDK | Run Gradle on **JDK 21** (`/opt/java-21`) | No toolchain auto-provisioning (foojay cannot detect `/opt`). Every module **targets bytecode 17**: Java `source/targetCompatibility = 17` and Kotlin `jvmTarget = JVM_17`. With mixed targets, Android modules fail to consume JVM modules (the JVM-version attribute mismatches) |
| compileSdk / targetSdk | **36 / 36** | Forced by constraint 0.1. Pin `buildToolsVersion = "36.0.0"` if AGP asks for a build-tools version that isn't installed |
| minSdk | **26** | ARCore, SceneView and Jetpack XR all allow 24. 26 lets launcher icons be XML adaptive icons only (no PNGs exist in the repo) |

`gradle/libs.versions.toml` (all versions V; AndroidX pins are the newest whose `minCompileSdk <= 36`):

```toml
[versions]
agp = "9.5.3"
kotlin = "2.5.0"
coroutines = "1.11.0"
serialization = "1.13.0"
ktor = "3.6.3"
composeBom = "2026.06.01"     # ui 1.11.4, material3 1.4.0; same BOM SceneView 4.82.1 is built against
coreKtx = "1.18.0"            # 1.19+ needs compileSdk 37
activityCompose = "1.13.1"
lifecycle = "2.10.0"          # 2.11+ needs compileSdk 37
arcore = "1.58.0"
sceneview = "4.82.1"
xrCompose = "1.0.0-rc02"      # newest non-alpha; 1.1.0-alpha01 also exists
xrScenecore = "1.0.1"
junit = "4.13.2"

[libraries]
androidx-core-ktx = { module = "androidx.core:core-ktx", version.ref = "coreKtx" }
androidx-activity-compose = { module = "androidx.activity:activity-compose", version.ref = "activityCompose" }
androidx-lifecycle-viewmodel-compose = { module = "androidx.lifecycle:lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-lifecycle-runtime-compose = { module = "androidx.lifecycle:lifecycle-runtime-compose", version.ref = "lifecycle" }
compose-bom = { module = "androidx.compose:compose-bom", version.ref = "composeBom" }
compose-ui = { module = "androidx.compose.ui:ui" }
compose-ui-tooling = { module = "androidx.compose.ui:ui-tooling" }
compose-ui-tooling-preview = { module = "androidx.compose.ui:ui-tooling-preview" }
compose-material3 = { module = "androidx.compose.material3:material3" }
arcore = { module = "com.google.ar:core", version.ref = "arcore" }
sceneview-ar = { module = "io.github.sceneview:arsceneview", version.ref = "sceneview" }
xr-compose = { module = "androidx.xr.compose:compose", version.ref = "xrCompose" }
xr-scenecore = { module = "androidx.xr.scenecore:scenecore", version.ref = "xrScenecore" }
kotlinx-coroutines-core = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-core", version.ref = "coroutines" }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
kotlinx-coroutines-test = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-test", version.ref = "coroutines" }
kotlinx-serialization-json = { module = "org.jetbrains.kotlinx:kotlinx-serialization-json", version.ref = "serialization" }
ktor-client-core = { module = "io.ktor:ktor-client-core", version.ref = "ktor" }
ktor-client-websockets = { module = "io.ktor:ktor-client-websockets", version.ref = "ktor" }
ktor-client-okhttp = { module = "io.ktor:ktor-client-okhttp", version.ref = "ktor" }
ktor-client-cio = { module = "io.ktor:ktor-client-cio", version.ref = "ktor" }
ktor-server-core = { module = "io.ktor:ktor-server-core", version.ref = "ktor" }
ktor-server-cio = { module = "io.ktor:ktor-server-cio", version.ref = "ktor" }
ktor-server-websockets = { module = "io.ktor:ktor-server-websockets", version.ref = "ktor" }
ktor-server-test-host = { module = "io.ktor:ktor-server-test-host", version.ref = "ktor" }
junit = { module = "junit:junit", version.ref = "junit" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-jvm = { id = "org.jetbrains.kotlin.jvm", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
kotlin-serialization = { id = "org.jetbrains.kotlin.plugin.serialization", version.ref = "kotlin" }
```

Root `build.gradle.kts` declares all five plugins with `apply false`. That puts KGP 2.5.0 on the
classpath for AGP's built-in Kotlin. Testing is JUnit 4 everywhere: one runner for JVM and Android
unit tests, and no platform-launcher setup is needed.

**Upgrade path (not now):** once `platforms;android-37.0` is installed (needs root), move to
compileSdk 37, BOM 2026.12.00 (ui 1.13.1, material3 1.5.0), core-ktx 1.20.0 and lifecycle 2.11.1.

## 2. AR / XR stack decision

| Option | Phone AR | Procedural geometry | Android XR headset | Verdict |
|---|---|---|---|---|
| (a) ARCore 1.58.0 + SceneView `arsceneview` 4.82.1 | Yes: Compose `ARScene {}`, plane renderer, anchors, hit tests | Built-in `CubeNode`, `CylinderNode`, `SphereNode`, `ConeNode`, `CapsuleNode`, `TorusNode`, `MeshNode` plus `materialLoader.createColorInstance(Color)` | No (needs Play Services for AR) | **Primary** |
| (b) Jetpack XR (`xr.compose` 1.0.0-rc02, `scenecore` 1.0.1, `xr.arcore` 1.0.0) | No phone camera AR | SceneCore takes glTF or `MeshEntity`/`CustomMesh`; `GltfModel.create(session, ByteArray, key)` loads GLB **bytes** | Yes: `Subspace`, `SpatialPanel`, `Orbiter`, `SpatialGltfModel` | **Secondary, XR mode only** |
| (c) Raw ARCore + Filament 1.82.0 | Yes | Hand-written vertex/index buffers and `.filamat` materials (needs `matc`, which is not available here) | No | Rejected: SceneView already wraps Filament 1.77.3 and saves weeks |

**Decision.** Every app depends on `:core-xr`, which exposes one `DemoStage` composable with three
modes (product plan rule 2):
- **AR**: `ARScene` with `sessionConfiguration = { _, c -> c.planeFindingMode = HORIZONTAL; c.instantPlacementMode = LOCAL_Y_UP }`; renders `PartSpec`s as primitive nodes under `AnchorNode`s.
- **Preview**: SceneView's non-AR `Scene` with an orbit camera and a ground plane, using the same
  `PartSpec` renderer. This is the fallback when ARCore is unavailable, and the default for Spotlight.
- **XR**: chosen when `LocalSpatialCapabilities.current.isSpatialUiEnabled`. UI goes in
  `SpatialPanel`s and `Orbiter`s inside a `Subspace`. 3D content comes from a pure-Kotlin
  **PartSpec-to-GLB writer** (in `:core-logic`, JVM-tested), loaded with
  `GltfModel.create(session, bytes, key)` and shown with `SpatialGltfModel`. If that slips, the XR
  fallback shows the Preview `Scene` inside a `SpatialPanel` (use `SurfaceType.TextureSurface`).

**XR without breaking phones.** `androidx.xr.compose` is an ordinary AAR (minSdk 24). On phones
`isSpatialUiEnabled` is false and the code takes the flat path, so phone builds and runs are
unaffected. Manifest: `<uses-feature android:name="android.software.xr.api.spatial" android:required="false"/>`,
`<uses-feature android:name="android.hardware.camera.ar" android:required="false"/>`,
`<meta-data android:name="com.google.ar.core" android:value="optional"/>` (SceneView already merges
`optional`), and on the activity
`<property android:name="android.window.PROPERTY_XR_ACTIVITY_START_MODE" android:value="XR_ACTIVITY_START_MODE_HOME_SPACE_MANAGED"/>`.
Check availability at runtime with `ArCoreApk.checkAvailability` and drop to Preview when it fails.
Text stays in 2D Compose overlays projected from world space (product rule 4), so `TextNode` is
not needed.

## 3. Hilt

**Drop it.** Demo apps have one activity and a few ViewModels. Use `viewModel { MyVm(dep) }`
factories and plain constructor injection. This removes kapt/KSP, AGP 9 kapt friction and build
time. Hilt 2.61 exists if it is ever wanted.

## 4. Module layout

```
settings.gradle.kts includes:
  :core-logic          JVM   PartSpec, Vec3/Quat/Mat4/Ray, projectToScreen, ray-vs-OBB picking,
                             onboarding reducer, Clock/TimeSource, seeded hash RNG,
                             PartSpec -> GLB writer, JSON helpers
  :core-xr             AAR   DemoStage (AR|Preview|XR), PartSpecNode renderer, camera matrices for
                             overlays, OnboardingOverlay, SpatialOrFlat/XR helpers, permission
                             request, suite theme
  :wobblestack-engine  JVM   tower rules, stability, AI, protocol (kotlinx-serialization),
                             session state machine, GameTransport + InMemoryTransportPair,
                             KtorWebSocketTransport (ktor-client-core + websockets; engine injected)
  :relay-server        JVM   Ktor server (CIO + websockets), room codes, pairing, forwarding;
                             `application` plugin -> ./gradlew :relay-server:run
  :roomcraft-logic     JVM   catalog recipes, scene reducer, undo/redo, snapping, overlap, layouts
  :spotlight-logic     JVM   products, pricing (cents), explode, hotspots, turntable, bag, compare
  :orbitdash-logic     JVM   simulator, ring buffer, stats, downsampling, alerts, arc layout
  :app-wobblestack     APK   (renamed from app-jenga, package com.example.wobblestack); uses
                             ktor-client-okhttp
  :app-designstudio    APK   Roomcraft (keep the module dir, change the label)
  :app-showcase        APK   Spotlight
  :app-spatialdash     APK   Orbit Dash
  :app-launcher        APK   XR Demo Hub (last)
```

- **Delete `app/`** and the stale docs (`PROJECT_COMPLETE.txt`, `QUICK_SUMMARY.txt`,
  `GIT_SETUP_COMPLETE.md`, `PUSH_TO_GITHUB.md`, `OVERVIEW.md`, `GETTING_STARTED.md`,
  `DEVELOPMENT.md`, `setup.sh`). Replace them with one `README.md`. Nothing in `app/` compiles
  (section 7). The only thing worth lifting is the idea of a scene-state reducer.
- **Delete** `core-xr/.../SharedArSession.kt`, `PlacementController.kt` and
  `DemoViewModelBase.kt`, because SceneView owns the session. `PlacedObject` moves to
  `:roomcraft-logic` as an immutable data class with `specId` and a `Vec3` (no `FloatArray`).
- **Yes to JVM logic modules**, one per app. Each runs `./gradlew :x:test` in seconds without AGP,
  and gives every coding unit its own module.
- **Dependency rules:** app -> core-xr, own logic, core-logic. Logic modules -> core-logic only.
  No logic module may import `android.*`, `androidx.*` or `com.google.ar.*`; a grep check enforces
  it (section 6).

## 5. Networking (Wobblestack online, "Beta")

**Recommend: WebSocket via Ktor 3.6.3 plus the `:relay-server` JVM module.** It gives real remote
play, it is self-hostable as one process, and it is testable end to end here: Ktor's
`testApplication {}` gives a real WebSocket client against the in-JVM server. **Nearby
Connections** (`play-services-nearby` 19.5.1, V) is local-only, needs Play Services and two
devices, and cannot be tested here. It stays a stub `GameTransport` slot, as the product plan says.

Design (protocol per product plan section 1.6):
- `GameTransport { val incoming: Flow<NetMessage>; suspend fun send(NetMessage); suspend fun close() }`
  lives in `:wobblestack-engine`. Implementations: `InMemoryTransportPair` (tests), then
  `KtorWebSocketTransport(client: HttpClient, url)`. The client engine is injected: OkHttp on
  Android, CIO in JVM tests.
- Relay: `webSocket("/v1")`. It parses only `hello`, `create_room` and `join_room`, keeps
  `ConcurrentHashMap<code, Room(a, b)>`, forwards every other text frame byte-for-byte, sends
  `peer_left` on close, and evicts idle rooms. Codes are 5 characters from `ABCDEFGHJKMNPQRSTUVWXYZ23456789`.
- The session state machine takes an injected `TimeSource`, so the 30 s forfeit and the 10 s ping
  are fake-clock tested.
- Android: `INTERNET` permission. The relay URL is a setting with default `ws://10.0.2.2:8080/v1`.
  Debug builds need cleartext `ws://`, so add a debug-only `network_security_config` that allows
  cleartext.
- E2E test in `:relay-server` tests: two `KtorWebSocketTransport`s over the test host play a
  scripted game; plus `ROOM_FULL`, `NO_ROOM` and `peer_left` cases.

## 6. Build verification checklist

Repo `gradle.properties`:
```
org.gradle.jvmargs=-Xms64m -Xmx4g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:CICompilerCount=1 -Dfile.encoding=UTF-8
org.gradle.workers.max=1
org.gradle.vfs.watch=false
org.gradle.internal.instrumentation.agent=false
kotlin.compiler.execution.strategy=in-process
android.useAndroidX=true
kotlin.code.style=official
```
`local.properties` (gitignored): `sdk.dir=/opt/android-sdk`.

Why these flags: Gradle only builds in-process (no forked daemon, so about half the threads) when
the client JVM's args match `org.gradle.jvmargs` exactly. That includes the `-Xms64m` that
`gradlew` adds and the wrapper's lack of the instrumentation agent. If they don't match you see
"a single-use Daemon process will be forked" and then a thread-limit failure.

`scripts/verify.sh` (unit 0 creates it; every agent uses it):
```bash
#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=/opt/java-21
export GRADLE_OPTS="-Xms64m -Xmx4g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:CICompilerCount=1 -Dfile.encoding=UTF-8"
exec flock /tmp/xr-gradle.lock ./gradlew --no-daemon --console=plain "${@:-build}"
```

Checklist, in order:
1. `scripts/verify.sh help`: settings and catalog resolve, all modules listed.
2. `scripts/verify.sh :core-logic:test :wobblestack-engine:test :relay-server:test :roomcraft-logic:test :spotlight-logic:test :orbitdash-logic:test`
3. `scripts/verify.sh assembleDebug`: produces 5 APKs (`app-*/build/outputs/apk/debug/*.apk`).
4. `scripts/verify.sh testDebugUnitTest`: Android-module unit tests (ViewModels with fake engines).
5. `scripts/verify.sh :app-wobblestack:lintDebug` (optional; slow).
6. Static checks (in `verify.sh check-static` or CI):
   - `! grep -rniE 'jenga' --include=*.kt --include=*.xml app-* core-* *-logic *-engine` (resource strings, labels)
   - `! grep -rnE '\.glb|modelPath|models/' --include=*.kt .`
   - `! grep -rnE '^import (android|androidx|com\.google\.ar)\.' core-logic *-logic wobblestack-engine relay-server`
   - `! grep -rn 'com.google.ar.sceneform' .`
7. Relay smoke run: `scripts/verify.sh :relay-server:run` in the background, then check that
   `curl -i -N -H 'Connection: Upgrade' -H 'Upgrade: websocket' -H 'Sec-WebSocket-Version: 13' -H 'Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==' localhost:8080/v1`
   returns `101`. Then stop it.

Report results as "compiles, unit-tested on JVM; not run on a device".

## 7. Known-wrong APIs in the draft (checked against the real ARCore 1.58.0 and SceneView 4.82.1 classes with `javap`)

| Where | Draft code | Reality / replacement |
|---|---|---|
| all build files | AGP 8.2.0, Kotlin 1.9.20, `kotlinOptions{}`, `composeOptions{kotlinCompilerExtensionVersion}`, Compose BOM 2023.10.01, ARCore 1.38.0, Filament 1.47.0 | The catalog in section 1. Compose compiler comes from `kotlin.plugin.compose`. No `kotlin.android` plugin (AGP 9 built-in Kotlin) |
| `settings.gradle.kts` | includes only `:app` | the list in section 4 |
| `app/build.gradle.kts` | Hilt 2.48 + `kotlin-kapt`, `viewBinding` | removed with `app/` |
| core-xr, jenga, showcase, designstudio, app | `PlaneFinderConfig`, `InstantPlacementConfig.Builder` | **Do not exist.** `config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL`, `config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP`, inside SceneView's `sessionConfiguration` |
| same | `Config()` | No no-arg constructor; only `Config(Session)`. Let SceneView create it |
| same | `Session(context, config)` | Constructors are `Session(Context)` and `Session(Context, Set<Session.Feature>)`, then `configure(config)`. SceneView owns this |
| `SharedArSession` | `frame.updatePlaneDetection()` | `frame.getUpdatedTrackables(Plane::class.java)` / `session.getAllTrackables(...)` |
| `SharedArSession` | `session.hitTest(x, y)` | `Frame.hitTest(x, y)` (Session has none). In SceneView, `frame.hitTest(...)` inside `onSessionUpdated` or the gesture listener |
| `SharedArSession`, `ObjectPlacementManager` | `frame.createAnchor(pose, session)`, `arSessionManager.createAnchor(...)` | `hitResult.createAnchor()` or `session.createAnchor(pose)` |
| `ARSessionManager` | `UpdateEvent`, `UnavailableReasonException`, `Depth.Mode.RAW`, `requiredUpdates`, `session.resume(config)` | None exist. Use `Config.DepthMode.*`, the specific `Unavailable*Exception`s, and `resume()` |
| `ARSessionManager` | `hit.isPoseInSemanticPoll`, `session.camera`, `camera.image.textureName`, `camera.imageWidth`, `pose.tx` (property), `pose.forward/up` | None exist. Use `frame.camera`, `camera.getViewMatrix(m,0)`, `camera.getProjectionMatrix(m,0,near,far)`, `pose.tx()`, `pose.zAxis`/`getTransformedAxis` |
| `DesignStudioScreen` | `com.google.ar.sceneform.{ArSceneView,AnchorNode,ModelRenderable}`, `view.session = ...` | Sceneform is archived and not a dependency. Use SceneView `ARScene` + `AnchorNode` + primitive nodes |
| `DesignStudioViewModel` | `pose.getRotationQuaternion(DoubleArray)` | Signature is `getRotationQuaternion(FloatArray, Int)` or `getRotationQuaternion(): FloatArray`. Better: keep yaw maths in `:core-logic` on its own `Quat` |
| `ShowcaseScreen` | `Pose()` | No no-arg constructor. `Pose.IDENTITY`, or `Pose(floatArrayOf(t), floatArrayOf(q))` |
| showcase, jenga, designstudio | ARCore `Session` created in an `AndroidView` factory, never paused or closed, camera permission never requested | SceneView lifecycle plus its `ARPermissionHandler`/camera-permission overlay |
| `GameTransport.kt` | `Channel.UNLIMITED` with `Channel` not imported; loopback echoes own moves | Compile error. Replace with `InMemoryTransportPair` (two linked channels) |
| `JengaViewModel` | `setDifficulty -> setDifficultyInternal <-> restartWithDifficulty` | Infinite recursion. The AI is immutable per `(config, seed)`; also use `viewModelScope`, not a hand-made `Dispatchers.Main` scope |
| `JengaGame` | pull ends the turn; `data class Block(var ...)`; `placeOnTop` checks `topLevel + 1` occupancy (always empty) | Rewrite to the product rules (immutable state, turn = pull + place) |
| `SpatialDashboardScreen` | `MetricCard(..., snapshot.cpu / 100f)` and `(temperatureC - 30) / 60f` | Double passed where Float is expected: compile error. Use `.toFloat()`, and move the maths to `:orbitdash-logic` |
| `TelemetryRepository` | `Math.random()`, `System.currentTimeMillis()` | seeded simulator plus `TimeSource` |
| `app/` | `@Inject constructor(context: Context)` without `@ApplicationContext`; missing `ui.theme.XRDesignStudioTheme`, `ARViewport`, `PlacementIndicator`; manifest references `@mipmap`, `@string` and `@xml` resources that don't exist | Delete the module |
| all manifests | `camera.ar required="true"`, `com.google.ar.core=required` | `required="false"` / `optional`, so Preview mode installs everywhere. Orbit Dash and the launcher need no AR feature |
| `PlacedObject` | `data class` with `FloatArray` (broken equals), `modelPath` | `Vec3` value type, `specId` |

## 8. Work breakdown (parallel units, disjoint files)

**Unit 0: foundation (must land first, one agent, about half a day).** Owns: `gradlew*`,
`gradle/wrapper/*`, `gradle/libs.versions.toml`, `settings.gradle.kts`, root `build.gradle.kts`,
`gradle.properties`, `.gitignore` (add `local.properties`, `/.kotlin`), `scripts/verify.sh`,
`README.md` skeleton, deletion of `app/` and the stale docs, the `app-jenga` -> `app-wobblestack`
rename (dir + package + label "Wobblestack"), every module's `build.gradle.kts` and
`AndroidManifest.xml` (including empty skeletons for the new JVM modules and `app-launcher`),
`res/values/strings.xml`, `res/values/themes.xml` and adaptive-icon XML for each app, and:
- `:core-logic`: public API **signatures with minimal bodies**: `Vec3`, `Quat`, `Pose3`, `Ray`,
  `PartSpec`/`Primitive`/`PartColor`, `TimeSource`/`FakeTimeSource`, `SeededHash.unit(seed, i)`,
  `OnboardingState` + `reduce(state, event)`, `projectToScreen(view, proj, w, h, p)`,
  `pickParts(ray, parts)`. Contract tests for the reducer and maths.
- `:core-xr`: `DemoStage(mode, parts: List<PlacedPart>, onTapWorld, onPick, overlay)`,
  `PartSpecNode`, `rememberDemoMode()`, `SpatialOrFlat {}`, `SuiteTheme`.
- Every app: a `MainActivity` that renders `DemoStage` in Preview with one cube, so
  `assembleDebug` is green for all five APKs.
Exit criteria: section 6 steps 1-4 pass; the API is frozen, and later changes go through a
small PR to unit 0's files.

After unit 0, these run in parallel. Each owns only the directories listed:

| Unit | Owns | Depends on | Exit check |
|---|---|---|---|
| 1 Tower engine | `wobblestack-engine/src/**/{rules,ai,stability}/` | core-logic | product plan 1.8 rules, AI and balance tests green |
| 2 Protocol + session | `wobblestack-engine/src/**/{protocol,session,transport}/` | core-logic; uses unit 1's `TowerGame` interface (frozen in unit 0 as an interface plus a stub) | round-trip, lockstep, sync and forfeit tests |
| 3 Relay + WS transport | `relay-server/**`, `wobblestack-engine/src/**/net/` | unit 2 protocol types | relay tests + E2E over test host; `:relay-server:run` smoke |
| 4 Wobblestack app | `app-wobblestack/**` | units 1-3 APIs (code against interfaces; fakes until they land) | `:app-wobblestack:assembleDebug`, ViewModel tests |
| 5 Roomcraft | `roomcraft-logic/**`, `app-designstudio/**` | core-logic, core-xr | product plan 2.3 tests, assemble |
| 6 Spotlight | `spotlight-logic/**`, `app-showcase/**` | same | 3.3 tests, assemble |
| 7 Orbit Dash | `orbitdash-logic/**`, `app-spatialdash/**` | same + xr-compose | 4.3 tests, assemble |
| 8 XR + GLB | `core-logic/src/**/glb/`, `core-xr/src/**/xr/` | unit 0 | GLB writer tests (valid header/chunks, accessor bounds, glTF JSON parses); `SpatialGltfModel` path compiles |
| 9 Launcher + docs | `app-launcher/**`, `README.md` body | all (last) | registry tests, assemble, README states what's unverified |

Rules for parallel agents: never edit another unit's directories or the unit-0 files; run Gradle
only through `scripts/verify.sh` (the pid cap allows one build at a time); before handing back,
run your module's tests plus `assembleDebug` for your app. Final integration (one agent): the full
section 6 checklist.

## 9. Probe results (`/tmp/xrprobe`)

PROBE_RESULTS_PLACEHOLDER
