package com.lingguang.toolkit

import android.content.Context
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * App settings + dual mode (v1.2.0).
 *
 * Dual mode (product directive 2026-11-29): two user segments.
 * - SIMPLE (default): one screen, paste + one big 提取并打包 button.
 *   Defaults underneath: targetSdk 28, portrait, cover icon, output to
 *   Downloads/灵光打包. No pro concept is visible.
 * - PRO: batch queue, presets, targetSdk/orientation pickers, custom
 *   icon, concurrency, output folder, all-files access, full profile
 *   screen, bundle library, per-job logs, batch reports, duplicate
 *   detection, on-device verification.
 * The mode is one tap in the top bar, persisted, and switching never
 * loses jobs or history (those live in BatchService / HistoryStore).
 */
object AppSettings {
    private const val PREFS = "lingguang_settings"

    enum class Mode { SIMPLE, PRO }

    const val OUTPUT_PRIVATE = "private"
    const val OUTPUT_DOWNLOADS = "downloads"
    const val OUTPUT_SAF = "saf"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getMode(context: Context): Mode =
        when (prefs(context).getString("mode", "simple")) {
            "pro" -> Mode.PRO
            else -> Mode.SIMPLE
        }

    fun setMode(context: Context, mode: Mode) {
        prefs(context).edit()
            .putString("mode", if (mode == Mode.PRO) "pro" else "simple")
            .apply()
    }

    /** Download concurrency: 4 / 8 / 16 (default 8). */
    fun getConcurrency(context: Context): Int =
        prefs(context).getInt("concurrency", 8).coerceIn(4, 16)

    fun setConcurrency(context: Context, value: Int) {
        prefs(context).edit().putInt("concurrency", value.coerceIn(4, 16)).apply()
    }

    /** Output folder choice: private | downloads | saf. */
    fun getOutputChoice(context: Context): String =
        prefs(context).getString("output_choice", OUTPUT_PRIVATE) ?: OUTPUT_PRIVATE

    fun setOutputChoice(context: Context, choice: String) {
        prefs(context).edit().putString("output_choice", choice).apply()
    }

    /** Persisted SAF tree URI (when choice == saf). */
    fun getSafTreeUri(context: Context): String? =
        prefs(context).getString("saf_tree_uri", null)

    fun setSafTreeUri(context: Context, uri: String?) {
        prefs(context).edit().putString("saf_tree_uri", uri).apply()
    }

    /** Active packaging preset name (Pro mode; null = built-in 默认). */
    fun getPresetName(context: Context): String? =
        prefs(context).getString("preset_name", null)

    fun setPresetName(context: Context, name: String?) {
        prefs(context).edit().putString("preset_name", name).apply()
    }

    /** Custom icon image URI picked from the gallery (Pro mode). */
    fun getCustomIconUri(context: Context): String? =
        prefs(context).getString("custom_icon_uri", null)

    fun setCustomIconUri(context: Context, uri: String?) {
        prefs(context).edit().putString("custom_icon_uri", uri).apply()
    }

    fun isTutorialSeen(context: Context): Boolean =
        prefs(context).getBoolean("tutorial_seen", false)

    fun setTutorialSeen(context: Context) {
        prefs(context).edit().putBoolean("tutorial_seen", true).apply()
    }

    // ---- v1.3.0: followed-author auto re-check (Pro) -----------------
    /** Master switch for the periodic re-check of followed authors. */
    fun isAutoRecheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean("auto_recheck_enabled", false)

    fun setAutoRecheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("auto_recheck_enabled", enabled).apply()
    }

    /** Default re-check interval (minutes) for newly followed authors. */
    fun getDefaultRecheckIntervalMinutes(context: Context): Int =
        prefs(context).getInt("recheck_interval_minutes", 60)
            .coerceIn(15, 1440)

    fun setDefaultRecheckIntervalMinutes(context: Context, minutes: Int) {
        prefs(context).edit()
            .putInt("recheck_interval_minutes", minutes.coerceIn(15, 1440)).apply()
    }

    /** Settings snapshot for backup (v1.3.0): the whole prefs file as JSON. */
    fun dumpForBackup(context: Context): String {
        val all = prefs(context).all
        val obj = buildJsonObject {
            for ((k, v) in all) {
                when (v) {
                    is String -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Int -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Long -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Boolean -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    is Float -> put(k, kotlinx.serialization.json.JsonPrimitive(v))
                    else -> put(k, kotlinx.serialization.json.JsonPrimitive(v.toString()))
                }
            }
        }
        return Json.encodeToString(JsonObject.serializer(), obj)
    }

    fun restoreFromBackup(context: Context, jsonText: String) {
        val obj = runCatching {
            Json.parseToJsonElement(jsonText).jsonObject
        }.getOrNull() ?: return
        val edit = prefs(context).edit()
        for ((k, v) in obj) {
            val prim = v.jsonPrimitive
            when {
                prim.isString -> edit.putString(k, prim.content)
                prim.booleanOrNull != null -> edit.putBoolean(k, prim.booleanOrNull!!)
                prim.intOrNull != null -> edit.putInt(k, prim.intOrNull!!)
                prim.longOrNull != null -> edit.putLong(k, prim.longOrNull!!)
                prim.floatOrNull != null -> edit.putFloat(k, prim.floatOrNull!!)
            }
        }
        edit.apply()
    }

    // ---- v1.4.0: scheduled nightly batch (Pro) --------------------
    /** Master switch for the nightly scheduled batch. */
    fun isScheduledBatchEnabled(context: Context): Boolean =
        prefs(context).getBoolean("scheduled_batch_enabled", false)

    fun setScheduledBatchEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("scheduled_batch_enabled", enabled).apply()
    }

    /** Scheduled batch time of day (default 02:00). */
    fun getScheduledBatchHour(context: Context): Int =
        prefs(context).getInt("scheduled_batch_hour", 2).coerceIn(0, 23)

    fun getScheduledBatchMinute(context: Context): Int =
        prefs(context).getInt("scheduled_batch_minute", 0).coerceIn(0, 59)

    fun setScheduledBatchTime(context: Context, hour: Int, minute: Int) {
        prefs(context).edit()
            .putInt("scheduled_batch_hour", hour.coerceIn(0, 23))
            .putInt("scheduled_batch_minute", minute.coerceIn(0, 59))
            .apply()
    }

    /**
     * v1.4.0: the batch runs on unmetered networks only by default —
     * it must NOT burn metered data unless the user allows it.
     * True = require unmetered (default); false = any network is fine.
     */
    fun isScheduledBatchRequireUnmetered(context: Context): Boolean =
        prefs(context).getBoolean("scheduled_batch_unmetered_only", true)

    fun setScheduledBatchRequireUnmetered(context: Context, require: Boolean) {
        prefs(context).edit().putBoolean("scheduled_batch_unmetered_only", require).apply()
    }

    /** Last scheduled-batch run summary (shown in Pro settings when
     * the notification permission is denied and no push went out). */
    fun getLastScheduledBatchSummary(context: Context): String =
        prefs(context).getString("last_scheduled_batch_summary", "") ?: ""

    fun getLastScheduledBatchMillis(context: Context): Long =
        prefs(context).getLong("last_scheduled_batch_millis", 0L)

    fun setLastScheduledBatch(context: Context, summary: String) {
        prefs(context).edit()
            .putString("last_scheduled_batch_summary", summary)
            .putLong("last_scheduled_batch_millis", System.currentTimeMillis())
            .apply()
    }

    // ---- v1.5.0: scheduled batch "仅 Wi-Fi 且充电时" + run log ----
    /**
     * v1.5.0: when on, the scheduled batch requires an unmetered
     * network AND charging (WorkManager UNMETERED + charging
     * constraints; the worker double-checks at runtime). When off,
     * the v1.4.0 rule applies (unmetered-only by default, metered
     * allowed only via "任何网络都可运行").
     */
    fun isScheduledBatchRequireCharging(context: Context): Boolean =
        prefs(context).getBoolean("scheduled_batch_require_charging", false)

    fun setScheduledBatchRequireCharging(context: Context, require: Boolean) {
        prefs(context).edit().putBoolean("scheduled_batch_require_charging", require).apply()
    }

    // ---- v1.7.0: scheduled batch "下次先重试失败的作者" (opt-in, OFF by default) ----
    /**
     * When ON, the next scheduled run re-checks authors that failed
     * transiently FIRST (before the normal due-author pass) — core
     * AuthorFailureHistory.failedFirstOrder. Permanent failures
     * (4xx, bad link) are never retried this way (they fail fast).
     * OFF (default) = v1.6.0 behaviour: due authors in interval order.
     */
    fun isScheduledBatchRetryFailedFirst(context: Context): Boolean =
        prefs(context).getBoolean("scheduled_batch_retry_failed_first", false)

    fun setScheduledBatchRetryFailedFirst(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("scheduled_batch_retry_failed_first", enabled).apply()
    }

    // ---- v1.9.0: failure-alert threshold (Pro) --------------------
    /**
     * v1.9.0: per-author failure-alert threshold — how many
     * CONSECUTIVE failures an author needs before the scheduled
     * batch posts a "连续失败 N 次" alert (v1.8.0 fixed it at 3).
     * GLOBAL, not per-author, by design: one number for every
     * author is simpler to explain, simpler to change, and the
     * per-author case (one flaky author spamming alerts) is already
     * covered by the notification's "知道了" acknowledge, which
     * silences that streak for good. Default 3 (the v1.8.0
     * behaviour); adjustable 2–5 in Pro settings. The worker reads
     * this at run time, so changing it takes effect on the next run.
     */
    fun getFailureAlertThreshold(context: Context): Int =
        prefs(context).getInt("failure_alert_threshold", 3).coerceIn(2, 5)

    fun setFailureAlertThreshold(context: Context, threshold: Int) {
        prefs(context).edit().putInt("failure_alert_threshold", threshold.coerceIn(2, 5)).apply()
    }

    // ---- v1.5.0: Drive delete propagation (opt-in, OFF by default) ----
    /**
     * When ON, the next Drive sync deletes the other side's copy of a
     * file deleted on one side — only after the user confirms the
     * exact list in the sync screen. OFF (default) = v1.4.0 behaviour:
     * deletions are never applied.
     */
    fun isDriveDeletePropagationEnabled(context: Context): Boolean =
        prefs(context).getBoolean("drive_delete_propagation", false)

    fun setDriveDeletePropagationEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("drive_delete_propagation", enabled).apply()
    }

    // ---- v1.5.0: app-card style (remembered across shares) ----
    /** App-card template: DARK (default) / LIGHT / MINIMAL. */
    fun getAppCardStyle(context: Context): String =
        prefs(context).getString("app_card_style", "DARK") ?: "DARK"

    fun setAppCardStyle(context: Context, style: String) {
        prefs(context).edit().putString("app_card_style", style).apply()
    }

    // ---- v1.6.0: proactive update prompts (installed apps) ----
    /**
     * When ON (default), a newly packaged bundle for an already
     * installed app posts a "N 个应用可更新" notification that opens
     * the library's 已安装 tab. When OFF, the updatable count only
     * shows in-app (the v1.5.0 tab badge). Follows the v1.3.0
     * POST_NOTIFICATIONS pattern: denied → in-app only, never a
     * crash or a silent skip.
     */
    fun isUpdatePromptsEnabled(context: Context): Boolean =
        prefs(context).getBoolean("update_prompts_enabled", true)

    fun setUpdatePromptsEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("update_prompts_enabled", enabled).apply()
    }

    /** The one-time "你是批量做应用的？试试专业模式" hint. */
    fun isProHintShown(context: Context): Boolean =
        prefs(context).getBoolean("pro_hint_shown", false)

    fun setProHintShown(context: Context) {
        prefs(context).edit().putBoolean("pro_hint_shown", true).apply()
    }

    // ---- v1.12.0: all-files-access first-run prompt ----------------
    /** The first-run all-files prompt has been shown at least once. */
    fun isAllFilesPromptShown(context: Context): Boolean =
        prefs(context).getBoolean("all_files_prompt_shown", false)

    fun setAllFilesPromptShown(context: Context) {
        prefs(context).edit().putBoolean("all_files_prompt_shown", true).apply()
    }
}
