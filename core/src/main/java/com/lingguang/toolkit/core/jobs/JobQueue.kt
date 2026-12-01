package com.lingguang.toolkit.core.jobs

/**
 * The real batch job queue (v1.2.0) — pure state machine, no Android
 * APIs, so it is unit-testable. The app's foreground service
 * (BatchService) owns one instance and drives it: it pulls the next
 * QUEUED job, runs it, and reports progress back through [JobRecord].
 * The queue itself never does I/O; it only decides what runs next and
 * what may be paused, resumed, cancelled or retried.
 *
 * Parallelism policy (enforced by the service, recorded here): extract
 * jobs may run up to [MAX_PARALLEL_EXTRACTS] at once (each internally
 * parallelises downloads); package jobs are serialised (one at a time)
 * because signing + zip writing share the output dir.
 */
class JobQueue {
    companion object {
        const val MAX_PARALLEL_EXTRACTS = 2
    }

    enum class Kind { EXTRACT, PACKAGE, EXTRACT_AND_PACKAGE, PROFILE_EXTRACT, PROFILE_PACKAGE }

    enum class State { QUEUED, RUNNING, PAUSED, DONE, FAILED, CANCELLED }

    data class JobSpec(
        /** Human label shown in the queue (app name or profile name). */
        val label: String,
        val kind: Kind,
        /** Clean share URL / token the job works on. */
        val input: String,
        /** Packaging preset name to apply (null = defaults). */
        val presetName: String? = null,
        /**
         * v1.3.0: per-job packaging overrides (update flow + Pro
         * package-name editing). Null = derive from the preset +
         * bundle as before. The service re-validates the package name
         * before use; an invalid override fails the job, it never
         * silently falls back to a different package.
         */
        val packageNameOverride: String? = null,
        val versionCodeOverride: Int? = null,
    )

    data class JobRecord(
        val id: String,
        val spec: JobSpec,
        var state: State = State.QUEUED,
        var progress: String = "",
        var detail: String = "",
        var error: String? = null,
        var startedMillis: Long? = null,
        var finishedMillis: Long? = null,
        var outputBytes: Long = 0,
        /** Bundle dir this job extracted (for the result card). */
        var bundleDir: String = "",
        /** Published APK/ZIP path (file path or content Uri string). */
        var outputPath: String = "",
    ) {
        val durationMillis: Long?
            get() = if (startedMillis != null && finishedMillis != null) {
                finishedMillis!! - startedMillis!!
            } else null
        val isActive: Boolean get() = state == State.QUEUED || state == State.RUNNING || state == State.PAUSED
    }

    data class Summary(
        val total: Int,
        val succeeded: Int,
        val failed: Int,
        val cancelled: Int,
        val totalMillis: Long,
        val totalBytes: Long,
        val failures: List<Pair<String, String>>,
    ) {
        /** Exportable plain-text report (shareable from the app). */
        fun format(): String = buildString {
            appendLine("批量任务汇总")
            appendLine("成功 $succeeded / 失败 $failed / 取消 $cancelled / 共 $total")
            appendLine("总耗时 ${totalMillis / 1000} 秒，总大小 ${totalBytes / 1024} KB")
            if (failures.isNotEmpty()) {
                appendLine("失败明细：")
                failures.forEach { (label, reason) -> appendLine("- $label：$reason") }
            }
        }
    }

    private val jobs = ArrayList<JobRecord>()
    private var idSeq = 0
    private var queuePaused = false

    @Synchronized
    fun enqueue(spec: JobSpec): JobRecord {
        val rec = JobRecord(id = "job-${++idSeq}", spec = spec)
        jobs.add(rec)
        return rec
    }

    @Synchronized
    fun all(): List<JobRecord> = jobs.toList()

    @Synchronized
    fun find(id: String): JobRecord? = jobs.firstOrNull { it.id == id }

    /** Next job the service may start (respects the parallelism policy). */
    @Synchronized
    fun nextToRun(): JobRecord? {
        if (queuePaused) return null
        val runningExtracts = jobs.count { it.state == State.RUNNING && it.spec.kind != Kind.PACKAGE }
        val runningPackage = jobs.any { it.state == State.RUNNING && it.spec.kind == Kind.PACKAGE }
        return jobs.firstOrNull { rec ->
            rec.state == State.QUEUED && when (rec.spec.kind) {
                Kind.PACKAGE -> !runningPackage
                else -> runningExtracts < MAX_PARALLEL_EXTRACTS
            }
        }
    }

    @Synchronized
    fun markRunning(id: String, nowMillis: Long) {
        find(id)?.let { it.state = State.RUNNING; it.startedMillis = nowMillis }
    }

    @Synchronized
    fun markDone(id: String, nowMillis: Long, outputBytes: Long = 0, detail: String = "") {
        find(id)?.let {
            it.state = State.DONE; it.finishedMillis = nowMillis
            it.outputBytes = outputBytes; it.detail = detail
        }
    }

    @Synchronized
    fun markFailed(id: String, nowMillis: Long, error: String) {
        find(id)?.let {
            it.state = State.FAILED; it.finishedMillis = nowMillis; it.error = error
        }
    }

    @Synchronized
    fun updateProgress(id: String, progress: String) {
        find(id)?.let { it.progress = progress }
    }

    /** Pause one job: a QUEUED job waits; a RUNNING job is asked to stop
     * at its next phase boundary (the service checks [isPaused]). */
    @Synchronized
    fun pause(id: String): Boolean {
        val rec = find(id) ?: return false
        if (rec.state == State.QUEUED || rec.state == State.RUNNING) {
            rec.state = State.PAUSED
            return true
        }
        return false
    }

    @Synchronized
    fun resume(id: String): Boolean {
        val rec = find(id) ?: return false
        if (rec.state == State.PAUSED) {
            rec.state = State.QUEUED
            return true
        }
        return false
    }

    @Synchronized
    fun cancel(id: String): Boolean {
        val rec = find(id) ?: return false
        if (rec.isActive) {
            rec.state = State.CANCELLED
            if (rec.finishedMillis == null) {
                rec.finishedMillis = System.currentTimeMillis()
            }
            return true
        }
        return false
    }

    /** A failed job goes back to the end of the queue (keeps its id). */
    @Synchronized
    fun retry(id: String): Boolean {
        val rec = find(id) ?: return false
        if (rec.state != State.FAILED) return false
        rec.state = State.QUEUED
        rec.error = null
        rec.startedMillis = null
        rec.finishedMillis = null
        jobs.remove(rec)
        jobs.add(rec)
        return true
    }

    @Synchronized
    fun pauseAll() {
        queuePaused = true
    }

    @Synchronized
    fun resumeAll() {
        queuePaused = false
    }

    @Synchronized
    fun isQueuePaused(): Boolean = queuePaused

    /** True when the service must stop a RUNNING job at the next boundary. */
    @Synchronized
    fun isPaused(id: String): Boolean =
        queuePaused || find(id)?.state == State.PAUSED

    @Synchronized
    fun isCancelled(id: String): Boolean = find(id)?.state == State.CANCELLED

    @Synchronized
    fun summary(): Summary {
        val done = jobs.filter { it.state == State.DONE }
        val failed = jobs.filter { it.state == State.FAILED }
        val cancelled = jobs.filter { it.state == State.CANCELLED }
        val totalMillis = jobs.mapNotNull { it.durationMillis }.sum()
        return Summary(
            total = jobs.size,
            succeeded = done.size,
            failed = failed.size,
            cancelled = cancelled.size,
            totalMillis = totalMillis,
            totalBytes = jobs.sumOf { it.outputBytes },
            failures = failed.map { it.spec.label to (it.error ?: "未知错误") },
        )
    }

    @Synchronized
    fun hasActive(): Boolean = jobs.any { it.isActive }
}
