import groovy.json.JsonSlurper

plugins {
    alias(libs.plugins.android.library)
}

// Firebase Cloud Messaging as a push extension. In the build only when settings.gradle.kts
// found a Firebase config (app/google-services.json). The google-services plugin is not used:
// the few values Firebase needs are read from that file here and compiled in, one per package.
val configPath = gradle.extensions.extraProperties["hermesFcmConfig"] as String
val config = file(configPath)

fun String.quoted() = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

@Suppress("UNCHECKED_CAST")
val firebase: Map<String, Any?> = JsonSlurper().parse(config) as Map<String, Any?>
@Suppress("UNCHECKED_CAST")
val projectInfo = firebase["project_info"] as? Map<String, Any?> ?: error("$configPath has no project_info")
val projectId = projectInfo["project_id"] as? String ?: error("$configPath has no project_id")
val senderId = projectInfo["project_number"] as? String ?: error("$configPath has no project_number")
// "package|app id|api key", one per Android app of the Firebase project.
@Suppress("UNCHECKED_CAST")
val clients = (firebase["client"] as? List<Map<String, Any?>>).orEmpty().mapNotNull { c ->
    val info = c["client_info"] as? Map<String, Any?> ?: return@mapNotNull null
    val pkg = (info["android_client_info"] as? Map<String, Any?>)?.get("package_name") as? String ?: return@mapNotNull null
    val appId = info["mobilesdk_app_id"] as? String ?: return@mapNotNull null
    val key = (c["api_key"] as? List<Map<String, Any?>>)?.firstOrNull()?.get("current_key") as? String ?: return@mapNotNull null
    "$pkg|$appId|$key"
}
if (clients.isEmpty()) error("$configPath lists no Android app. Add com.ryderdavid.hermes_you.compose and .dev in the Firebase console.")

android {
    namespace = "com.ryderdavid.hermes.push.fcm"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "PROJECT_ID", projectId.quoted())
        buildConfigField("String", "SENDER_ID", senderId.quoted())
        buildConfigField("String", "CLIENTS", clients.joinToString(";").quoted())
        consumerProguardFiles("consumer-rules.pro")
    }
    buildTypes {
        create("lab") { initWith(getByName("debug")) }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":push-api"))
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
}
