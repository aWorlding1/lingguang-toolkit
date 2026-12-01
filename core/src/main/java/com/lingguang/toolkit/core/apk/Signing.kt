package com.lingguang.toolkit.core.apk

import com.android.apksig.ApkSigner
import com.android.apksig.ApkVerifier
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.util.Date
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * On-device signing key: an RSA keypair + self-signed certificate,
 * generated once on first run and persisted as a PKCS#12 keystore in
 * app-private storage (never shipped, never shared — the desktop flow's
 * shared toolbox keystore is for personal use only and must not be
 * embedded in the distributed app).
 *
 * Signing itself is done by Google's apksig library (the same code the
 * apksigner CLI uses), with v1 + v2 + v3 enabled and minSdk 21.
 */
object Signing {
    const val KEY_ALIAS = "lingguang-toolkit"
    private const val KEYSTORE_TYPE = "PKCS12"
    private const val KEY_SIZE = 2048
    private const val VALIDITY_DAYS = 25 * 365 // like a debug key: 25 years

    // NOTE (Bug B, v1.1.0): this object used to register BouncyCastle and
    // call JcaContentSignerBuilder.setProvider("BC"). That breaks on a
    // real Android phone: Android ships its own cut-down "BC" provider,
    // which has no SHA256withRSA signer, and Security.addProvider() will
    // NOT replace it (a provider with the same name is already installed,
    // so addProvider returns -1 and does nothing). The phone then fails
    // packaging with "cannot create signer: no such algorithm:
    // SHA256WITHRSA for provider BC". The JVM spike test never caught it
    // because desktop BouncyCastle is full.
    //
    // Fix: never name a provider. The BouncyCastle classes are used only
    // as builders (X500Name, JcaX509v3CertificateBuilder,
    // JcaContentSignerBuilder); with no provider set they use the JCA
    // default — Conscrypt on Android, SunRsaSign on the JVM — both of
    // which offer SHA256withRSA. KeyPairGenerator/KeyStore were already
    // provider-free. apksig itself also uses default providers.

    data class SigningKey(val privateKey: PrivateKey, val certificates: List<X509Certificate>)

    /** Load the keystore from [file], or generate + store a fresh key. */
    fun loadOrCreateKeystore(file: File, password: CharArray): SigningKey {
        val ks = KeyStore.getInstance(KEYSTORE_TYPE)
        if (file.exists() && file.length() > 0) {
            FileInputStream(file).use { ks.load(it, password) }
            val key = ks.getKey(KEY_ALIAS, password) as? PrivateKey
                ?: throw IllegalStateException("keystore has no key under $KEY_ALIAS")
            val certs = ks.getCertificateChain(KEY_ALIAS)
                ?.map { it as X509Certificate }
                ?: throw IllegalStateException("keystore has no cert chain under $KEY_ALIAS")
            return SigningKey(key, certs)
        }
        val keyPair = generateKeyPair()
        val cert = selfSignedCert(keyPair)
        ks.load(null, password)
        ks.setKeyEntry(KEY_ALIAS, keyPair.private, password, arrayOf<Certificate>(cert))
        file.parentFile?.mkdirs()
        FileOutputStream(file).use { ks.store(it, password) }
        return SigningKey(keyPair.private, listOf(cert))
    }

    /** In-memory key (tests, one-off builds). */
    fun generateEphemeralKey(): SigningKey {
        val kp = generateKeyPair()
        return SigningKey(kp.private, listOf(selfSignedCert(kp)))
    }

    private fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("RSA")
        gen.initialize(KEY_SIZE)
        return gen.generateKeyPair()
    }

    private fun selfSignedCert(kp: KeyPair): X509Certificate {
        val now = Date()
        val until = Date(now.time + VALIDITY_DAYS * 24L * 3600 * 1000)
        val name = X500Name("CN=lingguang-toolkit, O=lingguang-toolkit")
        val builder = JcaX509v3CertificateBuilder(
            name,
            BigInteger.valueOf(now.time),
            now,
            until,
            name,
            kp.public,
        )
        // No setProvider: default JCA provider (Conscrypt on Android,
        // SunRsaSign on the JVM). See the note above — naming "BC" breaks
        // on a real phone. (Bug B, v1.1.0.)
        val signer = JcaContentSignerBuilder("SHA256withRSA").build(kp.private)
        return JcaX509CertificateConverter().getCertificate(builder.build(signer))
    }

    /** Sign [unsignedApk] (already zipaligned) into [signedApk]. */
    fun sign(unsignedApk: File, signedApk: File, key: SigningKey, minSdk: Int = 21) {
        val config = ApkSigner.SignerConfig.Builder(KEY_ALIAS, key.privateKey, key.certificates).build()
        ApkSigner.Builder(listOf(config))
            .setInputApk(unsignedApk)
            .setOutputApk(signedApk)
            .setV1SigningEnabled(true)
            .setV2SigningEnabled(true)
            .setV3SigningEnabled(true)
            .setMinSdkVersion(minSdk)
            .build()
            .sign()
    }

    data class VerifyResult(
        val verified: Boolean,
        val v1: Boolean,
        val v2: Boolean,
        val v3: Boolean,
        val errors: List<String>,
    )

    /** Verify with apksig's own verifier (same checks apksigner runs). */
    fun verify(apk: File): VerifyResult {
        val result = ApkVerifier.Builder(apk).build().verify()
        val errors = result.errors.map { it.toString() }
        return VerifyResult(
            verified = result.isVerified,
            v1 = result.isVerifiedUsingV1Scheme,
            v2 = result.isVerifiedUsingV2Scheme,
            v3 = result.isVerifiedUsingV3Scheme,
            errors = errors,
        )
    }
}
