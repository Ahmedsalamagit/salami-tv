package com.salama.tv.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class ImdbRating(
    val rating: String,          // "7.8"
    val votes: String?,          // "1,234,567"
    val imdbId: String?,         // "tt1234567"
    val rottenTomatoes: String?, // "92%"
)

/**
 * IMDb ratings via OMDb (free key from omdbapi.com, 1,000 lookups/day).
 * Provider titles are messy ("EN - Dune: Part Two (2024) 4K"), so they're cleaned up
 * and matched by title + year, then by title alone. Results — including "not found" —
 * are cached on disk so the daily limit is rarely touched.
 */
class Ratings(private val context: Context, private val http: OkHttpClient, private val prefs: Prefs) {

    @Serializable
    private data class Entry(
        val rating: String? = null,
        val votes: String? = null,
        val id: String? = null,
        val rt: String? = null,
        val at: Long = 0,
    )

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val file = File(context.filesDir, "imdb_cache.json")
    private val cache = ConcurrentHashMap<String, Entry>()
    private val lock = Mutex()
    private var loaded = false
    @Volatile private var keyRejected = false
    /** Set when OMDb says the daily limit is used up; we stop asking until then. */
    @Volatile private var pausedUntil = 0L

    private class LimitReached : Exception()

    suspend fun lookup(type: String, name: String, year: String?, imdbId: String? = null): ImdbRating? {
        val key = prefs.omdbKey.first()
        if (key.isBlank() || keyRejected) return null
        ensureLoaded()
        val (title, parsedYear) = cleanTitle(name)
        val y = year?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) } ?: parsedYear
        val cacheKey = imdbId ?: "$type|${title.lowercase()}|${y.orEmpty()}"

        if (System.currentTimeMillis() < pausedUntil) return cache[cacheKey]?.toRating()

        cache[cacheKey]?.let { e ->
            val age = System.currentTimeMillis() - e.at
            val fresh = if (e.rating != null) age < 30L * DAY else age < 7L * DAY
            if (fresh) return e.toRating()
        }

        val entry = try {
            withContext(Dispatchers.IO) {
                if (imdbId != null) query(key, mapOf("i" to imdbId))
                else query(key, buildMap {
                    put("t", title); put("type", type); if (y != null) put("y", y)
                }) ?: if (y != null) query(key, mapOf("t" to title, "type" to type)) else null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: LimitReached) {
            pausedUntil = System.currentTimeMillis() + 60 * 60 * 1000L // try again in an hour
            return cache[cacheKey]?.toRating()
        } catch (e: Exception) {
            return cache[cacheKey]?.toRating() // offline: use whatever we had, cache nothing
        }
        val stored = (entry ?: Entry()).copy(at = System.currentTimeMillis())
        cache[cacheKey] = stored
        persist()
        return stored.toRating()
    }

    /** Clears the "bad key" flag after the user changes their key. */
    fun keyChanged() {
        keyRejected = false
    }

    private fun Entry.toRating(): ImdbRating? = rating?.let { ImdbRating(it, votes, id, rt) }

    private fun query(key: String, params: Map<String, String>): Entry? {
        val url = "https://www.omdbapi.com/".toHttpUrl().newBuilder().apply {
            addQueryParameter("apikey", key)
            params.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()
        val text = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            r.body?.string().orEmpty()
        }
        val obj = json.parseToJsonElement(text) as? JsonObject ?: throw java.io.IOException("Bad OMDb response")
        if (obj.str("Response") != "True") {
            val error = obj.str("Error").orEmpty()
            when {
                // Daily limit used up: not a "not found", so don't cache anything.
                error.contains("limit", ignoreCase = true) -> throw LimitReached()
                error.contains("API key", ignoreCase = true) -> {
                    keyRejected = true
                    throw java.io.IOException(error)
                }
                else -> return null // genuinely not found → cached as a miss
            }
        }
        val rating = obj.str("imdbRating")?.takeIf { it != "N/A" } ?: return null
        val rt = (obj["Ratings"] as? kotlinx.serialization.json.JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.str("Source") == "Rotten Tomatoes" }
            ?.str("Value")
        return Entry(
            rating = rating,
            votes = obj.str("imdbVotes")?.takeIf { it != "N/A" },
            id = obj.str("imdbID"),
            rt = rt,
        )
    }

    private suspend fun ensureLoaded() {
        if (loaded) return
        lock.withLock {
            if (loaded) return
            withContext(Dispatchers.IO) {
                runCatching {
                    if (file.exists()) cache.putAll(json.decodeFromString<Map<String, Entry>>(file.readText()))
                }
            }
            loaded = true
        }
    }

    private suspend fun persist() {
        withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching {
                    val tmp = File(file.parentFile, "imdb_cache.tmp")
                    tmp.writeText(json.encodeToString(HashMap(cache)))
                    tmp.renameTo(file)
                }
            }
        }
    }

    companion object {
        private const val DAY = 24L * 60 * 60 * 1000

        private val LEADING_TAG = Regex("""^\s*(\[[^\]]*]|\|[^|]*\||\([A-Z]{2,4}\)|[A-Z]{2,3}(-[A-Z]{2})?\s*[-|:▎]|4K\s*[-|:]|VOD\s*[-|:])\s*""")
        private val YEAR = Regex("""[(\[]\s*((19|20)\d{2})\s*[)\]]|\s-\s((19|20)\d{2})\s*$|\s((19|20)\d{2})\s*$""")
        private val TRAILING_JUNK = Regex(
            """(\s*[-|]?\s*(4K|UHD|FHD|HD|SD|HEVC|H\.?26[45]|x26[45]|1080p|720p|2160p|HDR|DV|MULTI(-?SUB)?|SUB|DUAL|VOSTFR|\[.*?]|\(.*?\)))+\s*$""",
            RegexOption.IGNORE_CASE,
        )

        /** "EN - Dune: Part Two (2024) 4K" → ("Dune: Part Two", "2024") */
        fun cleanTitle(raw: String): Pair<String, String?> {
            var s = raw.trim()
            repeat(3) { s = LEADING_TAG.replace(s, "") }
            val year = YEAR.find(s)?.groupValues?.let { g -> g[1].ifEmpty { g[3] }.ifEmpty { g[5] } }?.ifEmpty { null }
            s = YEAR.replace(s, " ")
            s = TRAILING_JUNK.replace(s, "")
            s = s.replace(Regex("""\s{2,}"""), " ").trim().trimEnd('-', '|', ':').trim()
            return (s.ifEmpty { raw.trim() }) to year
        }
    }
}
