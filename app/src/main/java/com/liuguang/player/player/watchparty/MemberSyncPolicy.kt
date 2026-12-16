package com.liuguang.player.player.watchparty

import kotlin.math.abs

data class MemberSyncInput(
    val remoteItemId: String,
    val remotePositionSec: Double,
    val remotePaused: Boolean,
    val remoteSpeed: Double,
    val remoteAgeMs: Long,
    val stateReceivedAtMs: Long,
    val nowMs: Long,
    val localItemId: String,
    val localPositionSec: Double,
    val localPaused: Boolean,
    val localSpeed: Double,
    val firstFrameRendered: Boolean,
    val isBuffering: Boolean,
    val lastSeekAtMs: Long,
)

data class MemberSyncAction(
    val switchToItemId: String? = null,
    val targetPositionSec: Double = 0.0,
    val setPaused: Boolean? = null,
    val setSpeed: Double? = null,
    val seekToSec: Double? = null,
)

/**
 * Pure policy deciding how a watch-party member should follow the host's state.
 * Priority: item switch > pause/speed alignment > drift seek (> 2.0s, 3s cooldown, suppressed while buffering/pre-first-frame).
 */
object MemberSyncPolicy {
    const val SEEK_DRIFT_THRESHOLD_SEC = 2.0
    const val SEEK_COOLDOWN_MS = 3_000L
    const val SPEED_EPSILON = 0.01

    fun computeExpectedPositionSec(
        remotePositionSec: Double,
        remotePaused: Boolean,
        remoteSpeed: Double,
        remoteAgeMs: Long,
        stateReceivedAtMs: Long,
        nowMs: Long,
    ): Double {
        val basePos = if (remotePositionSec.isFinite()) remotePositionSec.coerceAtLeast(0.0) else 0.0
        if (remotePaused) return basePos
        val speed = if (remoteSpeed.isFinite() && remoteSpeed > 0.0) remoteSpeed else 1.0
        val localElapsedMs = (nowMs - stateReceivedAtMs).coerceAtLeast(0L)
        val totalElapsedSec = (localElapsedMs + remoteAgeMs.coerceAtLeast(0L)) / 1000.0
        return (basePos + totalElapsedSec * speed).coerceAtLeast(0.0)
    }

    fun evaluate(input: MemberSyncInput): MemberSyncAction {
        val expectedPos = computeExpectedPositionSec(
            remotePositionSec = input.remotePositionSec,
            remotePaused = input.remotePaused,
            remoteSpeed = input.remoteSpeed,
            remoteAgeMs = input.remoteAgeMs,
            stateReceivedAtMs = input.stateReceivedAtMs,
            nowMs = input.nowMs,
        )

        // 1. Item switch has highest priority
        if (input.remoteItemId.isNotBlank() && input.remoteItemId != input.localItemId) {
            return MemberSyncAction(
                switchToItemId = input.remoteItemId,
                targetPositionSec = expectedPos,
                setPaused = input.remotePaused,
                setSpeed = input.remoteSpeed,
                seekToSec = null,
            )
        }

        // 2. Pause & speed follow host
        val pauseChange = if (input.remotePaused != input.localPaused) input.remotePaused else null
        val speedChange = if (abs(input.remoteSpeed - input.localSpeed) > SPEED_EPSILON) {
            input.remoteSpeed
        } else {
            null
        }

        // 3. Position drift correction
        val canSeek = input.firstFrameRendered &&
            !input.isBuffering &&
            (input.lastSeekAtMs <= 0L || (input.nowMs - input.lastSeekAtMs) >= SEEK_COOLDOWN_MS)

        val seekTarget = if (canSeek && abs(input.localPositionSec - expectedPos) > SEEK_DRIFT_THRESHOLD_SEC) {
            expectedPos
        } else {
            null
        }

        return MemberSyncAction(
            switchToItemId = null,
            targetPositionSec = expectedPos,
            setPaused = pauseChange,
            setSpeed = speedChange,
            seekToSec = seekTarget,
        )
    }
}
