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
    /** Clock time of each point of [current], and of each finished stroke in [strokeTimes]. Kept for the ink recogniser. */
    private val currentTimes = ArrayList<Long>()
    private var strokeTimes: List<List<Long>> = emptyList()
    private val rawTimes = ArrayList<Long>()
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

    /** Set while the letter has not started yet (no pause or turn seen). Null once it has. */
    private var trimmer: LeadInTrimmer? = null
    /** Set until a pause or turn starts the letter: then the raw path is cut when the finger lifts. */
    private var cutter: LeadInTrimmer? = null
    private val raw = ArrayList<Offset>()
    private var lastRaw = Offset.Zero

    /**
     * The hold fired. The slide from the rail toward the centre is not part of the letter. A pause or a turn
     * past the rail starts the letter live. If none comes, ink starts far from the edge, and when the finger
     * lifts the whole path is cut: its leading straight inward run is dropped before recognising.
     */
    internal fun begin(at: Offset, trimmer: LeadInTrimmer) {
        clear()
        active = true
        fingerDown = true
        this.trimmer = trimmer
        cutter = trimmer
        raw.clear(); raw.add(at)
        rawTimes.clear(); rawTimes.add(clock())
        lastRaw = at
        trimmer.feed(at, clock())
        touch()
    }

    fun down(at: Offset) {
        if (!active) return
        trimmer = null
        cutter = null
        fingerDown = true
        current.clear(); currentTimes.clear()
        addCurrent(at)
        touch()
    }

    fun move(to: Offset) {
        if (!active || !fingerDown) return
        lastRaw = to
        raw.add(to); rawTimes.add(clock())
        if (trimmer != null) { touch(); startIfReady(to); return }
        if (current.isEmpty() || (to - current.last()).getDistance() >= 1.5f) {
            addCurrent(to)
            touch()
        }
    }

    /** Time passing with a still finger: a pause can start the letter without a new move event. */
    fun tick() {
        if (active && fingerDown && trimmer != null) startIfReady(lastRaw)
    }

    private fun startIfReady(at: Offset) {
        val t = trimmer ?: return
        val start = t.feed(at, clock())
        if (start != null) {
            trimmer = null; cutter = null
            addCurrent(start)
            if (start != at) addCurrent(at)
        } else if (t.farEnough(at)) {
            // Live ink only. The cut on lift decides what really counts.
            trimmer = null
            addCurrent(at)
        }
    }

    fun up() {
        if (!active || !fingerDown) return
        fingerDown = false
        trimmer = null
        val cut = cutter
        cutter = null
        val stroke = if (cut != null) cut.withoutLeadIn(raw) else current.toList()
        if (stroke.size >= 2) {
            strokeTimes = strokeTimes + listOf(if (cut != null) rawTimes.takeLast(stroke.size) else currentTimes.toList())
            strokes = strokes + listOf(stroke)
            liftCount++
        }
        current.clear(); currentTimes.clear()
        raw.clear(); rawTimes.clear()
        touch()
    }
    /** Forget the drawing but stay in draw mode. */
    fun clear() {
        strokes = emptyList()
        strokeTimes = emptyList()
        current.clear(); currentTimes.clear()
    }

    private fun addCurrent(p: Offset) {
        current.add(p)
        currentTimes.add(clock())
    }

    /** The finished strokes with the time of every point: what the ink recogniser reads. */
    fun inkStrokes(): List<List<InkPoint>> = strokes.mapIndexed { i, s ->
        val t = strokeTimes.getOrNull(i)
        s.mapIndexed { j, p -> InkPoint(p.x, p.y, t?.getOrNull(j) ?: 0L) }
    }

    /** Something is still working on the result: do not let the idle timer close draw mode. */
    fun keepAlive() = touch()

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
