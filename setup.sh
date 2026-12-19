#!/bin/bash

# XR Design Studio - Setup Script
# This script helps you set up the Android XR development environment

set -e

echo "🚀 XR Design Studio - Setup Script"
echo "=================================="
echo ""

# Check if Android SDK is installed
if [ -z "$ANDROID_HOME" ]; then
    echo "❌ ANDROID_HOME is not set"
    echo "Please set ANDROID_HOME to your Android SDK path"
    exit 1
fi

echo "✅ Android SDK found at: $ANDROID_HOME"

# Check for required SDK components
echo ""
echo "📦 Checking SDK components..."

SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"

if [ ! -f "$SDKMANAGER" ]; then
    echo "❌ sdkmanager not found"
    exit 1
fi

# Install required components
echo "Installing required components..."
$SDKMANAGER --install "platforms;android-34" || true
$SDKMANAGER --install "build-tools;34.0.0" || true
$SDKMANAGER --install "platform-tools" || true

echo "✅ SDK components installed"

# Check for ARCore support
echo ""
echo "🔍 Checking ARCore support..."

ARCORE_STATUS=$($SDKMANAGER --list | grep "ARCore" || echo "not_found")

if [[ "$ARCORE_STATUS" == *"not_found"* ]]; then
    echo "⚠️  ARCore SDK not found in SDK manager"
    echo "You may need to install it separately"
else
    echo "✅ ARCore SDK available"
fi

# Create local.properties
echo ""
echo "📝 Creating local.properties..."

cat > local.properties << EOF
sdk.dir=$ANDROID_HOME
EOF

echo "✅ local.properties created"

# Download Gradle wrapper
echo ""
echo "📥 Setting up Gradle wrapper..."

if [ ! -f "gradlew" ]; then
    gradle wrapper --gradle-version 8.4
    echo "✅ Gradle wrapper created"
else
    echo "✅ Gradle wrapper already exists"
fi

# Make gradlew executable
chmod +x gradlew

echo ""
echo "✅ Setup complete!"
echo ""
echo "Next steps:"
echo "1. Open the project in Android Studio"
echo "2. Sync Gradle files"
echo "3. Connect your Android XR device or emulator"
echo "4. Run the app"
echo ""
echo "For AR testing, you'll need:"
echo "- A physical Android device with ARCore support"
echo "- OR an Android XR emulator (Quest, Pico, etc.)"
echo ""
echo "Happy coding! 🎨✨"