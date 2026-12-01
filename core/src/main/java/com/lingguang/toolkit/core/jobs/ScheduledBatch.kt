package com.lingguang.toolkit.core.jobs

/**
 * Scheduled nightly batch (v1.4.0, Pro) — pure decision logic, no
 * Android APIs, so the scheduling + summary rules are unit-testable.
 *
 * The user picks a time of day (default 02:00). A WorkManager
 * periodic worker fires daily at that time and, for each followed
 * author, re-checks the profile (same Recheck rule as the interval
 * re-check), extracts any new apps, packages them with the active
 * preset, and posts ONE summary notification ("X 个新应用，Y 个已
 * 打包，Z 个失败"). The worker itself lives in the app module
 * (ScheduledBatchWorker); this object holds the decisions it applies:
 *
 * - [dueAuthors]: only authors whose last check is older than their
 *   own re-check interval are due — the nightly batch respects the
 *   same per-author interval the 15-min re-check uses, instead of
 *   hammering every author every night.
 * - [shouldRun]: the batch needs the feature enabled, and (by
 *   default) an unmetered network — it must NOT run on metered data
 *   unless the user explicitly allows it.
 * - [initialDelayMillis]: milliseconds from [nowMillis] until the
 *   next occurrence of [hour]:[minute] (tomorrow when today's time
 *   already passed).
 * - [formatSummary]: the one-line summary the notification carries.
 */
object ScheduledBatch {

    data class AuthorDue(
        val token: String,
        val lastCheckMillis: Long,
        /** This author's re-check interval, minutes (≥15). */
        val intervalMinutes: Int,
    )

    /** Authors due for a re-check right now (last check older than their interval). */
    fun dueAuthors(authors: List<AuthorDue>, nowMillis: Long): List<AuthorDue> =
        authors.filter { author ->
            val interval = author.intervalMinutes.coerceIn(15, 1440)
            nowMillis - author.lastCheckMillis >= interval * 60_000L
        }

    /**
     * May the batch run right now? Disabled → no. Metered network
     * with the unmetered requirement on (the default) → no.
     * v1.5.0: an optional "仅 Wi-Fi 且充电时" requirement — when it is
     * on, the run also needs the phone to be charging.
     */
    fun shouldRun(enabled: Boolean, metered: Boolean, requireUnmetered: Boolean): Boolean =
        shouldRun(enabled, metered, requireUnmetered, charging = true, requireCharging = false)

    fun shouldRun(
        enabled: Boolean,
        metered: Boolean,
        requireUnmetered: Boolean,
        charging: Boolean,
        requireCharging: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (requireUnmetered && metered) return false
        if (requireCharging && !charging) return false
        return true
    }

    /** Milliseconds from [nowMillis] until the next [hour]:[minute] (local wall clock). */
    fun initialDelayMillis(nowMillis: Long, hour: Int, minute: Int): Long {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val cal = java.util.Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(java.util.Calendar.HOUR_OF_DAY, h)
            set(java.util.Calendar.MINUTE, m)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis - nowMillis
    }

    fun timeLabel(hour: Int, minute: Int): String =
        "%02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    /** The one summary line: "X 个新应用，Y 个已打包，Z 个失败". */
    fun formatSummary(newApps: Int, packaged: Int, failed: Int): String =
        "${newApps} 个新应用，${packaged} 个已打包，${failed} 个失败"

    /** Human summary for the case where nothing new appeared. */
    fun formatSummaryEmpty(checkedAuthors: Int): String =
        "已检查 $checkedAuthors 位作者，没有新应用"
}
