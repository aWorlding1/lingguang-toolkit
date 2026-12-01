package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.apk.Signing
import java.io.File
import java.security.Provider
import java.security.Security
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bug B regression (v1.1.0): on a real Android phone the platform ships
 * its own cut-down "BC" provider, which has no SHA256withRSA signer, and
 * Security.addProvider() cannot replace it (same name already installed).
 * v1.0.0 named provider "BC" when building the self-signed certificate,
 * so packaging always failed on device with
 * "cannot create signer: no such algorithm: SHA256WITHRSA for provider BC".
 * The JVM spike test never caught it because desktop BouncyCastle is full.
 *
 * This test reproduces the Android condition on the JVM: it installs a
 * stub "BC" provider that offers NOTHING, then runs the production
 * signing path (key generation + APK sign + verify). It must succeed
 * because the code no longer names any provider.
 */
class SigningRegressionTest {

    /** A stand-in for Android's cut-down platform BC provider. */
    private class StubBcProvider : Provider("BC", 1.0, "stub cut-down BC (Android condition)")

    @Test
    fun `signing works with a cut-down stub BC provider installed`() {
        val stub = StubBcProvider()
        val installed = Security.addProvider(stub)
        // On this JVM "BC" is not installed (the bcprov jar does not
        // auto-register), so the stub must install cleanly.
        assertTrue("stub BC provider did not install", installed > 0)
        try {
            assertTrue(
                "code still consults provider BC",
                Security.getProvider("BC") === stub,
            )
            val key = Signing.generateEphemeralKey()
            val template = File(
                javaClass.classLoader.getResource("template-sq.apk")!!.toURI(),
            )
            val workDir = File("build/signing-regression").apply { mkdirs() }
            val unsigned = File(workDir, "unsigned.apk").also {
                template.copyTo(it, overwrite = true)
            }
            val signed = File(workDir, "signed.apk")
            Signing.sign(unsigned, signed, key, minSdk = 21)
            val v = Signing.verify(signed)
            println(
                "sign under stub BC: verified=${v.verified} " +
                    "v1=${v.v1} v2=${v.v2} v3=${v.v3} errors=${v.errors}",
            )
            assertTrue("verify failed: ${v.errors}", v.verified)
            assertTrue(v.v1); assertTrue(v.v2); assertTrue(v.v3)
        } finally {
            Security.removeProvider("BC")
        }
    }
}
