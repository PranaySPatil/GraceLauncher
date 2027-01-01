package com.galaxyrio.gracelauncher.ui.draw

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** A touch sample with its clock time in milliseconds. */
data class InkPoint(val x: Float, val y: Float, val t: Long)

/** Reads ink and returns the candidate texts, best first. Throws when it cannot read. */
fun interface InkReader {
    suspend fun candidates(strokes: List<List<InkPoint>>): List<String>
}

/** [letter] is null for "Try again". [readout] is the one-line debug text. */
data class Recognition(val letter: Char?, val readout: String)

/** First candidate that is exactly one letter A-Z or a-z, as upper case, with its index. Digits and words are skipped. */
internal fun pickLetter(candidates: List<String>): Pair<Char, Int>? {
    for ((i, raw) in candidates.withIndex()) {
        val t = raw.trim()
        if (t.length == 1 && t[0] in 'A'..'Z') return t[0] to i
        if (t.length == 1 && t[0] in 'a'..'z') return t[0].uppercaseChar() to i
    }
    return null
}

private fun ordinal(i: Int) = when (i) { 0 -> "1st"; 1 -> "2nd"; 2 -> "3rd"; else -> "${i + 1}th" }

/**
 * Uses the ink reader when the handwriting model is ready, else (not ready, error, timeout) the offline $P reader.
 * An answer with no letter from the ink reader is final: "Try again", no second opinion.
 */
class DrawRecognizer(
    private val ink: InkReader?,
    private val modelReady: () -> Boolean,
    private val offline: (List<List<StrokePoint>>, Float) -> LetterMatch = LetterRecognizer::recognize,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val timeoutMs: Long = 8000L,
) {
    suspend fun recognize(strokes: List<List<InkPoint>>, minSizePx: Float): Recognition {
        val all = strokes.flatten()
        if (all.isEmpty()) return Recognition(null, "none: empty")
        val size = maxOf(all.maxOf { it.x } - all.minOf { it.x }, all.maxOf { it.y } - all.minOf { it.y })
        if (size < minSizePx) return Recognition(null, "none: too small")
        val start = nowMs()
        var why = "no reader"
        if (ink != null && modelReady()) {
            val result = try {
                withTimeoutOrNull(timeoutMs) { ink.candidates(strokes) }
            } catch (e: Exception) {
                why = "ML Kit failed: ${e.javaClass.simpleName}"
                null
            }
            if (result != null) {
                val ms = nowMs() - start
                val pick = pickLetter(result)
                val first = result.getOrNull(1)?.let { " (2nd: $it)" } ?: ""
                return if (pick == null) Recognition(null, "ML Kit: none (1st: ${result.firstOrNull() ?: "-"}) $ms ms")
                else if (pick.second == 0) Recognition(pick.first, "ML Kit: ${pick.first}$first $ms ms")
                else Recognition(pick.first, "ML Kit: ${pick.first} (${ordinal(pick.second)} cand; 1st: ${result[0]}) $ms ms")
            }
            if (why == "no reader") why = "ML Kit timeout"
        } else if (ink != null) why = "model not ready"
        val drawn = strokes.map { s -> s.map { StrokePoint(it.x, it.y) } }
        val match = withContext(Dispatchers.Default) { offline(drawn, minSizePx) }
        val letter = match.letter?.takeIf { match.confidence >= LetterRecognizer.ConfidentThreshold }
        val conf = "%.2f".format(java.util.Locale.ROOT, match.confidence)
        return Recognition(letter, "\$P: ${match.letter ?: "-"} $conf ($why)")
    }
}
