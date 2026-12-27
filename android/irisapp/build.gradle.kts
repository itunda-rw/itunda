plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "rw.itunda.iris"
    compileSdk = 34

    defaultConfig {
        applicationId = "rw.itunda.iris"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}

// Keep Kotlin 2.1 app compilation on its matching stdlib. LiteRT-LM is runtime-only
// and currently brings Kotlin 2.4 at runtime; that newer stdlib must not leak into
// the app compile classpath where the repository-wide Kotlin 2.1.20 compiler cannot
// read its metadata. Runtime resolution remains free to use the newer dependency.
configurations.configureEach {
    if (name.endsWith("CompileClasspath")) {
        resolutionStrategy.force(
            "org.jetbrains.kotlin:kotlin-stdlib:2.1.20",
            "org.jetbrains.kotlin:kotlin-stdlib-jdk7:2.1.20",
            "org.jetbrains.kotlin:kotlin-stdlib-jdk8:2.1.20",
        )
    }
}

dependencies {
    // Java-only facade keeps the app's Kotlin 2.1 compiler isolated from LiteRT-LM metadata.
    implementation(files("libs/iris-runtime-bridge.aar"))
    runtimeOnly(files("libs/iris-runtime-spike.aar"))
    runtimeOnly(files("libs/iris-runtime-adapter.aar"))
    runtimeOnly(libs.litertlm.android)
    runtimeOnly(libs.kotlinx.coroutines.android.runtime)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation(project(":core:designsystem"))
    testImplementation(libs.junit)
    // Android's mockable android.jar stubs org.json methods in local JVM tests.
    // Use the real JSON implementation so encrypted-store unit tests run without Robolectric.
    testImplementation(libs.json)
}
