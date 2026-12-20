plugins {
    // Keep the runtime spike isolated from the repository's Kotlin 2.1.20 toolchain.
    // LiteRT-LM 0.21.0 publishes Kotlin 2.4 metadata and requires a newer compiler.
    id("com.android.library") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.3.0" apply false
}
