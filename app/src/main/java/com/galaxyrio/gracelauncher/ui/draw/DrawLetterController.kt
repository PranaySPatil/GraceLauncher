package com.galaxyrio.gracelauncher.ui.draw

import android.os.SystemClock
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/**
 * Draw-to-jump state shared by the alphabet rail (which starts it on a long press and keeps
 * feeding it the same touch) and [DrawLetterOverlay] (which owns later touches and recognition).
 * Every point is in root coordinates.
 */
@Stable
class DrawLetterController {
    var active by mutableStateOf(false)
        private set
    /** 0 = normal screen, 1 = fully blurred. Written by the overlay's animation, read in the draw phase. */
    var progress by mutableFloatStateOf(0f)
    var fingerDown by mutableStateOf(false)
        private set
    /** Finished strokes of the letter being drawn. */
    var strokes by mutableStateOf<List<List<Offset>>>(emptyList())
        private set
    val current = mutableStateListOf<Offset>()
    /** Counts lifts, so the overlay can time the multistroke wait. */
    var liftCount by mutableIntStateOf(0)
        private set
    /** Counts low-confidence results, so the overlay can flash "Try again". */
    var retryCount by mutableIntStateOf(0)
        private set
    @Volatile var lastActivity = 0L
        private set

    /** The long-press anchor. Points inside [leadInPx] of it are dropped so the trip off the rail is not part of the letter. */
    private var anchor: Offset? = null
    private var leadInPx = 0f

    fun begin(at: Offset, leadInPx: Float) {
        clear()
        active = true
        fingerDown = true
        anchor = at
        this.leadInPx = leadInPx
        touch()
    }

    fun down(at: Offset) {
        if (!active) return
        anchor = null
        fingerDown = true
        current.clear()
        current.add(at)
        touch()
    }

    fun move(to: Offset) {
        if (!active || !fingerDown) return
        val origin = anchor
        if (origin != null) {
            if ((to - origin).getDistance() < leadInPx) return
            anchor = null
            current.add(to)
            touch()
            return
        }
        if (current.isEmpty() || (to - current.last()).getDistance() >= 1.5f) {
            current.add(to)
            touch()
        }
    }

    fun up() {
        if (!active || !fingerDown) return
        fingerDown = false
        anchor = null
        if (current.size >= 2) {
            strokes = strokes + listOf(current.toList())
            liftCount++
        }
        current.clear()
        touch()
    }

    /** Forget the drawing but stay in draw mode. */
    fun clear() {
        strokes = emptyList()
        current.clear()
    }

    fun retry() {
        clear()
        retryCount++
        touch()
    }

    fun end() {
        active = false
        fingerDown = false
        anchor = null
        clear()
    }

    val hasInk: Boolean get() = strokes.isNotEmpty() || current.isNotEmpty()

    private fun touch() {
        lastActivity = SystemClock.uptimeMillis()
    }
}
