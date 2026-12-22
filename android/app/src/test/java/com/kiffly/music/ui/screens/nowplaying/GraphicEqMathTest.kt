package com.kiffly.music.ui.screens.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Test

class GraphicEqMathTest {

    @Test
    fun eqDbToFraction_mapsRangeCorrectly() {
        assertEquals(0f, eqDbToFraction(-12), 0.001f)
        assertEquals(0.5f, eqDbToFraction(0), 0.001f)
        assertEquals(1f, eqDbToFraction(12), 0.001f)
        assertEquals(0f, eqDbToFraction(-20), 0.001f)
        assertEquals(1f, eqDbToFraction(20), 0.001f)
    }

    @Test
    fun eqYToDb_mapsAndClampsCoordinates() {
        assertEquals(12, eqYToDb(yPx = 0f, totalHeightPx = 124f, verticalPaddingPx = 12f))
        assertEquals(12, eqYToDb(yPx = 12f, totalHeightPx = 124f, verticalPaddingPx = 12f))
        assertEquals(0, eqYToDb(yPx = 62f, totalHeightPx = 124f, verticalPaddingPx = 12f))
        assertEquals(-12, eqYToDb(yPx = 112f, totalHeightPx = 124f, verticalPaddingPx = 12f))
        assertEquals(-12, eqYToDb(yPx = 200f, totalHeightPx = 124f, verticalPaddingPx = 12f))
        assertEquals(6, eqYToDb(yPx = 37f, totalHeightPx = 124f, verticalPaddingPx = 12f))
    }
}
