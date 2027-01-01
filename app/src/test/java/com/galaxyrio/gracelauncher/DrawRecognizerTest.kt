package com.galaxyrio.gracelauncher

import com.galaxyrio.gracelauncher.ui.draw.DrawRecognizer
import com.galaxyrio.gracelauncher.ui.draw.InkPoint
import com.galaxyrio.gracelauncher.ui.draw.InkReader
import com.galaxyrio.gracelauncher.ui.draw.LetterMatch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawRecognizerTest {
    private val stroke = listOf(InkPoint(0f, 0f, 0), InkPoint(100f, 100f, 50), InkPoint(0f, 200f, 100))
    private val tiny = listOf(listOf(InkPoint(0f, 0f, 0), InkPoint(2f, 2f, 5)))
    private var offlineCalls = 0
    private val offline: (List<List<com.galaxyrio.gracelauncher.ui.draw.StrokePoint>>, Float) -> LetterMatch =
        { _, _ -> offlineCalls++; LetterMatch('Q', 0.8f) }

    private fun recognize(reader: InkReader?, ready: Boolean = true, strokes: List<List<InkPoint>> = listOf(stroke)) =
        runBlocking { DrawRecognizer(reader, { ready }, offline, timeoutMs = 200).recognize(strokes, 40f) }

    @Test fun firstLetterCandidateWins() {
        val r = recognize({ listOf("S", "5") })
        assertEquals('S', r.letter); assertEquals(0, offlineCalls)
        assertTrue(r.readout, r.readout.startsWith("ML Kit: S (2nd: 5)"))
    }

    @Test fun digitsAndWordsAreSkipped() {
        assertEquals('S', recognize({ listOf("5", "so", "", "S") }).letter)
    }

    @Test fun lowercaseMapsToUpper() {
        assertEquals('G', recognize({ listOf("g") }).letter)
    }

    @Test fun noLetterIsTryAgainAndNeverFallsBack() {
        assertNull(recognize({ listOf("5", "12", "ab") }).letter)
        assertNull(recognize({ emptyList() }).letter)
        assertEquals(0, offlineCalls)
    }

    @Test fun modelNotReadyUsesOfflineReader() {
        val r = recognize({ error("must not be called") }, ready = false)
        assertEquals('Q', r.letter); assertEquals(1, offlineCalls)
        assertTrue(r.readout, r.readout.startsWith("\$P: Q 0.80") && r.readout.contains("model not ready"))
    }

    @Test fun readerErrorFallsBack() {
        val r = recognize({ throw java.io.IOException("x") })
        assertEquals('Q', r.letter); assertTrue(r.readout.contains("IOException"))
    }

    @Test fun readerTimeoutFallsBack() {
        val r = recognize({ delay(5000); listOf("S") })
        assertEquals('Q', r.letter); assertTrue(r.readout, r.readout.contains("timeout"))
    }

    @Test fun lowConfidenceOfflineIsTryAgain() {
        val r = runBlocking { DrawRecognizer(null, { false }, { _, _ -> LetterMatch('Q', 0.3f) }).recognize(listOf(stroke), 40f) }
        assertNull(r.letter)
    }

    @Test fun tinyDrawingIsTryAgainWithoutReading() {
        assertNull(recognize({ error("no") }, strokes = tiny).letter)
        assertFalse(offlineCalls > 0)
    }
}
