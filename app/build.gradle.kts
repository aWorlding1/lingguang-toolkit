plugins {
    id("com.android.application")
    kotlin("android")
    // v1.14.0: Compose compiler for the Claude UI package (Compose
    // screens). NOTE: the shorthand kotlin("compose") maps to plugin id
    // org.jetbrains.kotlin.compose, whose marker 303-redirects to Maven
    // Central and 404s (same portal trap as AGP, 2026-11-29). The real
    // plugin id is org.jetbrains.kotlin.plugin.compose — its marker
    // resolves (verified 200 on Central) and depends on
    // org.jetbrains.kotlin:compose-compiler-gradle-plugin:2.0.21.
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

android {
    namespace = "com.lingguang.toolkit"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.lingguang.toolkit"
        minSdk = 26
        targetSdk = 34
        versionCode = 16
        versionName = "1.14.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    // AGP's default debug signing is v2-only; the brief requires the
    // service APK to verify v1/v2/v3, so turn all three on for debug.
    // Release is signed as a post-build step (see README.md) so no release
    // key material lives in this source tree.
    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        // v1.14.0: Jetpack Compose for the Claude UI package.
        compose = true
        viewBinding = true
        // v1.3.0: BuildConfig.VERSION_NAME is used as the backup ZIP's
        // appVersion (DriveSync / LibraryActivity / MainActivity).
        buildConfig = true
    }

    packaging {
        resources {
            // bcprov/bcpkix/bcutil each ship META-INF/versions/9/OSGI-INF/MANIFEST.MF.
            pickFirsts += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencies {
    implementation(project(":core"))
    // v1.14.0: Jetpack Compose for the Claude UI package (BOM 2024.06.00:
    // Compose 1.7.0, M3 1.2.0 — the minimum the package requires:
    // surfaceContainer*, HorizontalDivider, pageCount lambda).
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Material 3 (v1.1.0 UI redesign): MaterialCardView, TextInputLayout,
    // MaterialButton, Chip, LinearProgressIndicator, MaterialToolbar.
    implementation("com.google.android.material:material:1.12.0")
    // v1.3.0: followed-author auto re-check — WorkManager periodic work
    // (15-min minimum interval) that survives reboots and Doze.
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    // v1.3.0: Drive OAuth tokens live in EncryptedSharedPreferences.
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // v1.8.0: JVM layout-consistency smoke test (no Robolectric —
    // it just parses the XML resources and checks ids/drawables/
    // strings/styles line up with what the activities reference).
    testImplementation("junit:junit:4.13.2")
}
