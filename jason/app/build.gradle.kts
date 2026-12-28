plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "rw.itunda.jason"
    compileSdk = 36

    defaultConfig {
        applicationId = "rw.itunda.jason"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1.$versionCode"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones are arm64. CI's emulator test passes -PjasonAbi=x86_64.
        ndk { abiFilters += (project.findProperty("jasonAbi") as String? ?: "arm64-v8a") }
    }
    // CI passes its own saved key, so every build has the same signature.
    System.getenv("JASON_KEYSTORE")?.let { path ->
        signingConfigs.getByName("debug") { storeFile = file(path) }
    }
    buildTypes {
        // What goes on the phone: not debuggable, same signature.
        release { signingConfig = signingConfigs.getByName("debug") }
    }
    // The voice models are read straight from the APK, which is faster uncompressed.
    androidResources { noCompress += listOf("onnx", "bin", "pmtiles") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    // Speech engine for the bundled voice, fetched by ../fetch-voice.sh.
    implementation(files("libs/sherpa-onnx.aar"))
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation("org.jetbrains.kotlin:kotlin-reflect:2.4.0")
    implementation("androidx.activity:activity-ktx:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    // Video calls: the camera, and finding your face in it. Both run on the phone.
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.mlkit:face-detection:16.1.7")
    // Draws Jason's own map (BSD). The map itself is built by ../fetch-maps.sh.
    implementation("org.maplibre.gl:android-sdk:13.3.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test:rules:1.7.0")
}
