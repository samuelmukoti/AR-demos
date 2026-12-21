#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=/opt/java-21
export ANDROID_HOME=/workspaces/fine-flint/android-sdk
unset ANDROID_SDK_ROOT
export GRADLE_OPTS="-Xms64m -Xmx4g -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:CICompilerCount=1 -Dfile.encoding=UTF-8"
exec flock /tmp/xr-gradle.lock ./gradlew --no-daemon --console=plain "${@:-build}"
