// Player shell (v1.12.0): the packaged flash app's player, built from
// source. One module, four APKs: the targetSdk comes from the Gradle
// property -PshellTargetSdk= (28 | 34 | 35 | 36; default 28) and the
// built APK is copied to app/src/main/assets/template[-<N>].apk by
// ./build.sh build-shell-templates. See docs/shell-spec.md for the
// behaviour contract (grounded in the apktool decode of the old binary
// templates it replaces).
plugins {
    id("com.android.application")
    kotlin("android")
}

val shellTargetSdk: Int =
    (project.findProperty("shellTargetSdk") as? String)?.toIntOrNull() ?: 28
require(shellTargetSdk in listOf(28, 34, 35, 36)) {
    "unsupported shellTargetSdk: $shellTargetSdk (want 28, 34, 35 or 36)"
}

android {
    namespace = "com.template.lingguang"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.template.lingguang"
        minSdk = 21
        targetSdk = shellTargetSdk
        versionCode = 1
        versionName = "1.0"
        // Predictive back is only wired for target 36 (mirrors the old
        // template's smali migration, which registered the callback
        // only for target 36); below 36 the onBackPressed() path runs.
        manifestPlaceholders["enableOnBackInvokedCallback"] =
            (shellTargetSdk >= 36).toString()
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    // FileProvider only (declared in AndroidManifest.xml). Version is
    // already in the offline Gradle cache (appcompat 1.7.0 pulls the
    // same core 1.13.0); no other dependency is needed.
    implementation("androidx.core:core-ktx:1.13.0")
    // v1.13.0: JVM unit tests for the pure back-press decision
    // (ShellBackPress) — junit 4.13.2 is already in the offline cache.
    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}
