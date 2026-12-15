package com.ytlyricscapsule.app.lyrics

import com.ytlyricscapsule.app.model.TrackInfo

/**
 * Normalizes YouTube Music & YouTube video metadata so lyric database lookups succeed
 * even for MV titles like "周杰倫 Jay Chou【晴天 Sunny Day】-Official Music Video"
 * or auto-generated "- Topic" channels.
 */
object TrackCleaner {

    private val noiseParenthesesRegex = Regex(
        """[\(\[【「](?:[^)\]】」]*?\b(?:official|music\s*video|lyric\s*video|lyrics|audio|mv|hd|4k|hq|remaster(?:ed)?|live|visualizer|完整版|官方|高畫質|歌詞版|動態歌詞)[^)\]】」]*?)[\)\]】」]""",
        RegexOption.IGNORE_CASE
    )

    private val trailingNoiseRegex = Regex(
        """\s*[-–—|]\s*(?:official\s*(?:music\s*)?video|official\s*audio|lyric\s*video|mv|hd|4k).*$""",
        RegexOption.IGNORE_CASE
    )

    private val featRegex = Regex(
        """\s*(?:\(|\[)?\b(?:feat\.?|ft\.?|featuring)\b[^)\]]*(?:\)|\])?""",
        RegexOption.IGNORE_CASE
    )

    private val bracketTrackExtractRegex = Regex("""【([^】]{1,40})】|《([^》]{1,40})》""")

    fun buildTrackInfo(
        packageName: String,
        rawTitle: String,
        rawArtist: String,
        album: String,
        durationMs: Long
    ): TrackInfo {
        var artist = rawArtist
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""VEVO$""", RegexOption.IGNORE_CASE), "")
            .trim()

        var title = rawTitle
            .replace(noiseParenthesesRegex, " ")
            .replace(trailingNoiseRegex, " ")
            .replace(featRegex, " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

        // Many Chinese/Taiwan MVs on YouTube use format: 歌手【歌名】or 歌手 - 歌名
        val bracketMatch = bracketTrackExtractRegex.find(title)
        if (bracketMatch != null) {
            val inside = (bracketMatch.groups[1]?.value ?: bracketMatch.groups[2]?.value ?: "").trim()
            val prefix = title.substring(0, bracketMatch.range.first).trim(' ', '-', '–', '—', ':')
            if (inside.isNotEmpty()) {
                if (prefix.isNotEmpty() && (artist.isBlank() || isLikelyLabelChannel(artist))) {
                    artist = prefix
                }
                title = inside
            }
        } else if (title.contains(" - ")) {
            val parts = title.split(" - ", limit = 2)
            val left = parts[0].trim()
            val right = parts[1].trim()
            if (left.isNotEmpty() && right.isNotEmpty()) {
                if (artist.isBlank() || isLikelyLabelChannel(artist) || left.equals(artist, ignoreCase = true)) {
                    artist = left
                    title = right
                }
            }
        }

        // Remove duplicate English/Chinese alias inside title if too long, keep primary part clean
        artist = artist.replace(featRegex, "").trim()

        return TrackInfo(
            packageName = packageName,
            rawTitle = rawTitle.trim(),
            rawArtist = rawArtist.trim(),
            album = album.trim(),
            durationMs = durationMs,
            cleanTitle = title.ifBlank { rawTitle.trim() },
            cleanArtist = artist.ifBlank { rawArtist.trim() }
        )
    }

    private fun isLikelyLabelChannel(channel: String): Boolean {
        val lower = channel.lowercase()
        val keywords = listOf(
            "music", "records", "entertainment", "official", "channel", "studio",
            "音樂", "唱片", "娛樂", "官方", "頻道", "工作室"
        )
        return keywords.any { lower.contains(it) }
    }
}
