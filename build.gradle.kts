// Root build file.
//
// NOTE (2026-11-29): plugins are resolved via the buildscript classpath,
// NOT the Gradle Plugin Portal. The portal 303-redirects the AGP plugin
// marker (com.android.application) to Maven Central, where it 404s —
// so portal resolution of AGP can never succeed from here. The real
// artifacts are fetched directly: AGP from Google Maven, the Kotlin
// Gradle plugin from Maven Central (both verified reachable via curl).
// Toolchain: Gradle 8.14.6 + SDK android-36 from the offline toolchain
// (see README.md "Toolchain").
buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:8.10.0")
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.0.21")
    }
}
