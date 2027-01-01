package com.galaxyrio.gracelauncher.ui.draw

import androidx.compose.ui.geometry.Offset

/** A hold is broken only when the finger leaves a circle this many touch slops wide; a real thumb jitters more than one slop. */
internal const val HoldToleranceFactor = 3f

internal fun holdBroken(holdOrigin: Offset, position: Offset, touchSlop: Float): Boolean =
    (position - holdOrigin).getDistance() > touchSlop * HoldToleranceFactor

/**
 * Decides where the letter starts after a hold on a screen edge rail. The finger then slides from the rail
 * toward the centre, and that slide is not part of the letter. Recording starts at the first of:
 * a pause ([pauseMs], nearly still) or a turn away from the inward slide, both only once the finger is
 * past [railPx] from the edge; or, as a fallback, [fallbackFraction] of the screen width in from the edge.
 * Pure Kotlin. Times come from the caller, so a still finger needs a periodic [feed] of its last point.
 */
internal class LeadInTrimmer(
    private val fromRight: Boolean,
    private val screenWidth: Float,
    private val railPx: Float,
    private val stillPx: Float,
    private val turnStepPx: Float,
    private val pauseMs: Long = 120L,
    private val fallbackFraction: Float = 0.25f,
    private val turnCos: Float = 0.3f,
) {
    private var origin: Offset? = null
    private var offRail = false
    private var pauseAnchor = Offset.Zero
    private var pauseSince = 0L
    private var segStart = Offset.Zero
    /** Points since [segStart], to find the corner of a turn. */
    private val recent = ArrayList<Offset>()
    private var lead: Offset? = null

    private fun inward(p: Offset) = if (fromRight) screenWidth - p.x else p.x

    /** Returns the point where the letter starts once it is known, else null. Call again with the same point to let time pass. */
    fun feed(p: Offset, nowMs: Long): Offset? {
        val start = origin ?: run { origin = p; return null }
        val d = inward(p)
        if (d >= screenWidth * fallbackFraction) return p
        if (!offRail) {
            if (d <= railPx) return null
            offRail = true
            pauseAnchor = p; pauseSince = nowMs
            segStart = p
            recent.clear(); recent.add(p)
            lead = unit(p - start)
            return null
        }
        if ((p - pauseAnchor).getDistance() > stillPx) { pauseAnchor = p; pauseSince = nowMs }
        else if (nowMs - pauseSince >= pauseMs) return pauseAnchor
        recent.add(p)
        val v = p - segStart
        if (v.getDistance() >= turnStepPx) {
            val u = unit(v)
            val l = lead
            if (l != null && u != null && u.x * l.x + u.y * l.y < turnCos) {
                // The corner is the point that got furthest along the slide.
                return recent.maxBy { (it - segStart).let { d -> d.x * l.x + d.y * l.y } }
            }
            // Only a clearly straight step moves the reference. A bent step keeps growing the chord, so a turn
            // that starts gently is still caught once it is clear.
            if (u != null && (l == null || u.x * l.x + u.y * l.y > SameWay)) {
                lead = u
                segStart = p
                recent.clear(); recent.add(p)
            }
        }
        return null
    }

    private companion object { const val SameWay = 0.9f }

    private fun unit(v: Offset): Offset? = v.getDistance().takeIf { it > 0f }?.let { v / it }
}
