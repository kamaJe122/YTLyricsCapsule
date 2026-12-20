package com.ytlyricscapsule.app.lyrics

import com.ytlyricscapsule.app.model.LyricLine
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
                .replace(Regex("""<\d{1,2}:\d{2}(?:[.:]\d{1,3})?>"""), "") // Strip enhanced LRC word tags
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

        // Keep genuine timed entries (must contain at least one non-empty lyric line)
        val sorted = entries
            .sortedBy { it.startTimeMs }
            .distinctBy { "${it.startTimeMs}_${it.text}" }

        return if (sorted.any { it.text.isNotBlank() }) sorted else emptyList()
    }

    data class ActiveLineMatch(
        val index: Int,
        val currentText: String,
        val nextText: String,
        val lineProgress: Float,
        /** How long this line stays on screen (ms). */
        val lineDurationMs: Long = 0L,
        /** Song position (ms) at which the displayed line changes next, or null if none. */
        val nextChangeAtMs: Long? = null
    )

    fun findActiveLine(
        lines: List<LyricLine>,
        positionMs: Long,
        trackTitle: String = ""
    ): ActiveLineMatch? {
        if (lines.isEmpty()) return null

        // Skip leading blank spacer lines at 00:00 if actual first sung line starts later
        val firstSungIdx = lines.indexOfFirst { it.text.isNotBlank() }.takeIf { it >= 0 } ?: 0
        val firstSungLine = lines[firstSungIdx]

        // Before the first sung lyric timestamp: show instrumental intro indicator instead of jumping straight into line 1!
        if (positionMs < firstSungLine.startTimeMs) {
            val remainingIntroMs = firstSungLine.startTimeMs - positionMs
            val progress = if (firstSungLine.startTimeMs > 0L) {
                (positionMs.toFloat() / firstSungLine.startTimeMs.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val introDisplay = if (remainingIntroMs <= 1200L) {
                "♪ 準備：${firstSungLine.text}"
            } else if (trackTitle.isNotBlank()) {
                "♪ $trackTitle（前奏）"
            } else {
                "♪ 前奏演奏中..."
            }
            return ActiveLineMatch(
                index = -1,
                currentText = introDisplay,
                nextText = firstSungLine.text,
                lineProgress = progress,
                lineDurationMs = remainingIntroMs,
                nextChangeAtMs = if (remainingIntroMs > 1200L) firstSungLine.startTimeMs - 1200L else firstSungLine.startTimeMs
            )
        }

        // Binary search for latest line with startTimeMs <= positionMs
        var low = 0
        var high = lines.lastIndex
        var foundIdx = firstSungIdx

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].startTimeMs <= positionMs) {
                foundIdx = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        val current = lines[foundIdx]
        val nextNonBlank = lines.subList(foundIdx + 1, lines.size).firstOrNull { it.text.isNotBlank() }
        val immediateNext = lines.getOrNull(foundIdx + 1)
        val endMs = immediateNext?.startTimeMs ?: (current.startTimeMs + 4500L)
        val span = max(400L, endMs - current.startTimeMs)
        val progress = ((positionMs - current.startTimeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)

        val displayCurrent = current.text.ifBlank { "♪ 間奏中..." }
        return ActiveLineMatch(
            index = foundIdx,
            currentText = displayCurrent,
            nextText = nextNonBlank?.text.orEmpty(),
            lineProgress = progress,
            lineDurationMs = span,
            nextChangeAtMs = immediateNext?.startTimeMs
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

        val maxUnitsPerChunk = 11
        val chunks = mutableListOf<String>()
        val sb = StringBuilder()
        var currentUnits = 0

        var i = 0
        while (i < trimmed.length) {
            val ch = trimmed[i]
            val charUnits = if (ch.code > 0x2E7F) 2 else 1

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

        val effectiveProgress = (lineProgress * 1.12f).coerceIn(0f, 0.999f)
        val idx = min(validChunks.lastIndex, (effectiveProgress * validChunks.size).toInt())
        return validChunks[idx]
    }
}
