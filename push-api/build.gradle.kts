plugins {
    alias(libs.plugins.android.library)
}

// The contract between the app and an optional push extension (docs/push-protocol.md).
// Plain Android: nothing from Google Play services or Firebase may be added here.
android {
    namespace = "com.ryderdavid.hermes.push"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    buildTypes {
        // The app's side build; it uses this module's debug code.
        create("lab") { initWith(getByName("debug")) }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}
