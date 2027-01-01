package com.galaxyrio.gracelauncher

import androidx.compose.ui.geometry.Offset
import com.galaxyrio.gracelauncher.ui.draw.DrawLetterController
import com.galaxyrio.gracelauncher.ui.draw.LeadInTrimmer
import com.galaxyrio.gracelauncher.ui.draw.ListPosition
import com.galaxyrio.gracelauncher.ui.draw.LetterRecognizer
import com.galaxyrio.gracelauncher.ui.draw.StrokePoint
import com.galaxyrio.gracelauncher.ui.draw.holdBroken
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One finger, never lifted: hold on the right rail, slide toward the centre, draw. Screen 1080 px wide,
 * density 2.75 (rail 72 dp = 198 px, still 6 dp, turn step 14 dp).
 */
class DrawLeadInTest {
    private val width = 1080f
    private var now = 0L
    private val random = Random(7)

    private fun trimmer() = LeadInTrimmer(fromRight = true, screenWidth = width, railPx = 198f, stillPx = 16f, turnStepPx = 38f)

    private fun poly(vararg xy: Float) = List(xy.size / 2) { Offset(xy[it * 2], xy[it * 2 + 1]) }
    private fun ellipse(from: Int, to: Int) = List(25) {
        val a = (from + (to - from) * it / 24f) * PI / 180.0
        Offset((.5f + .5f * cos(a)).toFloat(), (.5f - .5f * sin(a)).toFloat())
    }

    /** Letters in a unit box, first point first, as a hand would draw them. */
    private val letters: Map<Char, List<Offset>> = mapOf(
        'M' to poly(0f, 1f, .03f, 0f, .5f, .65f, .97f, 0f, 1f, 1f),
        'D' to poly(0f, 0f, 0f, 1f) + poly(0f, 0f, .5f, 0f, .82f, .18f, .95f, .5f, .82f, .82f, .5f, 1f, 0f, 1f),
        'L' to poly(0f, 0f, 0f, 1f, .75f, 1f),
        'C' to ellipse(40, 320),
        'S' to poly(.9f, .15f, .65f, .03f, .4f, .02f, .13f, .13f, .1f, .3f, .35f, .47f, .65f, .55f, .9f, .68f,
            .87f, .88f, .6f, .98f, .3f, .97f, .07f, .86f),
    )

    private fun densify(points: List<Offset>, spacing: Float): List<Offset> {
        val out = ArrayList<Offset>()
        for (i in 1 until points.size) {
            val n = ((points[i] - points[i - 1]).getDistance() / spacing).toInt().coerceAtLeast(1)
            for (k in 0 until n) out.add(points[i - 1] + (points[i] - points[i - 1]) * (k.toFloat() / n))
        }
        out.add(points.last())
        return out
    }

    private fun place(letter: Char, at: Offset, w: Float = 200f, h: Float = 300f): List<Offset> =
        densify(letters.getValue(letter), .02f).map { Offset(at.x + (it.x - letters.getValue(letter)[0].x) * w,
            at.y + (it.y - letters.getValue(letter)[0].y) * h) }

    private class Sample(val p: Offset, val dtMs: Long)

    /** Edge, slide toward [to], optional pause of [pauseMs], then the letter starting at [to]. */
    private fun gesture(letter: Char, from: Offset, to: Offset, pauseMs: Long): List<Sample> {
        val out = ArrayList<Sample>()
        for (p in densify(listOf(from, to), 18f)) out.add(Sample(p + Offset(random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2), 16))
        var waited = 0L
        while (waited < pauseMs) { out.add(Sample(to + Offset(random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2), 16)); waited += 16 }
        for (p in place(letter, to)) out.add(Sample(p + Offset(random.nextFloat() * 4 - 2, random.nextFloat() * 4 - 2), 16))
        return out
    }

    private fun recognise(points: List<Offset>) =
        LetterRecognizer.recognize(listOf(points.map { StrokePoint(it.x, it.y) }), 110f).letter

    private fun drawn(samples: List<Sample>): List<Offset> {
        now = 0
        val c = DrawLetterController(clock = { now })
        c.begin(samples.first().p, trimmer())
        for (s in samples.drop(1)) { now += s.dtMs; c.move(s.p) }
        c.up()
        return c.strokes.singleOrNull() ?: emptyList()
    }

    @Test fun pauseAfterTheSlideStartsTheLetter() {
        for (letter in "MSDLC") {
            val samples = gesture(letter, Offset(1070f, 1500f), Offset(840f, 900f), pauseMs = 200)
            val stroke = drawn(samples)
            assertTrue("$letter lead-in must be cut", stroke.size < samples.size - 15)
            assertTrue("$letter starts near the pause", (stroke.first() - Offset(840f, 900f)).getDistance() < 30f)
            assertEquals("trimmed $letter", letter, recognise(stroke))
        }
    }

    @Test fun withoutTrimmingTheSameStrokesAreWrong() {
        var wrong = 0
        for (letter in "MSDLC") {
            val samples = gesture(letter, Offset(1070f, 1500f), Offset(840f, 900f), pauseMs = 200)
            val got = recognise(samples.map { it.p })
            println("untrimmed $letter -> $got")
            if (got != letter) wrong++
        }
        assertTrue("untrimmed lead-in should break most letters, broke $wrong of 5", wrong >= 3)
    }

    @Test fun turnAwayFromTheSlideStartsTheLetter() {
        // Slide straight in, no pause, then a vertical first stroke: a clear change of direction.
        for (letter in "MDL") {
            val samples = gesture(letter, Offset(1070f, 900f), Offset(840f, 900f), pauseMs = 0)
            val stroke = drawn(samples)
            assertTrue("$letter starts near the corner", (stroke.first() - Offset(840f, 900f)).getDistance() < 60f)
            assertEquals("turn $letter", letter, recognise(stroke))
        }
    }

    @Test fun nothingStartsWhileStillOnTheRail() {
        val t = trimmer()
        t.feed(Offset(1060f, 900f), 0)
        for (ms in 0L..600L step 16) assertEquals(null, t.feed(Offset(1060f - ms % 5, 900f + ms % 7), ms))
    }

    @Test fun stillFingerStartsAfterTick() {
        now = 0
        val c = DrawLetterController(clock = { now })
        c.begin(Offset(1070f, 900f), trimmer())
        c.move(Offset(830f, 900f))
        assertFalse(c.hasInk)
        now += 150; c.tick()
        assertTrue(c.hasInk)
    }

    @Test fun holdToleranceCoversJitterButNotASlide() {
        val slop = 21f
        val origin = Offset(1040f, 900f)
        assertFalse(holdBroken(origin, origin + Offset(-20f, 35f), slop))
        assertFalse(holdBroken(origin, origin + Offset(0f, 60f), slop))
        assertTrue(holdBroken(origin, origin + Offset(0f, 70f), slop))
        assertTrue(holdBroken(origin, origin + Offset(-80f, 0f), slop))
        assertEquals(true, hypot(35f, 20f) > slop)
    }

    /** The checker's path: DOWN at x 1020, slide to [endX] in 12 moves ~32 ms apart, optional pause (no events), then one stroke. */
    private fun checkerRun(letter: Char, endX: Float, pauseMs: Long, y: Float = 1545f): Pair<List<Offset>, DrawLetterController> {
        now = 0
        val c = DrawLetterController(clock = { now })
        val down = Offset(1020f, y)
        c.begin(down, trimmer())
        for (k in 1..12) { now += 32; c.move(Offset(1020f + (endX - 1020f) * k / 12f, y)) }
        var waited = 0L
        while (waited < pauseMs) { now += 40; waited += 40; c.tick() }
        for (p in place(letter, Offset(endX, y))) { now += 32; c.move(p) }
        c.up()
        return (c.strokes.singleOrNull() ?: emptyList()) to c
    }

    @Test fun checkerPathsAllLand() {
        for (endX in listOf(600f, 500f)) for (pause in listOf(0L, 200L)) for (letter in "SCMDL") {
            val (stroke, _) = checkerRun(letter, endX, pause)
            assertEquals("$letter slide to $endX pause $pause", letter, recognise(stroke))
        }
    }

    @Test fun slideThenScribbleRestores() {
        val before = ListPosition(index = 3, offset = 12, drawerOpen = true, selectedLetter = null)
        var list = before
        now = 0
        val c = DrawLetterController(clock = { now })
        c.readPosition = { list }
        c.restorePosition = { list = it }
        c.armed()
        list = ListPosition(40, 0, drawerOpen = true, selectedLetter = "S")
        c.begin(Offset(1020f, 1545f), trimmer())
        for (k in 1..12) { now += 32; c.move(Offset(1020f - 35f * k, 1545f)) }
        for (k in 0 until 20) { now += 32; c.move(Offset(600f + (k % 2) * 6f, 1545f + (k % 3) * 5f)) }
        c.up()
        val match = LetterRecognizer.recognize(c.strokes.map { s -> s.map { StrokePoint(it.x, it.y) } }, 110f)
        assertTrue(match.letter == null || match.confidence < LetterRecognizer.ConfidentThreshold)
        c.retry()
        c.end()
        assertEquals(before, list)
    }

    @Test fun leadInStaysOutOfTheLiveInkWhenAPauseComes() {
        val (_, c) = checkerRun('M', 600f, 200)
        assertTrue(c.strokes.single().first().x < 620f)
    }

    private fun DrawLetterController.readAll() {
        var n = 0
        strokes.forEach { s -> s.forEach { n += s.size } }
        current.toList().forEach { n++ }
        for (i in 0 until current.size) n += current[i].x.toInt()
    }

    @Test fun drawnListsAreReadableBetweenEveryStepOfTheSNoPauseCut() {
        now = 0
        val c = DrawLetterController(clock = { now })
        c.begin(Offset(1020f, 1545f), trimmer())
        c.readAll()
        for (k in 1..12) { now += 32; c.move(Offset(1020f + (500f - 1020f) * k / 12f, 1545f)); c.readAll() }
        for (p in place('S', Offset(500f, 1545f))) { now += 32; c.move(p); c.readAll() }
        val before = c.strokes
        c.up()
        c.readAll()
        assertEquals(before, emptyList<List<Offset>>())
        assertEquals('S', recognise(c.strokes.single()))
    }

    @Test fun aDrawnStrokeSurvivesTheNextTouchAndReset() {
        val (_, c) = checkerRun('S', 500f, 0)
        val drawnStroke = c.strokes.single()
        val size = drawnStroke.size
        c.down(Offset(300f, 300f)); c.move(Offset(340f, 340f)); c.up()
        c.clear()
        assertEquals(size, drawnStroke.size)
        drawnStroke.forEach { it.x }
    }

    @Test fun theCutIsACopyThatSurvivesTheSourceBeingCleared() {
        val raw = ArrayList<Offset>()
        for (k in 0..12) raw.add(Offset(1020f - 40f * k, 1545f))
        raw.addAll(place('S', Offset(540f, 1545f)))
        val cut = trimmer().withoutLeadIn(raw)
        assertTrue("the slide must be cut", cut.size < raw.size && cut.first().x < 600f)
        val size = cut.size
        raw.clear()
        assertEquals(size, cut.size)
        var n = 0
        cut.forEach { n++ }
        assertEquals(size, n)
    }
}