package com.lingguang.toolkit.core

import com.lingguang.toolkit.core.jobs.JobQueue
import com.lingguang.toolkit.core.jobs.PackagingPreset
import com.lingguang.toolkit.core.apk.ApkPackager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JobQueueTest {

    private fun spec(label: String, kind: JobQueue.Kind) = JobQueue.JobSpec(label, kind, "input-$label")

    @Test
    fun `extract parallelism caps at two running extracts`() {
        val q = JobQueue()
        val a = q.enqueue(spec("a", JobQueue.Kind.EXTRACT))
        val b = q.enqueue(spec("b", JobQueue.Kind.EXTRACT))
        val c = q.enqueue(spec("c", JobQueue.Kind.EXTRACT))
        q.markRunning(a.id, 1000)
        q.markRunning(b.id, 1000)
        // Third extract must wait while two run.
        assertEquals(null, q.nextToRun())
        q.markDone(a.id, 2000)
        assertEquals(c.id, q.nextToRun()?.id)
    }

    @Test
    fun `package jobs serialize while extracts run alongside`() {
        val q = JobQueue()
        val p1 = q.enqueue(spec("p1", JobQueue.Kind.PACKAGE))
        val p2 = q.enqueue(spec("p2", JobQueue.Kind.PACKAGE))
        val e = q.enqueue(spec("e", JobQueue.Kind.EXTRACT))
        q.markRunning(p1.id, 1000)
        // p2 must wait for p1 even though no extract is running.
        assertEquals(e.id, q.nextToRun()?.id)
        q.markDone(p1.id, 2000)
        assertEquals(p2.id, q.nextToRun()?.id)
    }

    @Test
    fun `pause resume cancel retry transitions`() {
        val q = JobQueue()
        val job = q.enqueue(spec("x", JobQueue.Kind.EXTRACT))
        assertTrue(q.pause(job.id))
        assertEquals(JobQueue.State.PAUSED, q.find(job.id)!!.state)
        assertEquals(null, q.nextToRun())
        assertTrue(q.resume(job.id))
        assertEquals(JobQueue.State.QUEUED, q.find(job.id)!!.state)
        q.markRunning(job.id, 1000)
        q.markFailed(job.id, 2000, "network down")
        assertEquals("network down", q.find(job.id)!!.error)
        assertTrue(q.retry(job.id))
        assertEquals(JobQueue.State.QUEUED, q.find(job.id)!!.state)
        assertEquals(null, q.find(job.id)!!.error)
        assertTrue(q.cancel(job.id))
        assertEquals(JobQueue.State.CANCELLED, q.find(job.id)!!.state)
        assertFalse(q.retry(job.id)) // only FAILED retries
    }

    @Test
    fun `pauseAll blocks dispatch and resumeAll unblocks`() {
        val q = JobQueue()
        q.enqueue(spec("x", JobQueue.Kind.EXTRACT))
        q.pauseAll()
        assertTrue(q.isQueuePaused())
        assertEquals(null, q.nextToRun())
        q.resumeAll()
        assertTrue(q.nextToRun() != null)
    }

    @Test
    fun `summary counts and formats the batch report`() {
        val q = JobQueue()
        val a = q.enqueue(spec("ok-app", JobQueue.Kind.EXTRACT))
        val b = q.enqueue(spec("bad-app", JobQueue.Kind.EXTRACT))
        val c = q.enqueue(spec("skip-app", JobQueue.Kind.PACKAGE))
        q.markRunning(a.id, 1000); q.markDone(a.id, 5000, outputBytes = 2048)
        q.markRunning(b.id, 1000); q.markFailed(b.id, 3000, "提取失败：HTTP 404")
        q.cancel(c.id)
        val s = q.summary()
        assertEquals(3, s.total)
        assertEquals(1, s.succeeded)
        assertEquals(1, s.failed)
        assertEquals(1, s.cancelled)
        assertEquals(2048L, s.totalBytes)
        assertEquals(6000L, s.totalMillis)
        val text = s.format()
        assertTrue(text.contains("成功 1 / 失败 1 / 取消 1 / 共 3"))
        assertTrue(text.contains("bad-app：提取失败：HTTP 404"))
        println(text)
    }
}

class PresetsTest {

    @Test
    fun `defaults cover the three named presets`() {
        val names = PackagingPreset.DEFAULTS.map { it.name }
        assertTrue(names.contains("默认"))
        assertTrue(names.contains("高兼容"))
        assertTrue(names.contains("最新 Target"))
        assertEquals(28, PackagingPreset.DEFAULTS.first { it.name == "默认" }.targetSdk)
        assertEquals(36, PackagingPreset.DEFAULTS.first { it.name == "最新 Target" }.targetSdk)
    }

    @Test
    fun `encode decode round-trips including orientation`() {
        val presets = listOf(
            PackagingPreset("横屏高版", 35, ApkPackager.Orientation.LANDSCAPE,
                iconChoice = "CUSTOM", packagePrefix = "com.mine"),
            PackagingPreset.DEFAULTS[0],
        )
        val decoded = PackagingPreset.decodeList(PackagingPreset.encodeList(presets))
        assertEquals(presets, decoded)
    }

    @Test
    fun `blank or corrupt stored json falls back to defaults`() {
        assertEquals(PackagingPreset.DEFAULTS, PackagingPreset.decodeList(""))
        assertEquals(PackagingPreset.DEFAULTS, PackagingPreset.decodeList("not json"))
    }
}
