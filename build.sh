#!/usr/bin/env bash
# Builds the release APK. Needs JDK 17+ and the Android SDK:
# set JAVA_HOME and ANDROID_HOME (or put sdk.dir into local.properties).
set -e
cd "$(dirname "$0")"

export ANDROID_SDK_ROOT="${ANDROID_HOME:-$ANDROID_SDK_ROOT}"

./gradlew :app:assembleRelease --no-daemon --console=plain
ls -l app/build/outputs/apk/release/
