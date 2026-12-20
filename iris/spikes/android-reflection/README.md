# Android Kotlin 2.1.20 reflection compatibility probe

This is a disposable integration experiment for the production Android toolchain.

- Kotlin Gradle Plugin: 2.1.20 (matches `android/build.gradle.kts`).
- Android Gradle Plugin: 8.12.0 (matches production).
- LiteRT-LM: pinned 0.21.0, declared as `runtimeOnly`.
- Application code uses only `Class.forName`; no LiteRT-LM Kotlin type appears on the compile classpath.
- Release shrinker rules preserve reflected LiteRT-LM classes and JNI members.

Run:

```sh
cd iris/spikes/android-reflection
gradle --no-daemon :app:assembleDebug
gradle --no-daemon :app:assembleRelease
```

A successful build proves only that the runtime dependency can be packaged without exposing its Kotlin metadata to the 2.1.20 compiler. It does not prove reflective API calls, native library loading, model inference, ABI support, or device behavior. Those require a subsequent physical-device smoke test.

Do not copy this approach into production until both debug and release builds pass and an actual device loads a verified local model, streams a response, cancels generation, unloads, and repeats offline.
