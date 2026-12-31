package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.ui.draw.LetterRecognizer
import com.galaxyrio.gracelauncher.ui.draw.StrokePoint
import com.galaxyrio.gracelauncher.ui.draw.resolveJumpLetter
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Strokes here are written independently of the templates: a 60 x 100 box with its own
 * proportions, then resampled at touch-like spacing, slanted, offset and jittered.
 */
class LetterRecognizerTest {
    private fun poly(vararg xy: Float) = List(xy.size / 2) { StrokePoint(xy[it * 2], xy[it * 2 + 1]) }

    private fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, from: Int, to: Int) = List(25) {
        val a = (from + (to - from) * it / 24f) * PI / 180.0
        StrokePoint((cx + rx * cos(a)).toFloat(), (cy - ry * sin(a)).toFloat())
    }

    /** Insert points every [spacing] units, like a finger sampled at a fixed rate. */
    private fun densify(stroke: List<StrokePoint>, spacing: Float): List<StrokePoint> {
        val out = ArrayList<StrokePoint>()
        for (i in 1 until stroke.size) {
            val a = stroke[i - 1]; val b = stroke[i]
            val n = (hypot(b.x - a.x, b.y - a.y) / spacing).toInt().coerceAtLeast(1)
            for (k in 0 until n) out.add(StrokePoint(a.x + (b.x - a.x) * k / n, a.y + (b.y - a.y) * k / n))
        }
        out.add(stroke.last())
        return out
    }

    /** Scale, slant (shear), move and jitter the drawing the way a real hand would. */
    private fun hand(strokes: List<List<StrokePoint>>, scale: Float = 4f, shear: Float = .06f,
        dx: Float = 700f, dy: Float = 900f, jitter: Float = 3f, seed: Int = 1): List<List<StrokePoint>> {
        val random = Random(seed)
        return strokes.map { stroke ->
            densify(stroke, 3f).map {
                StrokePoint(dx + (it.x + shear * (100f - it.y)) * scale + (random.nextFloat() - .5f) * 2 * jitter,
                    dy + it.y * scale + (random.nextFloat() - .5f) * 2 * jitter)
            }
        }
    }

    private val letters: Map<Char, List<List<StrokePoint>>> = mapOf(
        'A' to listOf(poly(2f, 100f, 31f, 3f, 58f, 100f), poly(13f, 70f, 48f, 70f)),
        'C' to listOf(ellipse(32f, 50f, 30f, 49f, 40, 320)),
        'E' to listOf(poly(55f, 2f, 3f, 2f, 3f, 98f, 55f, 98f), poly(3f, 48f, 42f, 48f)),
        'F' to listOf(poly(52f, 3f, 4f, 3f, 4f, 99f), poly(4f, 46f, 40f, 46f)),
        'H' to listOf(poly(3f, 2f, 3f, 99f), poly(56f, 3f, 56f, 98f), poly(3f, 52f, 56f, 52f)),
        'K' to listOf(poly(4f, 2f, 4f, 99f), poly(52f, 3f, 5f, 58f, 56f, 98f)),
        'L' to listOf(poly(4f, 3f, 4f, 98f, 46f, 98f)),
        'M' to listOf(poly(2f, 99f, 4f, 2f, 31f, 62f, 57f, 3f, 59f, 98f)),
        'O' to listOf(ellipse(30f, 50f, 28f, 49f, 90, 450)),
        'S' to listOf(poly(54f, 14f, 40f, 3f, 24f, 2f, 8f, 12f, 6f, 28f, 22f, 44f, 40f, 52f, 54f, 66f,
            52f, 86f, 36f, 98f, 16f, 97f, 4f, 85f)),
        'T' to listOf(poly(2f, 3f, 58f, 3f), poly(30f, 3f, 30f, 99f)),
        'V' to listOf(poly(2f, 2f, 31f, 98f, 58f, 3f)),
        'X' to listOf(poly(3f, 3f, 56f, 98f), poly(57f, 2f, 2f, 99f)),
        'Y' to listOf(poly(2f, 2f, 30f, 48f, 58f, 3f), poly(30f, 48f, 30f, 99f)),
        'Z' to listOf(poly(3f, 3f, 56f, 3f, 4f, 98f, 57f, 98f)),
    )

    private val multistroke = setOf('A', 'E', 'F', 'H', 'K', 'T', 'X', 'Y')

    private fun assertConfident(expected: Char, strokes: List<List<StrokePoint>>) {
        val m = LetterRecognizer.recognize(strokes)
        assertEquals("expected $expected, got ${m.letter} at ${m.confidence}", expected, m.letter)
        assertTrue("$expected only ${m.confidence}", m.confidence >= LetterRecognizer.ConfidentThreshold)
    }

    /** Checks every letter before failing, so one run shows the whole picture. */
    private fun assertAllConfident(drawn: Map<Char, List<List<StrokePoint>>>) {
        val misses = drawn.mapNotNull { (letter, strokes) ->
            LetterRecognizer.recognize(strokes).takeIf { it.letter != letter || it.confidence < LetterRecognizer.ConfidentThreshold }
                ?.let { "$letter -> ${it.letter} ${it.confidence}" }
        }
        assertTrue("misses: $misses", misses.isEmpty())
    }

    private fun assertNotConfident(label: String, strokes: List<List<StrokePoint>>) {
        val m = LetterRecognizer.recognize(strokes)
        println("not-a-letter $label -> ${m.letter} ${m.confidence}")
        assertTrue("$label matched ${m.letter} at ${m.confidence}", m.confidence < LetterRecognizer.ConfidentThreshold)
    }

    @Test fun recognisesFifteenLettersWithJitterSlantAndOffset() {
        assertAllConfident(letters.mapValues { hand(it.value) })
    }

    @Test fun coversMultistrokeLetters() {
        assertTrue(multistroke.all { letters.getValue(it).size >= 2 })
        assertAllConfident(multistroke.associateWith { hand(letters.getValue(it), seed = 7) })
    }

    @Test fun strokeOrderAndDirectionDoNotMatter() {
        val e = letters.getValue('E')
        assertConfident('E', hand(e.reversed().map { it.reversed() }))
        val t = letters.getValue('T')
        assertConfident('T', hand(listOf(t[1].reversed(), t[0].reversed())))
    }

    @Test fun offCentreAndAnySizeStillMatch() {
        val h = letters.getValue('H')
        assertConfident('H', hand(h, dx = 5f, dy = 5f))
        assertConfident('H', hand(h, dx = 1500f, dy = 2200f, scale = 9f))
        assertConfident('H', hand(h, scale = 2.2f, jitter = 1f))
    }

    @Test fun veryDifferentTouchSpeedsMatch() {
        val x = letters.getValue('X')
        val sparse = x.map { s -> densify(s.map { StrokePoint(it.x * 4 + 300f, it.y * 4 + 300f) }, 60f) }
        assertConfident('X', sparse)
    }

    @Test fun tooSmallDrawingIsRejected() {
        for ((letter, strokes) in letters) {
            val tiny = hand(strokes, scale = .25f, jitter = .1f)
            assertNull("tiny $letter", LetterRecognizer.recognize(tiny).letter)
        }
        assertNotConfident("single dot", listOf(poly(100f, 100f, 101f, 100f, 100f, 101f)))
    }

    @Test fun emptyOrSinglePointInputIsRejected() {
        assertNull(LetterRecognizer.recognize(emptyList()).letter)
        assertNull(LetterRecognizer.recognize(listOf(poly(5f, 5f))).letter)
    }

    @Test fun scribbleIsNotConfident() {
        val random = Random(42)
        var x = 400f; var y = 500f
        val scribble = List(70) {
            x += (random.nextFloat() - .5f) * 260f; y += (random.nextFloat() - .5f) * 260f
            StrokePoint(x, y)
        }
        assertNotConfident("random scribble", listOf(scribble))
        val spiral = List(60) { val a = it * .45; StrokePoint((400 + (10 + it * 5) * cos(a)).toFloat(), (500 + (10 + it * 5) * sin(a)).toFloat()) }
        assertNotConfident("spiral", listOf(spiral))
        val zigzag = List(14) { StrokePoint(300f + it * 35f, if (it % 2 == 0) 300f else 420f) }
        assertNotConfident("zigzag", listOf(zigzag))
    }

    @Test fun numbersAreNotConfident() {
        val four = listOf(poly(48f, 2f, 3f, 70f, 60f, 70f), poly(46f, 25f, 46f, 99f))
        val nine = listOf(ellipse(30f, 28f, 24f, 26f, 90, 450), poly(54f, 30f, 50f, 70f, 36f, 98f))
        val seven = listOf(poly(2f, 4f, 58f, 3f, 20f, 99f))
        assertNotConfident("4", hand(four))
        assertNotConfident("9", hand(nine))
        assertNotConfident("7", hand(seven))
    }

    @Test fun horizontalLineAndCrossingLinesAreNotConfident() {
        assertNotConfident("horizontal line", hand(listOf(poly(0f, 50f, 90f, 50f)), shear = 0f))
        assertNotConfident("plus", hand(listOf(poly(0f, 50f, 60f, 50f), poly(30f, 0f, 30f, 100f)), shear = 0f))
    }

    @Test fun jumpGoesToTheLetterWhenItHasApps() {
        assertEquals("M", resolveJumpLetter('M', listOf("A", "C", "M", "S")))
    }

    @Test fun jumpGoesToTheNextLetterWithApps() {
        assertEquals("M", resolveJumpLetter('D', listOf("A", "C", "M", "S")))
        assertEquals("C", resolveJumpLetter('B', listOf("A", "C", "M", "S")))
    }

    @Test fun jumpPastTheLastLetterLandsOnTheLastLetter() {
        assertEquals("S", resolveJumpLetter('Z', listOf("A", "C", "M", "S")))
    }

    @Test fun jumpIgnoresNonLetterSections() {
        assertEquals("C", resolveJumpLetter('A', listOf("#", "★", "C", "S")))
        assertNull(resolveJumpLetter('A', listOf("#", "★")))
        assertNull(resolveJumpLetter('A', emptyList()))
    }

    /** The emulator check's exact strokes: 0-100 box mapped to x 300-900, y 600-1400, as adb injected them. */
    private fun device(vararg xy: Float, steps: Int = 6): List<StrokePoint> {
        val pts = poly(*xy).map { StrokePoint(300f + it.x * 6f, 600f + it.y * 8f) }
        return if (steps <= 1) pts else listOf(pts[0]) + pts.zipWithNext().flatMap { (a, b) ->
            (1..steps).map { StrokePoint(a.x + (b.x - a.x) * it / steps, a.y + (b.y - a.y) * it / steps) }
        }
    }

    @Test fun emulatorStrokesForMDAndNeighbours() {
        val drawn = mapOf(
            "M straight" to ('M' to listOf(device(0f, 100f, 0f, 0f, 50f, 60f, 100f, 0f, 100f, 100f))),
            "M raw 5 points" to ('M' to listOf(device(0f, 100f, 0f, 0f, 50f, 60f, 100f, 0f, 100f, 100f, steps = 1))),
            "M rounded" to ('M' to listOf(device(0f, 100f, 2f, 10f, 10f, 0f, 22f, 12f, 50f, 60f, 78f, 12f, 90f, 0f, 98f, 10f, 100f, 100f))),
            "D one stroke bottom-up" to ('D' to listOf(device(0f, 100f, 0f, 0f, 50f, 0f, 85f, 20f, 100f, 50f, 85f, 80f, 50f, 100f, 0f, 100f))),
            "D one stroke top-down" to ('D' to listOf(device(0f, 0f, 0f, 100f, 0f, 0f, 50f, 0f, 85f, 20f, 100f, 50f, 85f, 80f, 50f, 100f, 0f, 100f))),
            "D two strokes" to ('D' to listOf(device(0f, 0f, 0f, 100f), device(0f, 0f, 50f, 0f, 85f, 20f, 100f, 50f, 85f, 80f, 50f, 100f, 0f, 100f))),
            "N" to ('N' to listOf(device(0f, 100f, 0f, 0f, 100f, 100f, 100f, 0f))),
            "N raw 4 points" to ('N' to listOf(device(0f, 100f, 0f, 0f, 100f, 100f, 100f, 0f, steps = 1))),
            "W" to ('W' to listOf(device(0f, 0f, 25f, 100f, 50f, 40f, 75f, 100f, 100f, 0f))),
            "V" to ('V' to listOf(device(0f, 0f, 50f, 100f, 100f, 0f))),
            "V raw 3 points" to ('V' to listOf(device(0f, 0f, 50f, 100f, 100f, 0f, steps = 1))),
        )
        val misses = drawn.mapNotNull { (label, case) ->
            val m = LetterRecognizer.recognize(case.second)
            println("device $label -> ${m.letter} ${m.confidence}")
            if (m.letter != case.first || m.confidence < LetterRecognizer.ConfidentThreshold) "$label -> ${m.letter} ${m.confidence}" else null
        }
        assertTrue("misses: $misses", misses.isEmpty())
    }

    @Test fun jumpRuleForTheEmulatorList() {
        val sections = listOf("C", "D", "F", "G", "M", "P", "S", "T", "Y")
        assertEquals("M", resolveJumpLetter('M', sections))
        assertEquals("D", resolveJumpLetter('D', sections))
        assertEquals("P", resolveJumpLetter('N', sections))
        assertEquals("Y", resolveJumpLetter('V', sections))
        assertEquals("Y", resolveJumpLetter('W', sections))
    }}
