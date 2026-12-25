package com.ytlyricscapsule.app.lyrics

import android.icu.text.Transliterator
import com.ytlyricscapsule.app.model.LyricLine
import com.ytlyricscapsule.app.model.TrackInfo

/**
 * Cleans the text of fetched lyrics before they are shown:
 * - drops credit lines such as "作词 : 米津玄師" or "周杰伦 - 晴天" at the start of the song,
 * - optionally converts Simplified Chinese lyrics to Traditional (Taiwan users),
 *   leaving Japanese and already-Traditional lyrics untouched.
 */
object LyricsTextCleaner {

    /** Credit / metadata labels that LRC files often put before the first sung line. */
    private val creditRegex = Regex(
        """^\s*(?:作\s*词|作\s*詞|作\s*曲|词|詞|曲|编\s*曲|編\s*曲|填\s*词|填\s*詞|原\s*唱|演\s*唱|主\s*唱|和\s*声|和\s*聲|""" +
            """制\s*作\s*人?|製\s*作\s*人?|监\s*制|監\s*製|出\s*品|发\s*行|發\s*行|混\s*音|母\s*带|母\s*帶|录\s*音|錄\s*音|""" +
            """吉\s*他|贝\s*斯|貝\s*斯|鼓|键\s*盘|鍵\s*盤|弦\s*乐|弦\s*樂|配\s*唱|统\s*筹|統\s*籌|企\s*划|企\s*劃|""" +
            """OP|SP|ISRC|Lyrics?(?:\s+by)?|Lyricist|Composer|Composed\s+by|Music(?:\s+by)?|Arranged\s+by|Arranger|""" +
            """Produced\s+by|Producer|Mixed\s+by|Mastered\s+by|Vocals?)\s*[:：]""",
        RegexOption.IGNORE_CASE
    )

    /** Only the first part of the song is checked: real lyrics later on may contain a colon. */
    private const val CREDIT_SCAN_MS = 45_000L
    private const val CREDIT_SCAN_LINES = 12

    private val kanaRegex = Regex("""[\p{IsHiragana}\p{IsKatakana}]""")
    private val hanRegex = Regex("""\p{IsHan}""")

    private val toTraditional: Transliterator? by lazy { runCatching { Transliterator.getInstance("Hans-Hant") }.getOrNull() }
    private val toSimplified: Transliterator? by lazy { runCatching { Transliterator.getInstance("Hant-Hans") }.getOrNull() }

    fun clean(lines: List<LyricLine>, track: TrackInfo, convertToTraditional: Boolean): List<LyricLine> {
        val withoutCredits = removeCredits(lines, track)
        return if (convertToTraditional) toTraditionalIfSimplified(withoutCredits) else withoutCredits
    }

    internal fun removeCredits(lines: List<LyricLine>, track: TrackInfo): List<LyricLine> {
        val title = normalize(track.cleanTitle)
        val artist = normalize(track.cleanArtist)
        var checked = 0
        val result = lines.filterIndexed { _, line ->
            if (line.startTimeMs > CREDIT_SCAN_MS || checked >= CREDIT_SCAN_LINES || line.text.isBlank()) {
                return@filterIndexed true
            }
            checked++
            !isCreditLine(line.text, title, artist)
        }
        // Never throw away everything (e.g. an instrumental whose only "lyric" is a credit).
        return if (result.any { it.text.isNotBlank() }) result else lines
    }

    private fun isCreditLine(text: String, normTitle: String, normArtist: String): Boolean {
        if (creditRegex.containsMatchIn(text)) return true
        // "周杰伦 - 晴天" / "晴天 - 周杰倫": a header line naming the song and the singer.
        if (!text.contains(" - ") && !text.contains("－") && !text.contains(" – ")) return false
        val norm = normalize(text)
        val simplifiedNorm = normalize(toSimplified?.transliterate(text) ?: text)
        fun mentions(target: String): Boolean {
            if (target.length < 2) return false
            val simplifiedTarget = normalize(toSimplified?.transliterate(target) ?: target)
            return norm.contains(target) || simplifiedNorm.contains(simplifiedTarget)
        }
        return mentions(normTitle) && (normArtist.isEmpty() || mentions(normArtist))
    }

    internal fun toTraditionalIfSimplified(lines: List<LyricLine>): List<LyricLine> {
        val toHant = toTraditional ?: return lines
        val all = lines.joinToString("\n") { it.text }
        // Japanese also uses kanji that look Simplified (会, 気…): never convert lyrics with kana.
        if (kanaRegex.containsMatchIn(all) || !hanRegex.containsMatchIn(all)) return lines
        // ICU's Hans-Hant is word-aware and leaves Traditional text as it is, so lyrics that mix
        // both scripts (e.g. "徘徊着的 … 你要走嗎") are converted too.
        if (toHant.transliterate(all) == all) return lines
        return lines.map { if (it.text.isBlank()) it else it.copy(text = toHant.transliterate(it.text)) }
    }

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("""[\(\[（【][^)\]）】]*[\)\]）】]"""), "").replace(Regex("""[^\p{L}\p{N}]"""), "")
}
