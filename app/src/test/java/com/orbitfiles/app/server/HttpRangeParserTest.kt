package com.orbitfiles.app.server

import com.orbitfiles.app.domain.engine.ByteRangeResult
import com.orbitfiles.app.domain.engine.HttpRangeParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpRangeParserTest {

    @Test
    fun `parses full, closed, open, suffix, and clamped ranges`() {
        assertEquals(ByteRangeResult.FullContent(1000L), HttpRangeParser.parse(null, 1000L))
        assertEquals(ByteRangeResult.Partial(0L, 99L, 1000L), HttpRangeParser.parse("bytes=0-99", 1000L))
        assertEquals(ByteRangeResult.Partial(500L, 999L, 1000L), HttpRangeParser.parse("bytes=500-", 1000L))
        assertEquals(ByteRangeResult.Partial(900L, 999L, 1000L), HttpRangeParser.parse("bytes=-100", 1000L))
        // End past EOF clamps to totalLength - 1
        assertEquals(ByteRangeResult.Partial(950L, 999L, 1000L), HttpRangeParser.parse("bytes=950-5000", 1000L))
    }

    @Test
    fun `rejects unsatisfiable and malformed ranges with 416`() {
        assertTrue(HttpRangeParser.parse("bytes=1000-1100", 1000L) is ByteRangeResult.Unsatisfiable)
        assertTrue(HttpRangeParser.parse("bytes=200-100", 1000L) is ByteRangeResult.Unsatisfiable)
        assertTrue(HttpRangeParser.parse("bytes=0-10, 20-30", 1000L) is ByteRangeResult.Unsatisfiable)
        assertTrue(HttpRangeParser.parse("items=0-5", 1000L) is ByteRangeResult.Unsatisfiable)
        assertTrue(HttpRangeParser.parse("bytes=0-10", 0L) is ByteRangeResult.Unsatisfiable)
    }
}
