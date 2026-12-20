package com.ytlyricscapsule.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserAndTrackCleanerTest {

    @Test
    fun `cleans YouTube MV title and extracts artist and track`() {
        val info = TrackCleaner.buildTrackInfo(
            packageName = "com.google.android.youtube",
            rawTitle = "周杰倫 Jay Chou【晴天 Sunny Day】-Official Music Video",
            rawArtist = "杰威爾音樂 JVR Music Official",
            album = "",
            durationMs = 269_000L
        )
        assertEquals("晴天 Sunny Day", info.cleanTitle)
        assertEquals("周杰倫 Jay Chou", info.cleanArtist)
    }

    @Test
    fun `strips YouTube Music Topic suffix`() {
        val info = TrackCleaner.buildTrackInfo(
            packageName = "com.google.android.apps.youtube.music",
            rawTitle = "Idol (Official Audio)",
            rawArtist = "YOASOBI - Topic",
            album = "Idol",
            durationMs = 213_000L
        )
        assertEquals("Idol", info.cleanTitle)
        assertEquals("YOASOBI", info.cleanArtist)
    }

    @Test
    fun `parses synced LRC timestamps, shows intro before first line, and finds active line`() {
        val sampleLrc = """
            [00:10.50]故事的小黃花
            [00:14.20]從出生那年就飄著
            [00:18.00]童年的盪鞦韆
        """.trimIndent()

        val lines = LrcParser.parseSyncedLrc(sampleLrc)
        assertEquals(3, lines.size)
        assertEquals(10_500L, lines[0].startTimeMs)
        assertEquals("故事的小黃花", lines[0].text)

        // During early intro (2.0s < 10.5s), must show intro label instead of premature lyric line 1
        val introMatch = LrcParser.findActiveLine(lines, 2_000L, "晴天")
        assertNotNull(introMatch)
        assertTrue(introMatch!!.currentText.contains("前奏"))
        assertEquals("故事的小黃花", introMatch.nextText)

        // At 15.0s, must match line 2 accurately
        val match = LrcParser.findActiveLine(lines, 15_000L, "晴天")
        assertNotNull(match)
        assertEquals("從出生那年就飄著", match!!.currentText)
        assertEquals("童年的盪鞦韆", match.nextText)
    }

    @Test
    fun `segments long CJK line into Android 16 96dp status chip chunks`() {
        val longLine = "從出生那年就飄著童年的盪鞦韆隨記憶一直晃到現在"
        val startChunk = LrcParser.computeNativeStatusChipSegment(longLine, 0.05f)
        val endChunk = LrcParser.computeNativeStatusChipSegment(longLine, 0.92f)

        assertTrue(startChunk.length in 1..6)
        assertTrue(endChunk.length in 1..6)
        assertTrue(startChunk != endChunk)
    }

    @Test
    fun `reports line duration and next change time for precise ticks`() {
        val lines = LrcParser.parseSyncedLrc("[00:10.00]第一句\n[00:13.50]第二句\n[00:20.00]第三句")

        val match = LrcParser.findActiveLine(lines, 12_000L, "測試")!!
        assertEquals("第一句", match.currentText)
        assertEquals(3_500L, match.lineDurationMs)
        assertEquals(13_500L, match.nextChangeAtMs)

        // Intro: the display switches to the "準備：" hint 1.2s before the first line
        val intro = LrcParser.findActiveLine(lines, 2_000L, "測試")!!
        assertEquals(8_800L, intro.nextChangeAtMs)

        // Last line has no next change
        val last = LrcParser.findActiveLine(lines, 25_000L, "測試")!!
        assertEquals(null, last.nextChangeAtMs)
    }
}
