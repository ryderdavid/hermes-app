import java.io.File
import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// The release key is the fork's distribution key (shared with the Flutter app),
// read from key.properties at the repository root (gitignored; usually a link to
// the Flutter checkout's copy) or from the file HERMES_KEY_PROPERTIES names.
// Without it the release APK stays unsigned; it never falls back to the debug key.
val keystoreProperties = Properties()
val keystorePath = System.getenv("HERMES_KEY_PROPERTIES")?.takeIf { it.isNotBlank() }?.let(::File)
    ?: rootProject.file("key.properties")
if (keystorePath.exists()) {
    keystoreProperties.load(FileInputStream(keystorePath))
}

// Dev-channel builds (self-build, docs/self-build-protocol.md): `-PhermesDevBuild=<n>` names the
// debug build `<base>-dev.<n>` and gives it one fixed versionCode, so any dev build installs over
// any other (Android refuses only a lower versionCode) and a rollback is a plain reinstall.
// `-PhermesDevBead=<id>` records the issue the build answers. Without the property nothing changes.
val devChannelVersionCode = 30_000_000 // DEV_CHANNEL_VERSION_CODE
val hermesDevBuild: Int? = (findProperty("hermesDevBuild") as String?)?.trim()?.toIntOrNull()?.takeIf { it > 0 }
val hermesDevBead: String = (findProperty("hermesDevBead") as String?)?.trim().orEmpty()
// The commit a debug build was made from, for its top bar. `-PhermesDevCommit=<sha>` names it;
// otherwise git is asked, and a tree without git gives an empty string.
val hermesDevCommit: String = (findProperty("hermesDevCommit") as String?)?.trim()?.takeIf { it.isNotEmpty() }
    ?: runCatching { providers.exec { commandLine("git", "rev-parse", "--short=10", "HEAD"); isIgnoreExitValue = true }.standardOutput.asText.get().trim() }.getOrDefault("")
    .filter { it.isLetterOrDigit() || it in "-_." }

android {
    namespace = "com.ryderdavid.hermes"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // Installs beside the Flutter app while the rewrite reaches parity.
        applicationId = "com.ryderdavid.hermes_you.compose"
        minSdk = 26
        targetSdk = 36
        // The release steps bump these two lines; a dev build's name is derived from versionName.
        versionCode = 27
        versionName = "3.0.0-compose.27"
        // Which channel this build is on, and for a dev-channel build its number and issue.
        buildConfigField("String", "CHANNEL", "\"main\"")
        buildConfigField("int", "DEV_BUILD", "0")
        buildConfigField("String", "DEV_BEAD", "\"\"")
        buildConfigField("String", "DEV_COMMIT", "\"\"")
        buildConfigField("int", "DEV_CHANNEL_VERSION_CODE", "$devChannelVersionCode")
        manifestPlaceholders["appLabel"] = "Hermes"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // One debug key for every build environment, committed in the repo (debug keys are not
        // secret). Without it each machine or Hermes sandbox makes its own, and a debug build from
        // one cannot update a debug install from another.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            if (keystoreProperties.containsKey("storeFile")) {
                // An absolute path, or one relative to key.properties.
                storeFile = keystorePath.canonicalFile.parentFile.resolve(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = if (hermesDevBuild != null) "-dev.$hermesDevBuild" else "-dev"
            manifestPlaceholders["appLabel"] = "Hermes Dev"
            buildConfigField("String", "CHANNEL", "\"dev\"")
            buildConfigField("int", "DEV_BUILD", "${hermesDevBuild ?: 0}")
            buildConfigField("String", "DEV_BEAD", "\"$hermesDevBead\"")
            buildConfigField("String", "DEV_COMMIT", "\"$hermesDevCommit\"")
        }
        // The side app for trying UI work: a debug build under its own id, so it installs
        // beside both the dev build and the release and keeps its own data.
        create("lab") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".lab"
            versionNameSuffix = "-lab"
            // The lab app is never a dev-channel build, whatever the property says.
            buildConfigField("int", "DEV_BUILD", "0")
            buildConfigField("String", "DEV_BEAD", "\"\"")
            manifestPlaceholders["appLabel"] = "Hermes Lab"
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keystoreProperties.containsKey("storeFile")) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// A dev-channel debug build carries the channel's one versionCode.
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        if (hermesDevBuild != null) variant.outputs.forEach { it.versionCode.set(devChannelVersionCode) }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material3.navigation.suite)
    implementation(libs.adaptive)
    implementation(libs.adaptive.layout)
    implementation(libs.adaptive.navigation3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    "labImplementation"(libs.compose.ui.tooling)

    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.viewmodel.navigation3)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.datastore.preferences)
    implementation(libs.work.runtime)
    implementation(libs.biometric)
    implementation(libs.core.splashscreen)

    implementation(project(":push-api"))
    // Firebase push, only when settings.gradle.kts found a Firebase config.
    if (findProject(":push-fcm") != null) implementation(project(":push-fcm"))

    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.okhttp.sse)

    implementation(libs.coil.compose)
    implementation(libs.coil.network)
    implementation(libs.markdown.m3)
    implementation(libs.markdown.coil)
    implementation(libs.markdown.code)
    implementation(libs.material.kolor)
    implementation(libs.androidx.webkit)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}

// Release signing goes through Hermes (hermes-agent change apk-signing-helper): the key lives in a private
// folder and the macOS Keychain, out of every repository. When Gradle has no key.properties here, a release
// build ends by running `hermes apk sign` on each unsigned APK, which writes <name>-signed.apk beside it.
// Inside a Hermes project chat the Hermes home is out of reach, so this step only names the APKs to pass to
// the sign_apk tool. A failed signing keeps the unsigned APK and does not fail the build.
val gradleSignsRelease = keystoreProperties.containsKey("storeFile")
val hermesSignRelease = tasks.register("hermesSignRelease") {
    group = "distribution"
    description = "Sign unsigned release APKs with `hermes apk sign`."
    val apkDir = layout.buildDirectory.dir("outputs/apk/release")
    onlyIf { !gradleSignsRelease }
    doLast {
        val unsigned = apkDir.get().asFile
            .listFiles { f -> f.name.endsWith("-unsigned.apk") }?.sortedBy { it.name }.orEmpty()
        if (unsigned.isEmpty()) return@doLast
        val userHome = System.getProperty("user.home")
        val hermesHome = File(System.getenv("HERMES_HOME")?.takeIf { it.isNotBlank() } ?: "$userHome/.hermes")
        val hermes = listOf(System.getenv("HERMES_BIN"), "$userHome/.local/bin/hermes", "/opt/homebrew/bin/hermes")
            .firstOrNull { it != null && File(it).canExecute() }
        if (hermes == null || !File(hermesHome, "config.yaml").canRead()) {
            logger.lifecycle("Release APK left unsigned: Hermes signing is not reachable here. " +
                "In a Hermes chat, call the sign_apk tool with: ${unsigned.joinToString { it.path }}")
            return@doLast
        }
        for (apk in unsigned) {
            val proc = ProcessBuilder(hermes, "apk", "sign", apk.path).redirectErrorStream(true).start()
            val out = proc.inputStream.bufferedReader().readText().lines()
                .filterNot { it.isBlank() || it.contains("1Password:") }.joinToString("\n")
            if (proc.waitFor() == 0) logger.lifecycle(out) else logger.warn("${apk.name} not signed: $out")
        }
    }
}
tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(hermesSignRelease) }
