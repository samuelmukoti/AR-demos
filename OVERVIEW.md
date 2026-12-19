# 🎨 XR Design Studio - Android XR AR Mode

## Overview

An augmented reality design studio that lets users place and manipulate 3D design elements in their real space. Built with Android XR, ARCore, and Jetpack Compose.

## ✨ Features

- **AR Object Placement**: Place 3D models in real-world environment
- **Spatial UI**: Floating panels and controls in AR space
- **Hand Tracking**: Gesture-based interaction (when supported)
- **Object Library**: Pre-built 3D design elements
- **Real-time Tracking**: Plane detection and tracking status

## 🚀 Quick Start

```bash
# 1. Run setup script
./setup.sh

# 2. Open in Android Studio
# File → Open → Select xr-design-studio

# 3. Connect XR device and run
./gradlew installDebug
```

## 📱 Demo Scenes

The app includes several demo scenes:

1. **Furniture Layout** - Place chairs, tables, lamps
2. **Product Showcase** - Display 3D products
3. **Spatial Art** - Create 3D installations
4. **Design Review** - Collaborate on designs

## 🏗️ Architecture

```
XR Design Studio
├── AR Layer (ARCore)
│   ├── Session Management
│   ├── Plane Detection
│   ├── Hit Testing
│   └── Anchor Management
├── 3D Rendering (Filament)
│   ├── Model Loading
│   ├── Material System
│   └── Lighting
├── Interaction Layer
│   ├── Hand Tracking
│   ├── Gesture Recognition
│   └── Object Manipulation
└── UI Layer (Jetpack Compose)
    ├── Spatial Toolbar
    ├── Object Library
    └── Status Overlay
```

## 🎯 Key Components

### AR Session Manager
- Manages ARCore session lifecycle
- Handles frame updates
- Provides camera and pose data

### Object Placement Manager
- Hit testing for placement
- Anchor creation
- Placement validation

### Hand Tracking Manager
- Hand pose tracking
- Gesture recognition
- Spatial interaction

### Scene State
- Design element management
- Selection state
- Tracking status

## 📦 Adding 3D Models

1. Get models from:
   - [Sketchfab](https://sketchfab.com) (free & paid)
   - [Poly Pizza](https://poly.pizza) (free)
   - [TurboSquid](https://www.turbosquid.com) (paid)

2. Add to `app/src/main/assets/models/`
3. Update `ObjectLibraryPanel.kt`

## 🎨 Screenshots

*Coming soon - Run the app to see it in action!*

## 🔧 Tech Stack

- **Platform**: Android XR / ARCore
- **Language**: Kotlin
- **UI**: Jetpack Compose
- **3D Engine**: Filament
- **DI**: Hilt
- **Build**: Gradle (Kotlin DSL)

## 📚 Development Guide

See [DEVELOPMENT.md](DEVELOPMENT.md) for:
- Detailed setup instructions
- Architecture details
- Testing guide
- Troubleshooting

## 🎯 Roadmap

### Phase 1: MVP ✅
- [x] Basic AR session
- [x] Object placement
- [x] Simple UI

### Phase 2: Enhancement
- [ ] Hand tracking integration
- [ ] Gesture recognition
- [ ] Object manipulation
- [ ] Save/load scenes

### Phase 3: Advanced
- [ ] Multi-user collaboration
- [ ] Spatial audio
- [ ] Advanced lighting
- [ ] Material editing

## 🤝 Contributing

Contributions welcome! Please read the contributing guidelines.

## 📄 License

MIT License - see LICENSE file for details

## 🙏 Acknowledgments

- Android XR Team
- ARCore Team
- Filament Team
- Open source community

---

**Built with ❤️ for showcasing Android XR capabilities**