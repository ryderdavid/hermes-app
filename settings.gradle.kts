pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "hermes-compose"
include(":app")
// The contract between the app and an optional push extension. No Google code.
include(":push-api")

// Firebase push is an optional extension (docs/self-build.md, "Notifications"). The module joins
// the build only when there is a Firebase config: app/google-services.json, or the file
// -PhermesFcmConfig=<path> names. Without one there is no Firebase dependency and no Firebase
// class in the APK. -PhermesFcm=true insists on it and fails when the file is missing;
// -PhermesFcm=false leaves the module out even when the file is there.
val hermesFcm = providers.gradleProperty("hermesFcm").orNull?.trim()
val hermesFcmConfigPath = providers.gradleProperty("hermesFcmConfig").orNull?.trim()?.takeIf { it.isNotEmpty() }
val hermesFcmConfig = hermesFcmConfigPath?.let { java.io.File(it).let { f -> if (f.isAbsolute) f else java.io.File(rootDir, it) } }
    ?: java.io.File(rootDir, "app/google-services.json")
if ((hermesFcm == "true" || hermesFcmConfigPath != null) && hermesFcm != "false" && !hermesFcmConfig.isFile) {
    throw GradleException(
        "Firebase push was asked for, but ${hermesFcmConfig.path} does not exist. " +
            "Download google-services.json from the Firebase console and put it at app/google-services.json.",
    )
}
if (hermesFcm != "false" && hermesFcmConfig.isFile) {
    include(":push-fcm")
    gradle.extensions.extraProperties["hermesFcmConfig"] = hermesFcmConfig.path
}
