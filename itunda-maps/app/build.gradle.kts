plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "rw.itunda.maps"
    compileSdk = 36

    defaultConfig {
        applicationId = "rw.itunda.maps"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.$versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Most phones are arm64, many cheaper ones still 32-bit. CI's emulator passes -PmapsAbi=x86_64.
        val abis = (project.findProperty("mapsAbi") as String?)?.split(",") ?: listOf("arm64-v8a", "armeabi-v7a")
        ndk { abiFilters += abis }
    }
    // CI passes its own saved key, so every build has the same signature.
    System.getenv("MAPS_KEYSTORE")?.let { path ->
        signingConfigs.getByName("debug") { storeFile = file(path) }
    }
    buildTypes {
        release { signingConfig = signingConfigs.getByName("debug") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Draws the map (BSD). The map itself is built by ../fetch-maps.sh.
    implementation("org.maplibre.gl:android-sdk:13.3.1")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
}
