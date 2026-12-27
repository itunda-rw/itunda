#!/bin/sh
# Emulator test run for CI. Runs every test once, then opens the app fresh several more times to
# catch start-up crashes that only happen now and then. On a failure, prints the app's own log.
adb logcat -G 16M
# Everything the emulator says, written as it happens, so nothing is lost if something clears the log.
adb logcat -v threadtime > full-logcat.txt 2>&1 &
dump() {
    adb logcat -d > logcat.txt
    pid=$(grep 'TestRunner: run started' logcat.txt | tail -1 | awk '{print $3}')
    echo "---- test process $pid"
    awk -v p="$pid" '$3 == p' logcat.txt | grep -v ' V ' | tail -90
    echo "---- system"
    grep -E "Process rw.itunda.jason|lowmemorykiller|lmkd|Fatal signal|beginning of crash|DEBUG +:" logcat.txt | tail -60
    echo "---- crash buffer"
    adb logcat -b crash -d | tail -60
    echo "---- what Gradle kept"
    grep -rhE -A25 "FATAL EXCEPTION|<failure|Fatal signal" app/build/outputs/androidTest-results | head -80
    echo "---- the screen test on its own"
    ./gradlew :app:installDebug :app:installDebugAndroidTest -PjasonAbi=x86_64 --no-daemon -q
    adb logcat -c
    adb shell am instrument -w -e class 'rw.itunda.jason.ManagerTest#screenShowsWhatJasonSays' \
        rw.itunda.jason.test/androidx.test.runner.AndroidJUnitRunner
    adb logcat -d | grep -E -A25 "FATAL EXCEPTION|Fatal signal|has died" | head -80
    exit 1
}
./gradlew :app:connectedDebugAndroidTest -PjasonAbi=x86_64 --no-daemon || dump
./gradlew :app:installDebug :app:installDebugAndroidTest -PjasonAbi=x86_64 --no-daemon || dump
for i in 1 2 3 4 5 6; do
    adb shell pm clear rw.itunda.jason > /dev/null
    adb logcat -c
    out=$(adb shell am instrument -w -e class 'rw.itunda.jason.ManagerTest#screenShowsWhatJasonSays' \
        rw.itunda.jason.test/androidx.test.runner.AndroidJUnitRunner)
    echo "fresh start $i: $out"
    echo "$out" | grep -q '^OK (' || dump
done
