# AR Demos — Android XR & ARCore showcase

A suite of four AR/XR demo applications showcasing procedural 3D content, spatial UI, and multi-platform AR experiences.

## Apps

1. **Wobblestack** (`app-wobblestack`) — Pull a block, stack it on top, do not be the one who topples the tower. AR tabletop game with AI and remote play.

2. **Roomcraft** (`app-designstudio`) — Furnish your real room with true-scale furniture and save the layout. Plane placement, manipulation, measuring.

3. **Spotlight** (`app-showcase`) — Put a product on your table, spin it, recolour it, explode it into parts. Product visualisation with hotspots.

4. **Orbit Dash** (`app-spatialdash`) — A mission-control wall of live data panels floating around you. Android XR spatial panels.

5. **XR Demo Hub** (`app-launcher`) — Launcher for the XR demo suite.

## Built for

- **XREAL Aura** / Android XR headsets (optical see-through, spatial UI)
- **ARCore phones** (camera-based AR with plane detection)
- **Preview mode** fallback (orbit camera on virtual ground) for unsupported devices

## Build

All builds must go through `scripts/verify.sh` (enforces single-build-at-a-time and JDK 21):

```bash
# Test core-logic
./scripts/verify.sh :core-logic:test

# Build all APKs
./scripts/verify.sh assembleDebug

# Build specific module
./scripts/verify.sh :app-designstudio:assembleDebug
```

Output APKs: `app-*/build/outputs/apk/debug/*.apk`

## Tech stack

- **Android SDK**: compileSdk 37.1, targetSdk 36, minSdk 26
- **Gradle**: 9.8.1 with AGP 9.5.3 (built-in Kotlin)
- **Kotlin**: 2.5.0
- **AR**: ARCore 1.58.0, SceneView 4.82.1
- **XR**: Jetpack XR (androidx.xr.compose 1.0.0-rc02, scenecore 1.0.1)
- **UI**: Compose Material 3, BOM 2026.12.00

## Modules

- `:core-logic` — Pure Kotlin: vector math, PartSpec, onboarding reducer, picking, GLB writer (stub)
- `:core-xr` — Android library: DemoStage (AR/Preview/XR), theme, permissions
- `:wobblestack-engine` — Game rules, AI, protocol, session state machine
- `:relay-server` — Ktor WebSocket relay for online play
- `:roomcraft-logic`, `:spotlight-logic`, `:orbitdash-logic` — Per-app logic
- `:app-*` — Android app modules

## Status

Unit 0 (foundation) complete. Core-logic tested. All five APKs assemble successfully.

Not yet implemented:
- Full DemoStage AR/Preview/XR rendering (currently stub)
- GLB writer (unit 8 will implement)
- App-specific logic and UI (units 1-7)
- XR spatial panels (unit 8)