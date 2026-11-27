package com.orbitfiles.app.domain.engine

import kotlin.math.ln

data class ParsedMediaQuery(
    val title: String,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isTv: Boolean = false,
    val languageHint: String? = null
)

/**
 * Pure-Kotlin heuristic parser that turns messy P2P, Telegram, and consumer camera filenames
 * into clean TMDB search queries without requiring uniform file naming.
 */
object MediaFilenameParser {

    private val VIDEO_EXT_REGEX = Regex("""\.(?:mkv|mp4|avi|mov|webm|m4v|ts|wmv|flv)$""", RegexOption.IGNORE_CASE)
    private val TRAILING_COPY_REGEX = Regex("""(?:\s*(?:\(\d+\)|\[\d+\]|_copy|\s+copy))$""", RegexOption.IGNORE_CASE)

    private val LEADING_NOISE_REGEX = Regex(
        """^(?:\s*(?:\[[^\]]*\]|\([^)]*\)|@[A-Za-z0-9_.-]+|www\.[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,12}|[A-Za-z0-9-]+\.(?:com|net|org|cc|me|to|in|club|tv|co|xyz|insure|bz|io|lat|ws|info|pro|site|online|vip|cam|fun|live|pics|lol)|[_\-–:|.\s]+))+""",
        RegexOption.IGNORE_CASE
    )

    private val TV_REGEX = Regex(
        """(?:^|[\s._-])(?:S(\d{1,2})\s*[.\-_]?\s*E(\d{1,3})|(\d{1,2})x(\d{1,3})|Season[\s._-]*(\d{1,2})[\s._-]*(?:Episode|Ep)[\s._-]*(\d{1,3})|(?:Episode|Ep)[\s._-]*(\d{1,3}))(?=$|[\s._\-\[\]()])""",
        RegexOption.IGNORE_CASE
    )

    private val YEAR_REGEX = Regex("""\(\s*((?:19[2-9]\d|20[0-3]\d))\s*\)|(?:^|[\s._-])((?:19[2-9]\d|20[0-3]\d))(?=$|[\s._\-\[\]()])""")

    private val NOISE_TOKEN_REGEX = Regex(
        """(?:\[|(?:^|[\s._\-()])(?:480p|576p|720p|1080p|2160p|4k|uhd|hdr|hdr10|hdrip|webrip|web[\s._-]?dl|webdl|bluray|blu[\s._-]?ray|bdrip|brrip|dvdrip|predvd|hdtc|hdts|hq|x264|x265|x26|h[\s._-]?264|h[\s._-]?265|hevc|avc|av1|10bit|8bit|aac|dd5(?:\.1)?|ddp|ac3|dts|6ch|2ch|192kbp\w*|esub|msub|dual[\s._-]?audio|t4tsa|yts|psa|pahe|sh3lby|tamil|hindi|telugu|malayalam|kannada|english|korean|japanese|spanish|french|marathi|punjabi|bengali)(?=$|[\s._\-\[\]()]))""",
        RegexOption.IGNORE_CASE
    )

    private val LANGUAGE_TOKENS = mapOf(
        "tamil" to "ta",
        "hindi" to "hi",
        "telugu" to "te",
        "malayalam" to "ml",
        "kannada" to "kn",
        "korean" to "ko",
        "japanese" to "ja",
        "spanish" to "es",
        "french" to "fr",
        "marathi" to "mr",
        "punjabi" to "pa",
        "bengali" to "bn",
        "chinese" to "zh"
    )

    private val GENERIC_TITLES = setOf(
        "video", "movie", "film", "clip", "sample", "part", "part 1", "part 2", "recording", "screen recording"
    )

    fun parse(filename: String, parentFolderName: String? = null): ParsedMediaQuery {
        val parsedPrimary = parseSingle(filename)
        if ((parsedPrimary.title.isBlank() || parsedPrimary.title.lowercase() in GENERIC_TITLES) &&
            !parentFolderName.isNullOrBlank()
        ) {
            val fromFolder = parseSingle(parentFolderName)
            if (fromFolder.title.isNotBlank() && fromFolder.title.lowercase() !in GENERIC_TITLES) {
                return fromFolder.copy(
                    season = parsedPrimary.season ?: fromFolder.season,
                    episode = parsedPrimary.episode ?: fromFolder.episode,
                    isTv = parsedPrimary.isTv || fromFolder.isTv,
                    languageHint = parsedPrimary.languageHint ?: fromFolder.languageHint
                )
            }
        }
        return parsedPrimary
    }

    private fun parseSingle(rawName: String): ParsedMediaQuery {
        var working = rawName.trim()
        working = VIDEO_EXT_REGEX.replace(working, "")
        while (true) {
            val next = TRAILING_COPY_REGEX.replace(working, "").trim()
            if (next == working) break
            working = next
        }

        // Extract language hint from separator-delimited words before truncation
        val tokens = working.split(Regex("""[\s._\-\[\]()]+""")).filter { it.isNotBlank() }
        val langHint = tokens.firstNotNullOfOrNull { LANGUAGE_TOKENS[it.lowercase()] }

        // Strip leading Telegram channels, site tags, brackets, underscores
        var stripped = working
        for (i in 0 until 6) {
            val next = LEADING_NOISE_REGEX.replace(stripped, "").trim()
            if (next.isEmpty() || next == stripped) break
            stripped = next
        }

        // Convert dots and underscores to spaces while keeping single clean spaces
        val spaced = stripped
            .replace('.', ' ')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()

        var year: Int? = null
        var season: Int? = null
        var episode: Int? = null
        var isTv = false
        var cutoff = spaced.length

        val tvMatch = TV_REGEX.find(spaced)
        if (tvMatch != null) {
            isTv = true
            val g = tvMatch.groupValues
            season = (g[1].ifBlank { g[3] }.ifBlank { g[5] }).toIntOrNull()
            episode = (g[2].ifBlank { g[4] }.ifBlank { g[6] }.ifBlank { g[7] }).toIntOrNull()
            if (tvMatch.range.first > 0) {
                cutoff = minOf(cutoff, tvMatch.range.first)
            }
        }

        val yearMatches = YEAR_REGEX.findAll(spaced).toList()
        val chosenYearMatch = yearMatches.firstOrNull { it.range.first > 0 } ?: yearMatches.firstOrNull()
        if (chosenYearMatch != null) {
            val yStr = chosenYearMatch.groupValues[1].ifBlank { chosenYearMatch.groupValues[2] }
            year = yStr.toIntOrNull()
            if (chosenYearMatch.range.first > 0) {
                cutoff = minOf(cutoff, chosenYearMatch.range.first)
            }
        }

        val noiseMatch = NOISE_TOKEN_REGEX.findAll(spaced).firstOrNull { it.range.first > 0 }
        if (noiseMatch != null) {
            cutoff = minOf(cutoff, noiseMatch.range.first)
        }

        val rawTitle = spaced.substring(0, cutoff)
            .replace(Regex("""[\s\-_(\[\{.,:;]+$"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

        return ParsedMediaQuery(
            title = rawTitle.ifBlank { spaced },
            year = year,
            season = season,
            episode = episode,
            isTv = isTv,
            languageHint = langHint
        )
    }

    fun stripLeadingArticle(title: String): String? {
        val trimmed = title.trim()
        val match = Regex("""^(?:The|An|A)\s+(.+)$""", RegexOption.IGNORE_CASE).matchEntire(trimmed)
        return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
    }

    fun rankCandidate(
        query: ParsedMediaQuery,
        candidateTitle: String,
        candidateOriginalTitle: String?,
        candidateYear: Int?,
        candidateLanguage: String?,
        popularity: Double
    ): Double {
        val qNorm = normalizeForMatch(query.title)
        val candTitles = listOfNotNull(candidateTitle, candidateOriginalTitle)
            .map { normalizeForMatch(it) }
            .filter { it.isNotBlank() }

        var titleScore = 0.0
        for (cNorm in candTitles) {
            val score = when {
                cNorm == qNorm -> 120.0
                cNorm.removePrefix("the ") == qNorm.removePrefix("the ") -> 112.0
                cNorm.contains(qNorm) || qNorm.contains(cNorm) -> 85.0
                else -> {
                    val qTokens = qNorm.split(' ').filter { it.isNotBlank() }.toSet()
                    val cTokens = cNorm.split(' ').filter { it.isNotBlank() }.toSet()
                    if (qTokens.isEmpty() || cTokens.isEmpty()) 0.0
                    else {
                        val overlap = qTokens.intersect(cTokens).size.toDouble()
                        (overlap / maxOf(qTokens.size, cTokens.size)) * 75.0
                    }
                }
            }
            if (score > titleScore) titleScore = score
        }

        val yearScore = when {
            query.year == null || candidateYear == null -> 0.0
            query.year == candidateYear -> 45.0
            kotlin.math.abs(query.year - candidateYear) == 1 -> 22.0
            kotlin.math.abs(query.year - candidateYear) <= 2 -> 5.0
            else -> -40.0
        }

        val langScore = if (!query.languageHint.isNullOrBlank() &&
            !candidateLanguage.isNullOrBlank() &&
            query.languageHint.equals(candidateLanguage, ignoreCase = true)
        ) 35.0 else 0.0

        val popScore = ln(popularity.coerceAtLeast(1.0) + 1.0) * 3.0
        return titleScore + yearScore + langScore + popScore
    }

    private fun normalizeForMatch(text: String): String =
        text.lowercase()
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
}
