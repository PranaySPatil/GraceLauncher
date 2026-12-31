package com.galaxyrio.gracelauncher.ui.draw

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A touch sample in any consistent unit (pixels); y grows downward like the screen. */
data class StrokePoint(val x: Float, val y: Float)

data class LetterMatch(val letter: Char?, val confidence: Float)

/**
 * Offline multistroke recogniser using the $P point-cloud method (Vatavu, Anthony, Wobbrock 2012).
 * Strokes are merged into one cloud, so stroke order, direction and count do not matter.
 * Pure Kotlin, so JUnit can run it without Android.
 */
object LetterRecognizer {
    /** Points per cloud, as recommended by $P. */
    internal const val CloudSize = 32
    /** Below this longest side (same unit as the input) the drawing is too small to trust. */
    const val DefaultMinSize = 48f
    /** A match at or above this confidence is accepted by the overlay. */
    const val ConfidentThreshold = 0.5f
    /** Average point distance, in units of the drawing's longest side, at which quality reaches zero. */
    private const val WorstDistance = 0.2f

    private class Template(val letter: Char, val cloud: List<StrokePoint>)

    private val templates: List<Template> by lazy {
        LetterTemplates.all.map { Template(it.letter, normalize(it.strokes)) }
    }

    fun recognize(strokes: List<List<StrokePoint>>, minSize: Float = DefaultMinSize): LetterMatch {
        val usable = strokes.filter { it.size >= 2 }
        val pointCount = usable.sumOf { it.size }
        if (usable.isEmpty() || pointCount < 3 || usable.size > 4) return LetterMatch(null, 0f)
        val all = usable.flatten()
        val size = max(all.maxOf { it.x } - all.minOf { it.x }, all.maxOf { it.y } - all.minOf { it.y })
        if (size < minSize) return LetterMatch(null, 0f)
        if (pathLength(usable) < size * 0.6f) return LetterMatch(null, 0f)

        val cloud = normalize(usable)
        val best = HashMap<Char, Float>()
        for (t in templates) {
            val d = min(cloudDistance(cloud, t.cloud), cloudDistance(t.cloud, cloud))
            if (d < (best[t.letter] ?: Float.MAX_VALUE)) best[t.letter] = d
        }
        val ranked = best.entries.sortedBy { it.value }
        val first = ranked[0]
        val second = ranked.getOrNull(1)?.value ?: Float.MAX_VALUE
        val quality = (1f - first.value / WorstDistance).coerceIn(0f, 1f)
        // Lookalikes (O/Q, I/T, E/F) lose confidence when the runner-up is nearly as close.
        val gap = if (second == Float.MAX_VALUE || second <= 0f) 1f else ((second - first.value) / second).coerceIn(0f, 1f)
        val distinct = 0.5f + 0.5f * (gap / AmbiguityGap).coerceAtMost(1f)
        return LetterMatch(first.key, quality * distinct)
    }

    private const val AmbiguityGap = 0.15f
    private const val MinSideRatio = 0.2f

    private fun pathLength(strokes: List<List<StrokePoint>>): Float {
        var total = 0f
        for (s in strokes) for (i in 1 until s.size) total += dist(s[i - 1], s[i])
        return total
    }

    private fun dist(a: StrokePoint, b: StrokePoint) = hypot(a.x - b.x, a.y - b.y)

    /**
     * Resample to [CloudSize] points along the strokes and fit the drawing to a unit box, so a narrow
     * hand-drawn E matches a square template. A side shorter than [MinSideRatio] of the longer one is
     * not stretched, which keeps I and a plain line thin. Then centre on the centroid.
     */
    internal fun normalize(strokes: List<List<StrokePoint>>): List<StrokePoint> {
        val resampled = resample(strokes)
        val minX = resampled.minOf { it.x }; val maxX = resampled.maxOf { it.x }
        val minY = resampled.minOf { it.y }; val maxY = resampled.maxOf { it.y }
        val longest = max(maxX - minX, maxY - minY).coerceAtLeast(1e-6f)
        val scaleX = max(maxX - minX, longest * MinSideRatio)
        val scaleY = max(maxY - minY, longest * MinSideRatio)
        val scaled = resampled.map { StrokePoint((it.x - minX) / scaleX, (it.y - minY) / scaleY) }
        val cx = scaled.sumOf { it.x.toDouble() }.toFloat() / scaled.size
        val cy = scaled.sumOf { it.y.toDouble() }.toFloat() / scaled.size
        return scaled.map { StrokePoint(it.x - cx, it.y - cy) }
    }

    /** Walks each stroke separately, so the gap between two strokes adds no length and no points. */
    private fun resample(strokes: List<List<StrokePoint>>): List<StrokePoint> {
        val step = pathLength(strokes) / (CloudSize - 1)
        val out = ArrayList<StrokePoint>(CloudSize)
        if (step <= 0f) return List(CloudSize) { strokes[0][0] }
        var carried = 0f
        for (stroke in strokes) {
            if (stroke.isEmpty()) continue
            if (carried == 0f) out.add(stroke[0])
            var prev = stroke[0]
            var i = 1
            while (i < stroke.size) {
                val cur = stroke[i]
                val d = dist(prev, cur)
                if (d > 0f && carried + d >= step) {
                    val t = (step - carried) / d
                    val p = StrokePoint(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                    out.add(p)
                    prev = p
                    carried = 0f
                } else {
                    carried += d
                    prev = cur
                    i++
                }
            }
        }
        while (out.size < CloudSize) out.add(strokes.last().last())
        return out.take(CloudSize)
    }

    /** Greedy weighted nearest-point matching, normalised to the mean point distance. */
    private fun cloudDistance(a: List<StrokePoint>, b: List<StrokePoint>): Float {
        val n = a.size
        val step = sqrt(n.toFloat()).toInt()
        var best = Float.MAX_VALUE
        var start = 0
        while (start < n) {
            best = min(best, min(greedy(a, b, start), greedy(b, a, start)))
            start += step
        }
        return best
    }

    private fun greedy(a: List<StrokePoint>, b: List<StrokePoint>, start: Int): Float {
        val n = a.size
        val matched = BooleanArray(n)
        var sum = 0f
        var weightSum = 0f
        var i = start
        var count = 0
        do {
            var index = -1
            var min = Float.MAX_VALUE
            for (j in 0 until n) if (!matched[j]) {
                val d = dist(a[i], b[j])
                if (d < min) { min = d; index = j }
            }
            matched[index] = true
            val weight = 1f - count.toFloat() / n
            sum += weight * min
            weightSum += weight
            count++
            i = (i + 1) % n
        } while (i != start)
        return sum / weightSum
    }
}

/**
 * Where a drawn letter lands in the list. [sections] are the rail's headings in list order.
 * Only single A-Z headings count. A letter with no apps falls to the next one that has apps;
 * past the last heading it lands on the last letter, so a late letter still ends at the list's end.
 * Returns null when the list has no A-Z heading at all.
 */
fun resolveJumpLetter(drawn: Char, sections: List<String>): String? {
    val letters = sections.filter { it.length == 1 && it[0] in 'A'..'Z' }.sorted()
    if (letters.isEmpty()) return null
    return letters.firstOrNull { it[0] >= drawn } ?: letters.last()
}
