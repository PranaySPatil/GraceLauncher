package com.galaxyrio.gracelauncher

import androidx.compose.ui.geometry.Offset
import com.galaxyrio.gracelauncher.ui.draw.DrawLetterController
import com.galaxyrio.gracelauncher.ui.draw.LeadInTrimmer
import com.galaxyrio.gracelauncher.ui.draw.ListPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** A draw that does not jump puts the list back where it was at touch down. */
class DrawLetterRestoreTest {
    private val before = ListPosition(index = 3, offset = 12, drawerOpen = true, selectedLetter = null)
    private var list = before
    private var restored: ListPosition? = null

    private fun controller() = DrawLetterController(clock = { 0L }).apply {
        readPosition = { list }
        restorePosition = { restored = it; list = it }
    }

    /** Touch down on the rail, the rail scrubs to the letter under the finger, then the hold fires. */
    private fun DrawLetterController.holdOnRail() {
        armed()
        list = ListPosition(9, 0, drawerOpen = true, selectedLetter = "G")
        begin(Offset(1020f, 1700f), LeadInTrimmer(true, 1080f, 198f, 16f, 38f))
    }

    @Test fun lowConfidenceThenIdleRestores() {
        val c = controller()
        c.holdOnRail()
        c.move(Offset(600f, 1000f)); c.move(Offset(640f, 1030f)); c.up()
        c.retry()
        c.end()
        assertEquals(before, restored)
        assertFalse(c.active)
    }

    @Test fun backRestores() {
        val c = controller()
        c.holdOnRail()
        c.end()
        assertEquals(before, list)
    }

    @Test fun jumpDoesNotRestore() {
        val c = controller()
        c.holdOnRail()
        list = ListPosition(20, 0, drawerOpen = true, selectedLetter = "M")
        c.end(jumped = true)
        assertNull(restored)
        assertEquals("M", list.selectedLetter)
    }

    @Test fun plainTapNeverRestores() {
        val c = controller()
        c.armed()
        list = ListPosition(9, 0, drawerOpen = true, selectedLetter = "G")
        c.end()
        assertNull(restored)
    }

    @Test fun staleTapPositionIsNotUsedByALaterHold() {
        val c = controller()
        c.armed()
        list = ListPosition(5, 0, drawerOpen = true, selectedLetter = null)
        val fresh = list
        c.holdOnRail()
        c.end()
        assertEquals(fresh, restored)
    }

    @Test fun endTwiceRestoresOnce() {
        val c = controller()
        c.holdOnRail()
        c.end()
        restored = null
        c.end()
        assertNull(restored)
    }
}
