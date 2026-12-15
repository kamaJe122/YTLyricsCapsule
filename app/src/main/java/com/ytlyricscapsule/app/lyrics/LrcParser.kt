package com.ytlyricscapsule.app.lyrics

import com.ytlyricscapsule.app.model.LyricLine
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

object LrcParser {

    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTagRegex = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parseSyncedLrc(lrcContent: String): List<LyricLine> {
        if (lrcContent.isBlank()) return emptyList()

        var globalOffsetMs = 0L
        offsetTagRegex.find(lrcContent)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let {
            globalOffsetMs = it
        }

        val entries = mutableListOf<LyricLine>()

        for (rawLine in lrcContent.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            val lastMatch = matches.last()
            val lyricText = line.substring(lastMatch.range.last + 1)
                .trim()
                .replace(Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>"""), "") // Strip enhanced LRC word tags if present
                .trim()

            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fractionRaw = match.groupValues.getOrNull(3).orEmpty()
                val millis = when (fractionRaw.length) {
                    0 -> 0L
                    1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fractionRaw.take(3).toLongOrNull() ?: 0L
                }

                val timestampMs = max(0L, minutes * 60_000L + seconds * 1000L + millis - globalOffsetMs)
                entries.add(LyricLine(startTimeMs = timestampMs, text = lyricText))
            }
        }

        return entries
            .sortedBy { it.startTimeMs }
            .distinctBy { "${it.startTimeMs}_${it.text}" }
    }

    /**
     * Fallback when only unsynced plain lyrics are available: evenly spaces lines across duration.
     */
    fun buildEstimatedLinesFromPlainLyrics(plainLyrics: String, durationMs: Long): List<LyricLine> {
        val cleanLines = plainLyrics.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("[") }
        if (cleanLines.isEmpty()) return emptyList()

        val effectiveDuration = if (durationMs > 15_000L) durationMs - 5_000L else cleanLines.size * 3500L
        val stepMs = max(2200L, effectiveDuration / cleanLines.size)
        return cleanLines.mapIndexed { index, text ->
            LyricLine(startTimeMs = index * stepMs, text = text)
        }
    }

    data class ActiveLineMatch(
        val index: Int,
        val currentText: String,
        val nextText: String,
        val lineProgress: Float
    )

    fun findActiveLine(lines: List<LyricLine>, positionMs: Long): ActiveLineMatch? {
        if (lines.isEmpty()) return null

        // Binary search for latest line with startTimeMs <= positionMs
        var low = 0
        var high = lines.lastIndex
        var foundIdx = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startTimeMs <= positionMs) {
                foundIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        if (foundIdx == -1) {
            val firstStart = lines.first().startTimeMs
            val progress = if (firstStart > 0) (positionMs.toFloat() / firstStart).coerceIn(0f, 1f) else 0f
            return ActiveLineMatch(
                index = -1,
                currentText = "♪ ${lines.first().text}",
                nextText = lines.getOrNull(1)?.text.orEmpty(),
                lineProgress = progress
            )
        }

        val current = lines[foundIdx]
        val next = lines.getOrNull(foundIdx + 1)
        val endMs = next?.startTimeMs ?: (current.startTimeMs + 4500L)
        val span = max(400L, endMs - current.startTimeMs)
        val progress = ((positionMs - current.startTimeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)

        val displayCurrent = current.text.ifBlank { "♪ ・・・" }
        return ActiveLineMatch(
            index = foundIdx,
            currentText = displayCurrent,
            nextText = next?.text.orEmpty(),
            lineProgress = progress
        )
    }

    /**
     * Android 16 Native Live Update Status Chip has a strict 96dp width budget
     * (and hides text altogether if less than 50% of the string fits!).
     * This helper segments longer lyric lines into ~6 CJK / ~10 Latin visual units
     * and steps through them smoothly in sync with [lineProgress].
     */
    fun computeNativeStatusChipSegment(fullLine: String, lineProgress: Float): String {
        val trimmed = fullLine.trim()
        if (trimmed.isEmpty()) return "♪"

        // Estimate visual width units: CJK/fullwidth = 2 units, ASCII = 1 unit. Target <= 11 units (~5.5 CJK chars).
        val maxUnitsPerChunk = 11
        val chunks = mutableListOf<String>()
        val sb = StringBuilder()
        var currentUnits = 0

        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            val charUnits = if (ch.code > 0x2E7F) 2 else 1

            // Prefer breaking on whitespace for Latin words
            if (currentUnits + charUnits > maxUnitsPerChunk && sb.isNotEmpty()) {
                val spaceIdx = sb.lastIndexOf(' ')
                if (spaceIdx >= sb.length / 2 && ch.code <= 0x2E7F) {
                    chunks.add(sb.substring(0, spaceIdx).trim())
                    val leftover = sb.substring(spaceIdx + 1)
                    sb.clear()
                    sb.append(leftover)
                    currentUnits = leftover.fold(0) { acc, c -> acc + if (c.code > 0x2E7F) 2 else 1 }
                } else {
                    chunks.add(sb.toString().trim())
                    sb.clear()
                    currentUnits = 0
                }
            }

            if (!(sb.isEmpty() && ch == ' ')) {
                sb.append(ch)
                currentUnits += charUnits
            }
            i++
        }
        if (sb.isNotEmpty()) {
            chunks.add(sb.toString().trim())
        }

        val validChunks = chunks.filter { it.isNotEmpty() }
        if (validChunks.isEmpty()) return "♪"
        if (validChunks.size == 1) return validChunks.first()

        // Advance slightly ahead of raw end so the last segment has plenty of reading time
        val effectiveProgress = (lineProgress * 1.12f).coerceIn(0f, 0.999f)
        val idx = min(validChunks.lastIndex, (effectiveProgress * validChunks.size).toInt())
        return validChunks[idx]
    }
}
