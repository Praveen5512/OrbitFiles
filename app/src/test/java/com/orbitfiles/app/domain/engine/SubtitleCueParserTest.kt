package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleCueParserTest {

    @Test
    fun parsesWebVttAndSrtStrippingTagsAndFindsActiveCue() {
        val vtt = """
            WEBVTT

            00:00:01.000 --> 00:00:04.500 align:middle
            <i>First line</i>
            {\an8}Second line

            00:05.000 --> 00:08.250
            Short timestamp format
        """.trimIndent()

        val vttCues = SubtitleCueParser.parse(vtt)
        assertEquals(2, vttCues.size)
        assertEquals("First line\nSecond line", vttCues[0].text)
        assertEquals("First line\nSecond line", SubtitleCueParser.activeTextAt(vttCues, 2500L))
        assertEquals("Short timestamp format", SubtitleCueParser.activeTextAt(vttCues, 6000L))
        assertNull(SubtitleCueParser.activeTextAt(vttCues, 4800L))

        val srt = "\uFEFF1\r\n00:01:02,100 --> 00:01:05,400\r\nHello SRT\r\n"
        val srtCues = SubtitleCueParser.parse(srt)
        assertEquals(1, srtCues.size)
        assertEquals(62_100L, srtCues[0].startMs)
        assertEquals(65_400L, srtCues[0].endMs)
        assertEquals("Hello SRT", SubtitleCueParser.activeTextAt(srtCues, 63_000L))
    }
}
