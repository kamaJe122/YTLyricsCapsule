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

    private val cacheDir = File(context.applicationContext.filesDir, "lyrics_cache").apply {
        if (!exists()) mkdirs()
    }

    suspend fun fetchLyrics(track: TrackInfo): LyricsLoadStatus = withContext(Dispatchers.IO) {
        if (track.cleanTitle.isBlank()) return@withContext LyricsLoadStatus.NotFound(track)

        // 1. Check local disk cache first
        readFromCache(track)?.let { return@withContext it }

        // 2. Query LRCLIB exact endpoint if artist & title both exist
        if (track.cleanArtist.isNotBlank()) {
            queryLrcLibExact(track)?.let { result ->
                saveToCache(track, result)
                return@withContext result
            }
        }

        // 3. Query LRCLIB search endpoint with cleanArtist + cleanTitle
        val primaryQuery = listOf(track.cleanArtist, track.cleanTitle)
            .filter { it.isNotBlank() }
            .joinToString(" ")
        queryLrcLibSearch(track, primaryQuery)?.let { result ->
            saveToCache(track, result)
            return@withContext result
        }

        // 4. Fallback search with title only (handles YouTube channels whose name isn't the singer)
        if (track.cleanArtist.isNotBlank() && track.cleanTitle.length >= 2) {
            queryLrcLibSearch(track, track.cleanTitle)?.let { result ->
                saveToCache(track, result)
                return@withContext result
            }
        }

        LyricsLoadStatus.NotFound(track)
    }

    fun clearCache(): Int {
        val files = cacheDir.listFiles() ?: return 0
        var deleted = 0
        for (f in files) {
            if (f.delete()) deleted++
        }
        return deleted
    }

    private fun queryLrcLibExact(track: TrackInfo): LyricsLoadStatus.Loaded? {
        return runCatching {
            val titleEnc = encode(track.cleanTitle)
            val artistEnc = encode(track.cleanArtist)
            val durationParam = if (track.durationMs > 5_000L) "&duration=${track.durationMs / 1000}" else ""
            val url = "https://lrclib.net/api/get?track_name=$titleEnc&artist_name=$artistEnc$durationParam"

            val body = httpGet(url) ?: return null
            val obj = JSONObject(body)
            parseCandidateJson(track, obj, "LRCLIB")
        }.getOrNull()
    }

    private fun queryLrcLibSearch(track: TrackInfo, query: String): LyricsLoadStatus.Loaded? {
        return runCatching {
            val url = "https://lrclib.net/api/search?q=${encode(query)}"
            val body = httpGet(url) ?: return null
            val arr = JSONArray(body)
            if (arr.length() == 0) return null

            val targetSec = track.durationMs / 1000.0
            var bestObj: JSONObject? = null
            var bestScore = Int.MIN_VALUE

            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val hasSynced = !item.optString("syncedLyrics").isNullOrBlank()
                val hasPlain = !item.optString("plainLyrics").isNullOrBlank()
                if (!hasSynced && !hasPlain) continue

                var score = 0
                if (hasSynced) score += 100

                val itemTitle = item.optString("trackName", "")
                val itemArtist = item.optString("artistName", "")
                val itemDuration = item.optDouble("duration", 0.0)

                if (itemTitle.equals(track.cleanTitle, ignoreCase = true)) {
                    score += 50
                } else if (itemTitle.contains(track.cleanTitle, ignoreCase = true) ||
                    track.cleanTitle.contains(itemTitle, ignoreCase = true)
                ) {
                    score += 25
                }

                if (track.cleanArtist.isNotBlank()) {
                    if (itemArtist.equals(track.cleanArtist, ignoreCase = true)) {
                        score += 40
                    } else if (itemArtist.contains(track.cleanArtist, ignoreCase = true) ||
                        track.cleanArtist.contains(itemArtist, ignoreCase = true)
                    ) {
                        score += 20
                    }
                }

                if (targetSec > 5 && itemDuration > 5) {
                    val diff = abs(targetSec - itemDuration)
                    score += when {
                        diff <= 2.5 -> 45
                        diff <= 6.0 -> 25
                        diff <= 15.0 -> 5
                        else -> -25
                    }
                }

                if (score > bestScore) {
                    bestScore = score
                    bestObj = item
                }
            }

            bestObj?.let { parseCandidateJson(track, it, "LRCLIB Search") }
        }.getOrNull()
    }

    private fun parseCandidateJson(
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

        val plain = obj.optString("plainLyrics", "").trim()
        if (plain.isNotEmpty() && plain != "null") {
            val estimated = LrcParser.buildEstimatedLinesFromPlainLyrics(plain, track.durationMs)
            if (estimated.isNotEmpty()) {
                return LyricsLoadStatus.Loaded(
                    track = track,
                    lines = estimated,
                    isSynced = false,
                    source = "$sourceName (估算時間軸)"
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
                setRequestProperty("User-Agent", "YTLyricsCapsule-Android/1.0 (https://github.com/ytlyricscapsule)")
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
            val isSynced = json.optBoolean("isSynced", true)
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
            if (lines.isEmpty()) null else LyricsLoadStatus.Loaded(track, lines, isSynced, "$source • 快取")
        }.getOrNull()
    }

    private fun saveToCache(track: TrackInfo, loaded: LyricsLoadStatus.Loaded) {
        runCatching {
            val arr = JSONArray()
            for (line in loaded.lines) {
                arr.put(JSONObject().put("t", line.startTimeMs).put("s", line.text))
            }
            val root = JSONObject()
                .put("isSynced", loaded.isSynced)
                .put("source", loaded.source)
                .put("lines", arr)
            cacheFileFor(track).writeText(root.toString(), Charsets.UTF_8)
        }
    }
}
