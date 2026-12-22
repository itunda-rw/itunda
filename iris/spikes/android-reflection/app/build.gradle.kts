import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "rw.itunda.iris.reflectionprobe"
    compileSdk = 36

    defaultConfig {
        applicationId = "rw.itunda.iris.reflectionprobe"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 1
        versionName = "0.1"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Keep the app/compiler stdlib on the production Kotlin line. LiteRT-LM's
// runtime graph requests kotlin-stdlib 2.4.0, which currently leaks into the
// Kotlin 2.1.20 compiler classpath despite the runtimeOnly declaration.
// This is only a compile-compatibility experiment; runtime API compatibility
// must still be proven on device.
configurations.configureEach {
    resolutionStrategy.force(
        "org.jetbrains.kotlin:kotlin-stdlib:2.1.20",
        "org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.1.20",
        "org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.1.20",
    )
}

dependencies {
    implementation("org.jetbrains.kotlin:kotlin-stdlib:2.1.20")
    runtimeOnly("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    implementation(files("libs/iris-runtime-bridge.aar"))
    implementation(files("libs/iris-runtime-adapter.aar"))
    implementation(files("libs/iris-runtime-spike.aar"))

    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
