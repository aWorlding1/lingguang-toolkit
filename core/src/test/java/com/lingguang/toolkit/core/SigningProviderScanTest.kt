package com.lingguang.toolkit.core

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signing provider scan (v1.10.0 hardening audit, path (a)): no
 * main-source file may name a JCA provider — the v1.1.0 Bug B rule.
 * Android ships a cut-down "BC" provider with no SHA256withRSA
 * signer, and Security.addProvider() will NOT replace it (a provider
 * with the same name is already installed), so any setProvider("BC")
 * / addProvider call breaks on-device signing while the JVM spike
 * test (full desktop BouncyCastle) stays green. The behaviour is
 * covered by SigningRegressionTest (stub cut-down BC provider); this
 * test covers the rule itself across EVERY signing path (core +
 * app): a new call site that names a provider fails the build
 * instead of failing on the phone.
 *
 * Comments are stripped before scanning — Signing.kt documents the
 * rule by naming "BC" in its comments, which is allowed.
 */
class SigningProviderScanTest {

    @Test fun `no main source names a JCA provider`() {
        val roots = listOf(
            File("src/main/java"),
            File("../app/src/main/java"),
            File(System.getProperty("user.dir"), "src/main/java"),
            File(System.getProperty("user.dir"), "../app/src/main/java"),
        ).filter { it.isDirectory }.distinct()
        assertTrue("no source root found (tried $roots)", roots.isNotEmpty())
        val forbidden = listOf("setProvider(", "addProvider(", "Security.insertProvider", "Security.addProvider", "\"BC\"")
        val hits = ArrayList<String>()
        for (root in roots) {
            root.walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                val stripped = text
                    .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), " ")
                    .lines()
                    .joinToString("\n") { it.substringBefore("//") }
                for (bad in forbidden) {
                    if (stripped.contains(bad)) {
                        hits.add("${file.path}: contains $bad")
                    }
                }
            }
        }
        assertTrue("provider-naming code found:\n${hits.joinToString("\n")}", hits.isEmpty())
    }
}
