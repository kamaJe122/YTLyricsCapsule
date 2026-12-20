package com.ytlyricscapsule.app.lyrics

import android.content.Context
import com.ytlyricscapsule.app.model.LyricLine
import com.ytlyricscapsule.app.model.LyricsLoadStatus
import com.ytlyricscapsule.app.model.TrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs

class LyricsRepository(context: Context) {

    // v3: purge older caches, which could hold lyrics matched to a different cut of the song
    // (up to 16–20s longer/shorter), the main cause of lyrics running early or late.
    private val cacheDir = File(context.applicationContext.filesDir, "lyrics_cache_v3").apply {
        if (!exists()) mkdirs()
        for (legacy in listOf("lyrics_cache", "lyrics_cache_v2")) {
            val dir = File(context.applicationContext.filesDir, legacy)
            if (dir.exists()) runCatching { dir.deleteRecursively() }
        }
    }

    suspend fun fetchLyrics(track: TrackInfo): LyricsLoadStatus = withContext(Dispatchers.IO) {
        if (track.cleanTitle.isBlank()) return@withContext LyricsLoadStatus.NotFound(track)

        // 1. Check local v2 disk cache (strictly time-synced LRC only)
        readFromCache(track)?.let { return@withContext it }

        // 2. Query LRCLIB exact endpoint ONLY if it returns real syncedLyrics with matching duration
        if (track.cleanArtist.isNotBlank()) {
            queryLrcLibExactSynced(track)?.let { result ->
                saveToCache(track, result)
                return@withContext result
            }
        }

        // 3. Build prioritized search queries (handles bilingual Taiwan YT Music titles like "晴天 Sunny Day")
        val titleVariants = extractTitleVariants(track.cleanTitle)
        val artistVariants = extractArtistVariants(track.cleanArtist)

        val searchQueries = LinkedHashSet<String>()
        for (t in titleVariants) {
            for (a in artistVariants) {
                if (a.isNotBlank()) searchQueries.add("$a $t")
            }
            searchQueries.add(t)
        }

        for (query in searchQueries.take(5)) {
            queryLrcLibSearchSynced(track, titleVariants, artistVariants, query)?.let { result ->
                saveToCache(track, result)
                return@withContext result
            }
        }

        LyricsLoadStatus.NotFound(track)
    }

    fun evictTrackCache(track: TrackInfo) {
        runCatching {
            val f = cacheFileFor(track)
            if (f.exists()) f.delete()
        }
    }

    fun clearCache(): Int {
        val files = cacheDir.listFiles() ?: return 0
        var deleted = 0
        for (f in files) {
            if (f.delete()) deleted++
        }
        return deleted
    }

    private fun queryLrcLibExactSynced(track: TrackInfo): LyricsLoadStatus.Loaded? {
        return runCatching {
            val titleEnc = encode(track.cleanTitle)
            val artistEnc = encode(track.cleanArtist)
            val durationParam = if (track.durationMs > 5_000L) "&duration=${track.durationMs / 1000}" else ""
            val url = "https://lrclib.net/api/get?track_name=$titleEnc&artist_name=$artistEnc$durationParam"

            val body = httpGet(url) ?: return null
            val obj = JSONObject(body)

            // Reject a different cut of the song (MV intro, radio edit…): its timestamps would drift.
            val itemDurationSec = obj.optDouble("duration", 0.0)
            val targetSec = track.durationMs / 1000.0
            if (targetSec > 10.0 && itemDurationSec > 10.0 && abs(targetSec - itemDurationSec) > MAX_EXACT_DURATION_DIFF_SEC) {
                return null
            }

            parseSyncedOnly(track, obj, "LRCLIB 精準同步")
        }.getOrNull()
    }

    private fun queryLrcLibSearchSynced(
        track: TrackInfo,
        titleVariants: List<String>,
        artistVariants: List<String>,
        query: String
    ): LyricsLoadStatus.Loaded? {
        return runCatching {
            val url = "https://lrclib.net/api/search?q=${encode(query)}"
            val body = httpGet(url) ?: return null
            val arr = JSONArray(body)
            if (arr.length() == 0) return null

            val targetSec = track.durationMs / 1000.0
            val normalizedTitleTargets = titleVariants.map { normalizeForCompare(it) }.filter { it.isNotEmpty() }
            val normalizedArtistTargets = artistVariants.map { normalizeForCompare(it) }.filter { it.isNotEmpty() }

            var bestObj: JSONObject? = null
            var bestScore = Int.MIN_VALUE

            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val synced = item.optString("syncedLyrics", "").trim()
                if (synced.isEmpty() || synced == "null") continue // Strictly require time-synced LRC!

                val itemTitleRaw = item.optString("trackName", "")
                val itemArtistRaw = item.optString("artistName", "")
                val itemDuration = item.optDouble("duration", 0.0)

                val normItemTitle = normalizeForCompare(itemTitleRaw)
                if (normItemTitle.isEmpty()) continue

                // MANDATORY title similarity check: never match a different song by the same singer!
                val titleScore = computeTitleMatchScore(normItemTitle, normalizedTitleTargets)
                if (titleScore <= 0) continue

                // Strict duration guard when track duration is known
                var durationScore = 0
                if (targetSec > 10.0 && itemDuration > 10.0) {
                    val diff = abs(targetSec - itemDuration)
                    if (diff > MAX_SEARCH_DURATION_DIFF_SEC) continue // Different cut → timestamps would be off
                    durationScore = when {
                        diff <= 1.8 -> 95
                        diff <= 4.0 -> 65
                        else -> 20
                    }
                }

                var artistScore = 0
                val normItemArtist = normalizeForCompare(itemArtistRaw)
                if (normalizedArtistTargets.isNotEmpty() && normItemArtist.isNotEmpty()) {
                    artistScore = when {
                        normalizedArtistTargets.any { it == normItemArtist } -> 55
                        normalizedArtistTargets.any { normItemArtist.contains(it) || it.contains(normItemArtist) } -> 35
                        else -> -15
                    }
                }

                val totalScore = titleScore + durationScore + artistScore
                if (totalScore > bestScore) {
                    bestScore = totalScore
                    bestObj = item
                }
            }

            if (bestScore < 35) return null
            bestObj?.let { parseSyncedOnly(track, it, "LRCLIB 時間軸同步") }
        }.getOrNull()
    }

    private fun computeTitleMatchScore(
        normCandidate: String,
        normTargets: List<String>
    ): Int {
        var best = 0
        for (target in normTargets) {
            if (target == normCandidate) {
                best = maxOf(best, 100)
            } else if (target.length >= 2 && (normCandidate.startsWith(target) || target.startsWith(normCandidate))) {
                best = maxOf(best, 70)
            } else if (target.length >= 3 && (normCandidate.contains(target) || target.contains(normCandidate))) {
                best = maxOf(best, 50)
            }
        }
        return best
    }

    internal fun extractTitleVariants(cleanTitle: String): List<String> {
        val variants = LinkedHashSet<String>()
        val trimmed = cleanTitle.trim()
        if (trimmed.isEmpty()) return emptyList()
        variants.add(trimmed)

        // Strip parenthetical subtitle e.g. "晴天 (Sunny Day)" -> "晴天"
        val withoutParens = trimmed.replace(Regex("""[\(\[（【][^)\]）】]*[\)\]）】]"""), "").trim()
        if (withoutParens.length >= 2) variants.add(withoutParens)

        // Split mixed CJK + English title e.g. "晴天 Sunny Day" -> "晴天" and "Sunny Day"
        val cjkPart = Regex("""[\p{IsHan}\p{IsHiragana}\p{IsKatakana}\p{IsHangul}]+(?:\s*[\p{IsHan}\p{IsHiragana}\p{IsKatakana}\p{IsHangul}]+)*""")
            .find(withoutParens)?.value?.trim().orEmpty()
        val latinPart = Regex("""[A-Za-z0-9][A-Za-z0-9\s'&.,!?-]{2,}""")
            .find(withoutParens)?.value?.trim().orEmpty()

        if (cjkPart.length >= 2) variants.add(cjkPart)
        if (latinPart.length >= 3) variants.add(latinPart)

        return variants.toList()
    }

    private fun extractArtistVariants(cleanArtist: String): List<String> {
        val variants = LinkedHashSet<String>()
        val trimmed = cleanArtist.trim()
        if (trimmed.isEmpty()) return emptyList()
        variants.add(trimmed)

        val cjkPart = Regex("""[\p{IsHan}\p{IsHiragana}\p{IsKatakana}\p{IsHangul}]+""")
            .find(trimmed)?.value?.trim().orEmpty()
        val latinPart = Regex("""[A-Za-z][A-Za-z0-9\s'&.-]{2,}""")
            .find(trimmed)?.value?.trim().orEmpty()

        if (cjkPart.length >= 2) variants.add(cjkPart)
        if (latinPart.length >= 3) variants.add(latinPart)

        return variants.toList()
    }

    private fun normalizeForCompare(s: String): String =
        s.lowercase()
            .replace(Regex("""[\(\[（【][^)\]）】]*[\)\]）】]"""), "")
            .replace(Regex("""[^\p{L}\p{N}]"""), "")
            .trim()

    private fun parseSyncedOnly(
        track: TrackInfo,
        obj: JSONObject,
        sourceName: String
    ): LyricsLoadStatus.Loaded? {
        val synced = obj.optString("syncedLyrics", "").trim()
        if (synced.isNotEmpty() && synced != "null") {
            val parsed = LrcParser.parseSyncedLrc(synced)
            if (parsed.isNotEmpty()) {
                return LyricsLoadStatus.Loaded(
                    track = track,
                    lines = parsed,
                    isSynced = true,
                    source = sourceName
                )
            }
        }
        return null
    }

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", "YTLyricsCapsule-Android/1.3 (https://github.com/kamaJe122/YTLyricsCapsule)")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun encode(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun cacheFileFor(track: TrackInfo): File {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(track.uniqueKey.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
        return File(cacheDir, "$digest.json")
    }

    private fun readFromCache(track: TrackInfo): LyricsLoadStatus.Loaded? {
        return runCatching {
            val file = cacheFileFor(track)
            if (!file.exists()) return null
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val isSynced = json.optBoolean("isSynced", false)
            if (!isSynced) {
                file.delete()
                return null
            }
            val source = json.optString("source", "快取")
            val arr = json.getJSONArray("lines")
            val lines = ArrayList<LyricLine>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                lines.add(
                    LyricLine(
                        startTimeMs = item.getLong("t"),
                        text = item.getString("s")
                    )
                )
            }
            if (lines.isEmpty()) null else LyricsLoadStatus.Loaded(track, lines, true, "$source • 快取")
        }.getOrNull()
    }

    private fun saveToCache(track: TrackInfo, loaded: LyricsLoadStatus.Loaded) {
        if (!loaded.isSynced) return
        runCatching {
            val arr = JSONArray()
            for (line in loaded.lines) {
                arr.put(JSONObject().put("t", line.startTimeMs).put("s", line.text))
            }
            val root = JSONObject()
                .put("isSynced", true)
                .put("source", loaded.source)
                .put("lines", arr)
            cacheFileFor(track).writeText(root.toString(), Charsets.UTF_8)
        }
    }

    private companion object {
        /** Same recording on LRCLIB vs YouTube Music normally differs by ≤ 2–3 s. */
        const val MAX_EXACT_DURATION_DIFF_SEC = 5.0
        const val MAX_SEARCH_DURATION_DIFF_SEC = 6.0
    }
}
