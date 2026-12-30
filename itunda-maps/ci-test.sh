#!/bin/sh
# Emulator test run for CI. On a failure, prints the app's own log.
adb logcat -G 16M
./gradlew :app:connectedDebugAndroidTest -PmapsAbi=x86_64 --no-daemon && exit 0
adb logcat -d | grep -E -A30 "FATAL EXCEPTION|Fatal signal|TestRunner: failed" | head -120
exit 1
