package com.orbitfiles.app.domain.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFilenameParserTest {

    @Test
    fun `parses messy Telegram P2P and regional movie filenames accurately`() {
        val cases = listOf(
            Triple("_Ranabaali_2026_Tamil HQ_HDRip_720p _ x264 _T4TSA_cc.mkv", "Ranabaali", Pair(2026, "ta")),
            Triple("[MS] Mudborn 2025 720p WEBRip x264 AAC-[YTS BZ].mp4", "Mudborn", Pair(2025, null)),
            Triple("@MoviezzClub Ajab Prem Ki Ghazab Kahani 2009 BluRay 720p.mkv", "Ajab Prem Ki Ghazab Kahani", Pair(2009, null)),
            Triple("Anbil.Avan.2026.720p.T4TSA.mkv", "Anbil Avan", Pair(2026, null)),
            Triple("Batman.Begins.2005.720p.T4TSA.mkv", "Batman Begins", Pair(2005, null)),
            Triple("Dune.1984.720p.T4TSA.mkv", "Dune", Pair(1984, null)),
            Triple("Heart.Of.The.Beast.2026.720p.WEBRip.x264.AAC-[ - YTS].mp4", "Heart Of The Beast", Pair(2026, null)),
            Triple("Hi.Nanna.2023.720p.T4TSA (1).mkv", "Hi Nanna", Pair(2023, null)),
            Triple("Lenin Pandiyan (2026) Tamil HQ HDRip 720p x26[T4TSA.cc].mkv", "Lenin Pandiyan", Pair(2026, "ta")),
            Triple("Love.Language.2026.720p.10bit.WEBRip.6CH.x265.HEVC-PSA.mkv", "Love Language", Pair(2026, null)),
            Triple("Siruthai (2011) Tamil BluRay - 720p - x264 - (DD5.1 - 192Kbp.mkv", "Siruthai", Pair(2011, "ta")),
            Triple("The.Raiders.of.the.Lost.Ark.1981.720p.UHD.BluRay.6CH-Pahe (1).mkv", "The Raiders of the Lost Ark", Pair(1981, null)),
            Triple("The.Shawshank.Redemption.1994.720p.T4TSA.mkv", "The Shawshank Redemption", Pair(1994, null)),
            Triple("Vaaranam.Aayiram.2008.720p.SS.WEB-DL.DD5.1.H.264-SH3LBY.mkv", "Vaaranam Aayiram", Pair(2008, null)),
            Triple("www.1TamilMV.insure - Scene (2025) Tamil HQ HDRip 720p.mkv", "Scene", Pair(2025, "ta")),
            Triple("www.1TamilMV.insure - I'm Game (2026) 720p.mkv", "I'm Game", Pair(2026, null))
        )

        cases.forEach { (filename, expectedTitle, yearLang) ->
            val parsed = MediaFilenameParser.parse(filename)
            assertEquals("Title mismatch for $filename", expectedTitle, parsed.title)
            assertEquals("Year mismatch for $filename", yearLang.first, parsed.year)
            assertEquals("Language hint mismatch for $filename", yearLang.second, parsed.languageHint)
        }
    }

    @Test
    fun `preserves numeric titles and parses TV episodes`() {
        val numeric = MediaFilenameParser.parse("1917.2019.1080p.BluRay.mkv")
        assertEquals("1917", numeric.title)
        assertEquals(2019, numeric.year)

        val tv = MediaFilenameParser.parse("Breaking.Bad.S02E05.720p.WEB-DL.mkv")
        assertEquals("Breaking Bad", tv.title)
        assertTrue(tv.isTv)
        assertEquals(2, tv.season)
        assertEquals(5, tv.episode)
        assertNull(tv.year)
    }

    @Test
    fun `falls back to parent folder for generic filenames and strips leading articles`() {
        val generic = MediaFilenameParser.parse("movie.mkv", "Interstellar (2014) 1080p")
        assertEquals("Interstellar", generic.title)
        assertEquals(2014, generic.year)

        assertEquals("Raiders of the Lost Ark", MediaFilenameParser.stripLeadingArticle("The Raiders of the Lost Ark"))
        assertNull(MediaFilenameParser.stripLeadingArticle("Siruthai"))
    }

    @Test
    fun `ranks exact year and language matches higher`() {
        val query = MediaFilenameParser.parse("Siruthai (2011) Tamil BluRay 720p.mkv")
        val tamilScore = MediaFilenameParser.rankCandidate(
            query = query,
            candidateTitle = "Siruthai",
            candidateOriginalTitle = "சிறுத்தை",
            candidateYear = 2011,
            candidateLanguage = "ta",
            popularity = 8.0
        )
        val wrongYearScore = MediaFilenameParser.rankCandidate(
            query = query,
            candidateTitle = "Siruthai",
            candidateOriginalTitle = "Siruthai",
            candidateYear = 2022,
            candidateLanguage = "en",
            popularity = 12.0
        )
        assertTrue(tamilScore > wrongYearScore)
    }
}
