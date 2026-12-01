plugins {
    kotlin("jvm")
    `java-library`
}

group = "com.lingguang.toolkit"
version = "1.0.0"

// Repositories come from settings.gradle.kts (FAIL_ON_PROJECT_REPOS);
// do not add a repositories {} block here.

dependencies {
    // api (not implementation): OkHttpClient and kotlinx.serialization types
    // appear in :core's public API (Extractor's constructor, Models'
    // JsonObject), so consumers (:app) need them on their compile classpath.
    api("com.squareup.okhttp3:okhttp:4.12.0")
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    // APK v1/v2/v3 signing + verification (same code apksigner CLI uses).
    implementation("com.android.tools.build:apksig:8.5.2")
    // Self-signed certificate generation for the on-device signing key.
    // (bcpkix holds the X.509 builders; bcprov holds the provider;
    // bcutil holds shared ASN.1 bits like EdECObjectIdentifiers.)
    implementation("org.bouncycastle:bcprov-jdk18on:1.78.1")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.78.1")
    implementation("org.bouncycastle:bcutil-jdk18on:1.78.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation(kotlin("test"))
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnit()
    // The spike tests shell out to aapt2/apksigner/zipalign and write
    // multi-MB APKs; give them room.
    maxHeapSize = "2g"
    testLogging {
        events("passed", "failed", "skipped")
        showStandardStreams = true
    }
}
