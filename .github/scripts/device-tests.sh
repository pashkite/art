#!/usr/bin/env bash
# Runs the on-device (instrumented) tests on the booted emulator and prints their measurements.
# Usage: bash .github/scripts/device-tests.sh
set -u
adb logcat -c || true
./gradlew :core:drawing:connectedDebugAndroidTest --no-daemon --stacktrace
status=$?
adb logcat -d -s ArtiumDeviceTest:I > device-tests-log.txt || true
echo "===== Artium device test measurements ====="
cat device-tests-log.txt
adb shell getprop ro.product.model || true
adb shell cat /proc/meminfo | head -3 || true
exit $status
