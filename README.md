# AR Demos — Android XR & ARCore showcase

Four MVP demo apps plus a launcher. They show off **Android XR** (XREAL Aura and other headsets),
**ARCore** phone AR, and spatial UI. Everything 3D is generated in code from primitive recipes,
with **no asset files**.

| App | What it is | Shows off |
|---|---|---|
| **Wobblestack** | An original tabletop block-tower game. Pull a block, stack it on top, don't be the one who topples it. Play the computer at three levels, pass-and-play with 2–4 players, or play online (Beta) through a self-hosted relay. | Tabletop AR, ray picking, deterministic lockstep networking |
| **Roomcraft** | Furnish your real room with true-scale procedural furniture. Move, rotate, scale, recolour, measure, and undo or redo up to 30 steps. Save layouts, or load starter layouts. | Plane placement, gestures, true-scale rendering |
| **Spotlight** | A product showcase. Put headphones, a watch, a speaker or a drone on your table. Spin it, recolour it, explode it into labelled parts, compare two products, and add them to a mock bag. | Product visualisation, pinned hotspots, configurator |
| **Orbit Dash** | A mission-control wall of live data panels for a simulated smart building, with three scripted scenarios. | Jetpack XR spatial panels, curved layouts, live data |
| **XR Demo Hub** | A launcher that shows each demo and what your device supports. | — |

## Devices

Each app picks its presentation at runtime:

- **Android XR (XREAL Aura, headsets)**: real spatial panels via Compose for XR. 3D content is
  rendered as SceneCore glTF entities, generated on the device from the part recipes. You pinch
  and drag the glowing pad onto a real table or floor (ARCore for Jetpack XR plane anchoring),
  and pinch to select. Optical see-through glasses show black as transparent, so the XR theme
  uses light translucent panels and bright, emissive accents.
- **ARCore phones**: SceneView camera AR. You scan, tap a surface to anchor, then tap, drag, pinch
  and twist to interact.
- **Everything else** (emulators, non-ARCore phones): **Preview**, the same scene on a virtual
  stage with an orbit camera, so a demo never dead-ends. You can switch to Preview at any time.

`minSdk 26`, `targetSdk 36`. Release APKs are `arm64-v8a`.

## Install

Download the APKs from the [latest release](https://github.com/samuelmukoti/AR-demos/releases/latest)
and sideload them:

```bash
adb install -r Wobblestack-0.1.0.apk
adb install -r Roomcraft-0.1.0.apk
adb install -r Spotlight-0.1.0.apk
adb install -r OrbitDash-0.1.0.apk
adb install -r XR-Demo-Hub-0.1.0.apk
```

On XREAL Aura, enable developer mode on the compute puck, connect over USB, and use `adb install`
the same way.

## What has been verified (and what has not)

**Verified by this repo's build:** every module compiles, all five release APKs assemble and
are signed, and **306 JVM unit tests pass** across 11 modules. That covers game rules, the stability model, the AI, the protocol,
the relay end to end, layouts, pricing, the simulator, the glTF writer, picking and layout maths.

**Not verified:** anything that needs real hardware. That means tracking quality, touch feel,
rendering on device, headset/Aura panel layout and comfort, and device-to-device online play.
v0.1 is a first pass, so please file issues.

## Online play (Wobblestack, Beta)

Online play needs the relay, a tiny JVM WebSocket server that pairs two devices by a 5-letter
room code and forwards their moves:

```bash
scripts/verify.sh :relay-server:run              # listens on :8080
```

In the game, open **Play Online → Relay** and enter `ws://<your-computer-LAN-IP>:8080/v1`. Both
devices run the same deterministic engine and exchange only moves. A state hash on every move
detects and heals desyncs. See [`relay-server/README.md`](relay-server/README.md).

## Build

You need JDK 21 and an Android SDK with `platforms;android-37.1` and `build-tools;36.0.0`.
Point `local.properties` at the SDK (`sdk.dir=...`).

```bash
scripts/verify.sh test                      # JVM unit tests for all logic modules
scripts/verify.sh assembleDebug             # debug APKs for all apps
scripts/verify.sh assembleRelease           # release APKs (see signing below)
```

`scripts/verify.sh` runs Gradle without a daemon, one build at a time. It is tuned for small
containers. `./gradlew` works too on a normal machine.

**Release signing:** create `keystore.properties` (it's gitignored) with `storeFile`,
`storePassword`, `keyAlias` and `keyPassword`, or set `ARDEMOS_KEYSTORE_PROPERTIES` to its path.
Without it, release builds are signed with the debug key.

## Architecture

```
core-logic          pure Kotlin: vectors/quaternions/poses, PartSpec recipes, ray picking,
                    onboarding state machine, procedural meshes + glTF 2.0 (GLB) writer
core-xr             Android: DemoStage (AR | Preview | XR), suite theme + UI kit, spatial helpers
wobblestack-engine  rules, stability/collapse model, AI, protocol, lockstep online session, transports
relay-server        Ktor WebSocket relay (room codes, pairing, forwarding)
roomcraft-logic     catalog, scene reducer, undo/redo, snapping, overlap (SAT), measuring, layouts
spotlight-logic     products, pricing in cents, explode, hotspots, turntable, compare, bag
orbitdash-logic     deterministic simulator, history, stats, downsampling, alerts, arc layout
app-*               thin Compose UIs over the logic modules
```

All app logic lives in plain JVM modules with injected seeds and clocks, so it is unit-testable
without a device. The apps are thin adapters.

Tech: AGP 9.5 (built-in Kotlin), Kotlin 2.5, Compose BOM 2026.12, SceneView 4.82 / ARCore 1.58,
Jetpack XR (Compose for XR 1.0.0-rc02, SceneCore 1.0.1, ARCore for Jetpack XR 1.0.0), and Ktor 3.6.

## License

MIT. See [LICENSE](LICENSE). Wobblestack is an original game. It is not affiliated with any
existing block-stacking game or brand.
