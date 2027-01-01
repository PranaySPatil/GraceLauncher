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
/** Where the app list stood before a hold, so a draw that does not jump can put it back. */
data class ListPosition(val index: Int, val offset: Int, val drawerOpen: Boolean, val selectedLetter: String?)

@Stable
class DrawLetterController(private val clock: () -> Long = SystemClock::uptimeMillis) {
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

    /** Set by the screen: read the list position at touch down, and put it back. */
    var readPosition: (() -> ListPosition)? = null
    var restorePosition: ((ListPosition) -> Unit)? = null
    private var saved: ListPosition? = null

    /**
     * Called by the rail at every touch down, before the rail scrubs the list to the letter under
     * the finger. Only a hold that turns into draw mode uses it.
     */
    fun armed() {
        if (!active) saved = readPosition?.invoke()
    }

    /** Set while the lead-in from the rail is being ignored. Null once the letter has started. */
    private var trimmer: LeadInTrimmer? = null
    private var lastRaw = Offset.Zero

    /**
     * The hold fired. Points are ignored (they do not show and do not count) until [trimmer] says the
     * letter has started, so the slide from the rail toward the centre is not part of the letter.
     */
    internal fun begin(at: Offset, trimmer: LeadInTrimmer) {
        clear()
        active = true
        fingerDown = true
        this.trimmer = trimmer
        lastRaw = at
        trimmer.feed(at, clock())
        touch()
    }

    fun down(at: Offset) {
        if (!active) return
        trimmer = null
        fingerDown = true
        current.clear()
        current.add(at)
        touch()
    }

    fun move(to: Offset) {
        if (!active || !fingerDown) return
        lastRaw = to
        if (trimmer != null) { touch(); startIfReady(to); return }
        if (current.isEmpty() || (to - current.last()).getDistance() >= 1.5f) {
            current.add(to)
            touch()
        }
    }

    /** Time passing with a still finger: a pause can start the letter without a new move event. */
    fun tick() {
        if (active && fingerDown && trimmer != null) startIfReady(lastRaw)
    }

    private fun startIfReady(raw: Offset) {
        val start = trimmer?.feed(raw, clock()) ?: return
        trimmer = null
        current.add(start)
        if (start != raw) current.add(raw)
    }
    fun up() {
        if (!active || !fingerDown) return
        fingerDown = false
        trimmer = null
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

    /**
     * Leave draw mode. Unless a letter was [jumped] to, put the list back where it was at touch down,
     * whatever ended the draw (low confidence then idle, back, the setting turned off).
     */
    fun end(jumped: Boolean = false) {
        val position = saved
        saved = null
        if (active && !jumped && position != null) restorePosition?.invoke(position)
        active = false
        fingerDown = false
        trimmer = null
        clear()
    }

    val hasInk: Boolean get() = strokes.isNotEmpty() || current.isNotEmpty()

    private fun touch() {
        lastActivity = clock()
    }
}
