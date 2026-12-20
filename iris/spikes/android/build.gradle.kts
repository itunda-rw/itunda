plugins {
    // Match Iris production's Android Gradle Plugin and Kotlin toolchain.
    // This makes the spike a real dependency-compatibility gate before production integration.
    id("com.android.library") version "8.12.0" apply false
    id("org.jetbrains.kotlin.android") version "2.1.20" apply false
}
