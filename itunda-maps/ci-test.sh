#!/bin/sh
# Emulator test run for CI. On a failure, prints the app's own log.
adb logcat -G 16M
if ./gradlew :app:connectedDebugAndroidTest -PmapsAbi=x86_64 --no-daemon; then
    # The map engine only logs what it could not draw.
    adb logcat -d | grep -E " [WE] Mbgl" | head -40
    exit 0
fi
adb logcat -d | grep -E -A30 "FATAL EXCEPTION|Fatal signal|TestRunner: failed" | head -120
exit 1
