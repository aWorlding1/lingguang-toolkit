package com.lingguang.toolkit.core.library

/**
 * Packaged-app update flow (v1.3.0) — pure decision logic, no Android
 * APIs, so it is unit-testable.
 *
 * Android accepts a new APK over an installed one only when:
 *   1. the package name is identical,
 *   2. the signing key is identical (same keystore — the toolkit's
 *      on-device key, kept in app-private storage),
 *   3. the new versionCode is strictly higher than the installed one.
 *
 * The bundle's version comes from its _meta.json ("33" → versionCode
 * 33, versionName "1.0.33"). When the bundle version is NOT higher
 * than the installed one, the resolved code bumps past the installed
 * one (installed + 1) so the user can still update without uninstalling
 * — the versionName then reads "1.0.<resolved>" and the UI says so.
 */
object UpdateFlow {

    enum class Status {
        /** Nothing with this package name is installed. */
        NOT_INSTALLED,
        /** Installed version is equal to or newer than the bundle. */
        UP_TO_DATE,
        /** Bundle is newer than the installed version. */
        UPDATE_AVAILABLE,
    }

    data class Decision(
        val status: Status,
        /** Installed versionCode, or null when nothing is installed. */
        val installedVersionCode: Int?,
        /**
         * The versionCode to package with: the bundle version when it
         * is already higher than the installed one, otherwise installed
         * + 1 (so the install is accepted as an update).
         */
        val resolvedVersionCode: Int,
        /** Version name matching [resolvedVersionCode] ("1.0.<code>"). */
        val resolvedVersionName: String,
    )

    fun decide(bundleVersionCode: Int, installedVersionCode: Int?): Decision {
        val bundle = bundleVersionCode.coerceAtLeast(1)
        if (installedVersionCode == null) {
            return Decision(Status.NOT_INSTALLED, null, bundle, "1.0.$bundle")
        }
        val installed = installedVersionCode.coerceAtLeast(0)
        return if (bundle > installed) {
            Decision(Status.UPDATE_AVAILABLE, installed, bundle, "1.0.$bundle")
        } else {
            val resolved = installed + 1
            Decision(Status.UP_TO_DATE, installed, resolved, "1.0.$resolved")
        }
    }
}
