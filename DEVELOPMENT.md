# XR Design Studio - Development Guide

## Quick Start

1. **Run the setup script:**
   ```bash
   cd xr-design-studio
   ./setup.sh
   ```

2. **Open in Android Studio:**
   - File → Open → Select `xr-design-studio` folder
   - Wait for Gradle sync to complete

3. **Connect your device:**
   - Enable USB debugging on your Android XR device
   - Connect via USB or WiFi ADB

4. **Run the app:**
   - Click Run ▶ in Android Studio
   - Or use: `./gradlew installDebug`

## Project Structure

```
xr-design-studio/
├── app/
│   ├── src/main/
│   │   ├── java/com/example/xrdesignstudio/
│   │   │   ├── MainActivity.kt          # Main entry point
│   │   │   ├── XRDesignStudioApp.kt     # Application class
│   │   │   ├── ar/                       # AR functionality
│   │   │   │   ├── ARSessionManager.kt
│   │   │   │   ├── ObjectPlacementManager.kt
│   │   │   │   └── HandTrackingManager.kt
│   │   │   ├── models/                   # Data models
│   │   │   │   └── SceneState.kt
│   │   │   ├── ui/                       # UI components
│   │   │   │   ├── XRDesignStudioScreen.kt
│   │   │   │   ├── components/
│   │   │   │   └── theme/
│   │   │   ├── viewmodel/                # ViewModels
│   │   │   └── utils/
│   │   ├── res/                          # Resources
│   │   └── AndroidManifest.xml
│   └── build.gradle.kts
├── build.gradle.kts
├── settings.gradle.kts
├── setup.sh                              # Setup script
└── README.md
```

## Architecture

### MVVM Pattern
- **Model**: `SceneState`, `DesignElement`, `Plane`
- **View**: Compose UI components
- **ViewModel**: `XRDesignStudioViewModel`

### Key Managers

1. **ARSessionManager**
   - Manages ARCore session lifecycle
   - Handles frame updates
   - Provides camera and pose data

2. **ObjectPlacementManager**
   - Handles hit testing
   - Manages object placement
   - Creates anchors in AR space

3. **HandTrackingManager**
   - Processes hand tracking data
   - Recognizes gestures
   - Enables spatial interaction

## Adding 3D Models

1. **Get 3D Models:**
   - Free: [Sketchfab](https://sketchfab.com), [Poly Pizza](https://poly.pizza)
   - Paid: [TurboSquid](https://www.turbosquid.com)
   - Format: `.glb` or `.gltf` (recommended)

2. **Add to Project:**
   ```
   app/src/main/assets/models/
   ├── chair.glb
   ├── table.glb
   ├── lamp.glb
   └── plant.glb
   ```

3. **Update Object Library:**
   Edit `ObjectLibraryPanel.kt` to add new objects

## Testing

### On Physical Device
1. Enable Developer Options
2. Enable USB Debugging
3. Connect device
4. Run app

### On Emulator
1. Create Android XR Emulator in Android Studio
2. Select device with ARCore support
3. Run app

## Debugging

### Common Issues

**AR not working:**
- Check ARCore is installed on device
- Verify camera permissions
- Check device ARCore compatibility

**Performance issues:**
- Reduce model complexity
- Use LOD (Level of Detail)
- Limit number of simultaneous objects

**Hand tracking not working:**
- Check device supports hand tracking
- Verify BODY_TRACKING permission
- Enable in AR session config

## Next Steps

### Phase 1: MVP ✅
- [x] Basic AR session
- [x] Object placement
- [x] Simple UI

### Phase 2: Enhancement
- [ ] Hand tracking integration
- [ ] Gesture recognition
- [ ] Object manipulation (rotate, scale)
- [ ] Save/load scenes

### Phase 3: Advanced
- [ ] Multi-user collaboration
- [ ] Spatial audio
- [ ] Advanced lighting
- [ ] Material editing

## Resources

- [Android XR Documentation](https://developer.android.com/xr)
- [ARCore Samples](https://github.com/google-ar/arcore-android-sdk)
- [Filament 3D Engine](https://github.com/google/filament)
- [Jetpack Compose for XR](https://developer.android.com/jetpack/compose)

## Contributing

1. Fork the repository
2. Create feature branch
3. Commit changes
4. Push to branch
5. Create Pull Request

## License

MIT License - see LICENSE file