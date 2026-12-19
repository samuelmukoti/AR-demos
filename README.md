# XR Design Studio - Android XR AR Mode

An augmented reality design studio that lets users place and manipulate 3D design elements in their real space.

## Features

- **AR Mode**: Place 3D objects in real-world environment
- **Gesture Controls**: Manipulate objects with hand gestures
- **Spatial UI**: Floating design tools and panels
- **Object Library**: Pre-built 3D design elements
- **Save/Load**: Persist designs for later review

## Tech Stack

- **Platform**: Android XR / Jetpack XR
- **Language**: Kotlin
- **3D Engine**: Filament / Sceneform
- **AR Framework**: ARCore + XR SDK
- **Build**: Gradle

## Getting Started

### Prerequisites

- Android Studio Hedgehog or newer
- Android SDK 34+
- Android XR SDK
- Physical Android XR device (Quest, Pico, or ARCore-compatible phone)

### Setup

1. Clone the repository
```bash
git clone <repo-url>
cd xr-design-studio
```

2. Open in Android Studio
3. Sync Gradle files
4. Run on your XR device

### Project Structure

```
xr-design-studio/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/example/xrdesignstudio/
│   │   │   │   ├── MainActivity.kt
│   │   │   │   ├── ar/
│   │   │   │   │   ├── ARSession.kt
│   │   │   │   │   ├── ObjectPlacement.kt
│   │   │   │   │   └── HandTracking.kt
│   │   │   │   ├── ui/
│   │   │   │   │   ├── SpatialUI.kt
│   │   │   │   │   └── ObjectLibrary.kt
│   │   │   │   └── models/
│   │   │   │       ├── DesignElement.kt
│   │   │   │       └── SceneState.kt
│   │   │   ├── res/
│   │   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── build.gradle.kts
├── settings.gradle.kts
└── gradle.properties
```

## Architecture

### Core Components

1. **ARSession**: Manages ARCore session and frame lifecycle
2. **ObjectPlacement**: Handles surface detection and object placement
3. **HandTracking**: Processes hand input for manipulation
4. **SpatialUI**: Renders floating panels and controls
5. **DesignElement**: Data model for placed objects

### Design Patterns

- MVVM architecture
- Coroutine-based async operations
- StateFlow for reactive UI
- Dependency injection with Hilt

## Demo Features

The app includes several demo scenes:
- **Furniture Layout**: Place furniture in your room
- **Product Showcase**: Display 3D products from multiple angles
- **Spatial Art**: Create 3D art installations
- **Design Review**: Collaborate on 3D designs

## Building

```bash
./gradlew assembleDebug
```

## Running

```bash
./gradlew installDebug
adb shell am start -n com.example.xrdesignstudio/.MainActivity
```

## Resources

- [Android XR Documentation](https://developer.android.com/xr)
- [ARCore Documentation](https://developers.google.com/ar)
- [Jetpack XR Samples](https://github.com/android/xr-samples)

## License

MIT License - see LICENSE file for details