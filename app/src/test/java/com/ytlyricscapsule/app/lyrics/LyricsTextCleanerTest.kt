package com.ytlyricscapsule.app.lyrics

import com.ytlyricscapsule.app.model.LyricLine
import com.ytlyricscapsule.app.model.TrackInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Uses Robolectric because the cleaner relies on Android's ICU transliterator. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsTextCleanerTest {

    private fun track(title: String, artist: String) =
        TrackInfo("com.google.android.apps.youtube.music", title, artist, cleanTitle = title, cleanArtist = artist)

    private fun lines(vararg l: Pair<Long, String>) = l.map { LyricLine(it.first, it.second) }

    @Test
    fun `drops song header and credit lines before the first sung line`() {
        val raw = lines(
            0L to "周杰伦 - 晴天",
            1_000L to "词：周杰伦",
            2_000L to "曲：周杰伦",
            3_000L to "编曲：周杰伦",
            29_000L to "故事的小黄花",
            33_000L to "从出生那年就飘着"
        )
        val out = LyricsTextCleaner.clean(raw, track("晴天", "周杰倫"), convertToTraditional = false)
        assertEquals(listOf("故事的小黄花", "从出生那年就飘着"), out.map { it.text })
    }

    @Test
    fun `drops Japanese credit line`() {
        val raw = lines(0L to "作词 : 米津玄師", 500L to "作曲 : 米津玄師", 15_000L to "夢ならばどれほどよかったでしょう")
        val out = LyricsTextCleaner.clean(raw, track("Lemon", "米津玄師"), convertToTraditional = true)
        assertEquals(listOf("夢ならばどれほどよかったでしょう"), out.map { it.text })
    }

    @Test
    fun `keeps lyric lines that only look like credits later in the song`() {
        val raw = lines(10_000L to "第一句", 120_000L to "Lyrics: 寫給你的字")
        val out = LyricsTextCleaner.clean(raw, track("歌", "人"), convertToTraditional = false)
        assertEquals(2, out.size)
    }

    @Test
    fun `converts Simplified lyrics to Traditional`() {
        val raw = lines(10_000L to "徘徊着的 在路上的 你要走吗", 14_000L to "头发 发现 后来")
        val out = LyricsTextCleaner.clean(raw, track("平凡之路", "朴樹"), convertToTraditional = true)
        assertEquals(listOf("徘徊著的 在路上的 你要走嗎", "頭髮 發現 後來"), out.map { it.text })
    }

    @Test
    fun `converts lyrics that mix Simplified and Traditional`() {
        val raw = lines(10_000L to "徘徊着的 在路上的 你要走嗎", 14_000L to "易碎的 驕傲着")
        val out = LyricsTextCleaner.clean(raw, track("平凡之路", "朴樹"), convertToTraditional = true)
        assertEquals(listOf("徘徊著的 在路上的 你要走嗎", "易碎的 驕傲著"), out.map { it.text })
    }

    @Test
    fun `leaves Traditional and Japanese lyrics untouched`() {
        val trad = lines(
            10_000L to "故事的小黃花 從出生那年就飄著", 14_000L to "皇后 只有 台灣",
            18_000L to "攔路雨偏似雪花 飲泣的你凍嗎", 22_000L to "簡單點 說話的方式簡單點"
        )
        assertEquals(trad, LyricsTextCleaner.clean(trad, track("晴天", "周杰倫"), convertToTraditional = true))

        val jp = lines(10_000L to "会いたい 気持ち", 14_000L to "沈むように溶けてゆくように")
        assertEquals(jp, LyricsTextCleaner.clean(jp, track("夜に駆ける", "YOASOBI"), convertToTraditional = true))
    }

    @Test
    fun `conversion can be turned off`() {
        val raw = lines(10_000L to "徘徊着的")
        assertEquals(raw, LyricsTextCleaner.clean(raw, track("平凡之路", "朴樹"), convertToTraditional = false))
    }
}
