#!/bin/sh
# Emulator test run for CI. On failure, prints what the app's process logged before it died.
adb logcat -G 16M
./gradlew :app:connectedDebugAndroidTest -PjasonAbi=x86_64 --no-daemon && exit 0
adb logcat -d > logcat.txt
pid=$(grep 'TestRunner: run started' logcat.txt | tail -1 | awk '{print $3}')
echo "---- test process $pid"
awk -v p="$pid" '$3 == p' logcat.txt | grep -v ' V ' | tail -90
echo "---- system"
grep -E "Process rw.itunda.jason|lowmemorykiller|lmkd|Fatal signal|beginning of crash|DEBUG +:" logcat.txt | tail -60
exit 1
