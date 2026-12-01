package com.lingguang.toolkit

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import java.io.File

/**
 * Install via PackageInstaller sessions (v1.7.0) — replaces the
 * ACTION_VIEW install intent for the update-all / reinstall flows.
 *
 * Why: ACTION_VIEW's resultCode is unreliable — the installer can
 * return RESULT_CANCELED for a success, or RESULT_OK for a failure,
 * and it never says WHY an install failed. A session commit reports
 * the definitive result through the callback: STATUS_SUCCESS, or the
 * exact failure status (e.g. STATUS_FAILURE_INCOMPATIBLE,
 * STATUS_FAILURE_CONFLICT) plus the system's status message. That
 * exact status + message is what lands in the per-job log
 * (JobLogStore) so an on-phone install failure is diagnosable
 * instead of "安装未完成（resultCode=0）".
 *
 * Flow: create a session → stream the APK bytes in → commit with an
 * IntentSender to [ACTION_INSTALL_RESULT]. The caller registers
 * [InstallResultReceiver] (dynamic receiver; v1.16.0 removed the
 * LibraryActivity that used to host it, so install() is currently
 * uncalled) and passes the session id through; [parseResult] turns
 * the callback intent into an [Outcome]. If session creation or the
 * commit throws
 * (e.g. the device blocks sessions), [install] returns
 * [Outcome.FallbackNeeded] with the exact cause and the caller falls
 * back to the old ACTION_VIEW intent instead of failing the install.
 *
 * Requires REQUEST_INSTALL_PACKAGES (already in the manifest) and
 * the user having allowed "install unknown apps" for this app —
 * the caller checks canRequestPackageInstalls() first, as before.
 */
object SessionInstaller {

    const val ACTION_INSTALL_RESULT = "com.lingguang.toolkit.INSTALL_RESULT"
    const val EXTRA_SESSION_ID = "session_id"
    const val EXTRA_PACKAGE_NAME = "package_name"

    sealed class Outcome {
        /** The session committed; the definitive result comes via the callback. */
        data class Committed(val sessionId: Int, val packageName: String) : Outcome()
        /** Sessions are unavailable on this device — use ACTION_VIEW. */
        data class FallbackNeeded(val cause: String) : Outcome()
    }

    data class CallbackResult(
        val sessionId: Int,
        val packageName: String,
        val success: Boolean,
        /** PackageInstaller.STATUS_* (or -1 when the intent carries none). */
        val status: Int,
        /** The system's status message, when it gave one. */
        val statusMessage: String?,
    ) {
        /** One line for the per-job log / end summary. */
        fun describe(): String = if (success) {
            "$packageName：已安装（PackageInstaller STATUS_SUCCESS）"
        } else {
            "$packageName：安装失败（${statusName(status)}${statusMessage?.let { "：$it" } ?: ""}）"
        }

        companion object {
            fun statusName(status: Int): String = when (status) {
                PackageInstaller.STATUS_SUCCESS -> "STATUS_SUCCESS"
                PackageInstaller.STATUS_FAILURE -> "STATUS_FAILURE"
                PackageInstaller.STATUS_FAILURE_BLOCKED -> "STATUS_FAILURE_BLOCKED"
                PackageInstaller.STATUS_FAILURE_INVALID -> "STATUS_FAILURE_INVALID"
                PackageInstaller.STATUS_FAILURE_CONFLICT -> "STATUS_FAILURE_CONFLICT"
                PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "STATUS_FAILURE_INCOMPATIBLE"
                PackageInstaller.STATUS_FAILURE_STORAGE -> "STATUS_FAILURE_STORAGE"
                PackageInstaller.STATUS_FAILURE_ABORTED -> "STATUS_FAILURE_ABORTED"
                else -> "STATUS_$status"
            }
        }
    }

    /**
     * Testable seam for [install] (v1.11.0 hardening): everything
     * Android-specific about a PackageInstaller session lives behind
     * [SessionBackend], so the create → write → commit →
     * abandon-on-failure flow is unit-testable on the JVM with a fake
     * backend. The v1.10.0 orphan-session fix had no test because the
     * flow called Android APIs directly — which is itself part of why
     * the bug shipped unnoticed.
     */
    internal interface SessionBackend {
        fun createSession(): Int
        fun installIntoSession(sessionId: Int, apkFile: File)
        fun abandonSession(sessionId: Int)
    }

    internal class RealSessionBackend(
        private val context: Context,
        private val packageName: String,
    ) : SessionBackend {
        private val installer get() = context.packageManager.packageInstaller

        override fun createSession(): Int {
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL,
            )
            return installer.createSession(params)
        }

        override fun installIntoSession(sessionId: Int, apkFile: File) {
            val session = installer.openSession(sessionId)
            try {
                apkFile.inputStream().use { input ->
                    session.openWrite("package", 0, apkFile.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
                val resultIntent = Intent(ACTION_INSTALL_RESULT).apply {
                    setPackage(context.packageName)
                    putExtra(EXTRA_SESSION_ID, sessionId)
                    putExtra(EXTRA_PACKAGE_NAME, packageName)
                }
                val sender = PendingIntent.getBroadcast(
                    context, sessionId, resultIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                session.commit(sender.intentSender)
            } finally {
                session.close()
            }
        }

        override fun abandonSession(sessionId: Int) {
            installer.abandonSession(sessionId)
        }
    }

    /**
     * Stream [apkFile] into a new install session and commit it.
     * Returns Committed (the result arrives later via the callback)
     * or FallbackNeeded (sessions unusable — caller uses ACTION_VIEW).
     * [context] must be able to create the broadcast PendingIntent
     * (any Context; the receiver is registered by the caller).
     */
    fun install(context: Context, apkFile: File, packageName: String): Outcome =
        installWith(RealSessionBackend(context, packageName), apkFile, packageName)

    /** The install flow over an injected backend — the part the JVM test proves. */
    internal fun installWith(backend: SessionBackend, apkFile: File, packageName: String): Outcome {
        // v1.10.0 hardening: if anything throws after createSession
        // succeeded, the session must be abandoned — otherwise it
        // stays orphaned in the installer's session list (the old
        // code closed the Session object but never abandoned the
        // session id, so a failed commit leaked a session).
        var sessionId = -1
        return try {
            sessionId = backend.createSession()
            backend.installIntoSession(sessionId, apkFile)
            Outcome.Committed(sessionId, packageName)
        } catch (e: Exception) {
            if (sessionId >= 0) {
                runCatching { backend.abandonSession(sessionId) }
            }
            // Exact cause, not a generic message: the caller logs it
            // into the per-job log and falls back to ACTION_VIEW.
            Outcome.FallbackNeeded("${e.javaClass.simpleName}: ${e.message ?: "未知错误"}")
        }
    }

    sealed class DryRunOutcome {
        /** A session was created, the APK bytes were streamed in, and the session was abandoned. */
        data class Ok(val sessionId: Int, val bytesWritten: Long) : DryRunOutcome()
        /** The session could not be created / written (exact cause). */
        data class Failed(val cause: String) : DryRunOutcome()
    }

    /**
     * v1.8.0 — "自检" dry run: exercise the whole PackageInstaller
     * session path WITHOUT installing anything. Create a session,
     * stream the APK bytes in (openWrite + fsync), close the
     * session, then abandon it — NEVER commit, so nothing installs
     * and the user is never prompted. Any exception → Failed with
     * the exact cause; if anything fails after createSession, the
     * session is abandoned in a runCatching so no orphan session
     * is left behind.
     */
    fun dryRun(context: Context, apkFile: File, packageName: String): DryRunOutcome {
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        return try {
            val params = PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL,
            )
            sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            try {
                apkFile.inputStream().use { input ->
                    session.openWrite("package", 0, apkFile.length()).use { output ->
                        input.copyTo(output)
                        session.fsync(output)
                    }
                }
            } finally {
                session.close()
            }
            installer.abandonSession(sessionId)
            DryRunOutcome.Ok(sessionId, apkFile.length())
        } catch (e: Exception) {
            if (sessionId >= 0) {
                runCatching { installer.abandonSession(sessionId) }
            }
            DryRunOutcome.Failed("${e.javaClass.simpleName}: ${e.message ?: "未知错误"}")
        }
    }

    /** Turn a received [ACTION_INSTALL_RESULT] broadcast into a result. Null when it is not one. */    fun parseResult(intent: Intent?): CallbackResult? {
        if (intent?.action != ACTION_INSTALL_RESULT) return null
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
        return CallbackResult(
            sessionId = intent.getIntExtra(EXTRA_SESSION_ID, -1),
            packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: "",
            success = status == PackageInstaller.STATUS_SUCCESS,
            status = status,
            statusMessage = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
        )
    }

    /** The exact PackageInstaller status for a failure the session never reported (abandoned session). */
    fun abandonedResult(sessionId: Int, packageName: String): CallbackResult =
        CallbackResult(
            sessionId = sessionId,
            packageName = packageName,
            success = false,
            status = PackageInstaller.STATUS_FAILURE_ABORTED,
            statusMessage = "安装会话未收到系统回调（会话被系统放弃）",
        )
}
