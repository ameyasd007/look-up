package com.lookup.app.feature.sky

import com.lookup.app.core.model.SkyObject

data class SkyHistoryFrame(
    val timestampMs: Long,
    val objects: List<SkyObject>,
)

/**
 * 15-minute rolling local ring buffer for Sky Rewind ("What just flew over my roof?").
 * Captures snapshots every 5 seconds (up to 180 frames = 15 minutes).
 */
class SkyRewindBuffer(
    private val sampleIntervalMs: Long = 5_000L,
    private val maxFrames: Int = 180,
) {
    private val frames = ArrayDeque<SkyHistoryFrame>()
    private var lastCapturedMs: Long = 0L

    @Synchronized
    fun record(nowMs: Long, objects: List<SkyObject>) {
        if (nowMs - lastCapturedMs < sampleIntervalMs) return
        lastCapturedMs = nowMs
        frames.addLast(SkyHistoryFrame(nowMs, objects))
        while (frames.size > maxFrames) {
            frames.removeFirst()
        }
    }

    @Synchronized
    fun availableMinutes(): Int {
        if (frames.size < 2) return 0
        val spanMs = (frames.last().timestampMs - frames.first().timestampMs).coerceAtLeast(0L)
        return (spanMs / 60_000L).toInt()
    }

    @Synchronized
    fun frameAtOffsetSeconds(nowMs: Long, offsetSecondsBack: Int): SkyHistoryFrame? {
        if (frames.isEmpty()) return null
        val targetMs = nowMs - offsetSecondsBack * 1000L
        return frames.minByOrNull { kotlin.math.abs(it.timestampMs - targetMs) }
    }

    @Synchronized
    fun clear() {
        frames.clear()
        lastCapturedMs = 0L
    }
}
