package com.salama.tv.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

/**
 * Talks to the Xtream Codes player_api.php.
 *
 * Reliability strategy:
 *  - Big lists are downloaded straight to disk, then stream-parsed (low memory).
 *  - Disk copies are reused for [LIST_TTL_MS], so the app opens instantly.
 *  - If the server is down, the last good copy is used instead of showing an error.
 *  - Results are memoised in memory and concurrent loads of the same thing are de-duplicated.
 */
class XtreamRepository(private val context: Context, private val http: OkHttpClient) {

    @Volatile
    var account: Account? = null
        private set

    private val mem = ConcurrentHashMap<String, Any>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    private val epgCache = ConcurrentHashMap<Int, Pair<Long, List<EpgEntry>>>()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun setAccount(a: Account?) {
        if (a != account) {
            account = a
            mem.clear()
            epgCache.clear()
        }
    }

    private fun acc(): Account = account ?: throw IOException("Not signed in")

    // ------------------------------------------------------------------ login

    suspend fun login(a: Account): AccountInfo = withContext(Dispatchers.IO) {
        val url = try {
            apiUrl(a, null)
        } catch (e: IllegalArgumentException) {
            throw IOException("That server address doesn't look right")
        }
        val text = http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Server returned HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        val obj = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: throw IOException("This doesn't look like an Xtream Codes server")
        val ui = obj.obj("user_info") ?: throw IOException("Login failed — check your details")
        if (ui.int("auth") == 0) throw IOException("Wrong username or password")
        val status = ui.str("status")
        if (status != null && status.equals("Disabled", true)) throw IOException("This account is disabled")
        AccountInfo(
            status = status,
            expiresAtMs = ui.long("exp_date")?.times(1000),
            maxConnections = ui.int("max_connections"),
            activeConnections = ui.int("active_cons"),
            isTrial = ui.str("is_trial") == "1",
        )
    }

    suspend fun accountInfo(): AccountInfo = login(acc())

    /**
     * Logs in, and if an https:// address fails the TLS handshake (classic symptom:
     * "Unable to parse TLS packet header" because the port only speaks plain HTTP),
     * retries the same host and port over http://. Returns the address that worked.
     */
    suspend fun loginResolving(a: Account): Pair<Account, AccountInfo> = try {
        a to login(a)
    } catch (e: SSLException) {
        if (a.server.startsWith("https://", ignoreCase = true)) {
            val plain = a.copy(server = "http://" + a.server.substring("https://".length))
            try {
                plain to login(plain)
            } catch (e2: SSLException) {
                throw IOException("Secure connection to the server failed. Check the address and port.")
            }
        } else {
            throw IOException("Secure connection to the server failed. Check the address and port.")
        }
    }

    // ------------------------------------------------------------------ catalog lists

    suspend fun liveCategories(force: Boolean = false): List<Category> =
        cached("live_cats", force) { parseList("get_live_categories", force) { it.toCategory() }.distinctBy { it.id } }

    suspend fun liveChannels(force: Boolean = false): List<LiveChannel> =
        cached("live", force) {
            var idx = 0
            parseList("get_live_streams", force) { m -> idx++; m.toLive(idx) }.distinctBy { it.streamId }
        }

    suspend fun vodCategories(force: Boolean = false): List<Category> =
        cached("vod_cats", force) { parseList("get_vod_categories", force) { it.toCategory() }.distinctBy { it.id } }

    suspend fun movies(force: Boolean = false): List<Movie> =
        cached("vod", force) { parseList("get_vod_streams", force) { it.toMovie() }.distinctBy { it.streamId } }

    suspend fun seriesCategories(force: Boolean = false): List<Category> =
        cached("series_cats", force) { parseList("get_series_categories", force) { it.toCategory() }.distinctBy { it.id } }

    suspend fun series(force: Boolean = false): List<Series> =
        cached("series", force) { parseList("get_series", force) { it.toSeries() }.distinctBy { it.seriesId } }

    @Suppress("UNCHECKED_CAST")
    private fun <T> memList(key: String): List<T> = (mem[key] as? List<T>).orEmpty()

    fun cachedLive(): List<LiveChannel> = memList("live")
    fun cachedMovies(): List<Movie> = memList("vod")
    fun cachedSeries(): List<Series> = memList("series")

    // ------------------------------------------------------------------ details

    suspend fun movieInfo(id: Int): MovieInfo = cached("vod_info_$id", false) {
        val base = cachedMovies().firstOrNull { it.streamId == id }
        val obj = getObject("get_vod_info", mapOf("vod_id" to id.toString()))
        val info = obj.obj("info") ?: EMPTY_OBJ
        val data = obj.obj("movie_data") ?: EMPTY_OBJ
        val name = base?.name ?: data.str("name") ?: info.str("name") ?: "Untitled"
        val movie = (base ?: Movie(
            streamId = id,
            name = name,
            poster = info.str("movie_image") ?: info.str("cover_big"),
            rating = info.dbl("rating"),
            categoryId = data.str("category_id"),
            ext = "mp4",
            added = data.long("added") ?: 0L,
            year = JsonParsing.YEAR_RE.find(name)?.groupValues?.get(1),
        )).let { m -> data.str("container_extension")?.let { m.copy(ext = it) } ?: m }

        MovieInfo(
            movie = movie,
            plot = info.str("plot") ?: info.str("description"),
            cast = info.str("cast") ?: info.str("actors"),
            director = info.str("director"),
            genre = info.str("genre"),
            releaseDate = info.str("releasedate") ?: info.str("release_date") ?: info.str("releaseDate"),
            durationSecs = info.int("duration_secs") ?: JsonParsing.parseDuration(info.str("duration")),
            backdrop = info.firstStr("backdrop_path"),
            poster = info.str("movie_image") ?: info.str("cover_big") ?: movie.poster,
            rating = info.dbl("rating")?.takeIf { it > 0 } ?: movie.rating,
            trailer = info.str("youtube_trailer") ?: info.str("trailer"),
            imdbId = (info.str("imdb_id") ?: info.str("imdb"))?.takeIf { it.startsWith("tt") },
        )
    }

    suspend fun seriesInfo(id: Int): SeriesInfo = cached("series_info_$id", false) {
        val base = cachedSeries().firstOrNull { it.seriesId == id }
        val obj = getObject("get_series_info", mapOf("series_id" to id.toString()))
        val info = obj.obj("info") ?: EMPTY_OBJ
        val eps = HashMap<Int, MutableList<Episode>>()

        fun add(e: JsonObject, seasonHint: Int?) {
            val epId = e.str("id") ?: return
            val epInfo = e.obj("info")
            val season = e.int("season") ?: seasonHint ?: 1
            val list = eps.getOrPut(season) { mutableListOf() }
            list += Episode(
                id = epId,
                season = season,
                episodeNum = e.int("episode_num") ?: (list.size + 1),
                title = e.str("title") ?: "Episode ${list.size + 1}",
                ext = e.str("container_extension") ?: "mp4",
                plot = epInfo?.str("plot"),
                image = epInfo?.str("movie_image") ?: epInfo?.str("cover_big"),
                durationSecs = epInfo?.int("duration_secs") ?: JsonParsing.parseDuration(epInfo?.str("duration")),
            )
        }

        when (val e = obj["episodes"]) {
            is JsonObject -> e.forEach { (k, v) ->
                (v as? JsonArray)?.forEach { (it as? JsonObject)?.let { o -> add(o, k.toIntOrNull()) } }
            }
            is JsonArray -> e.forEach { v ->
                when (v) {
                    is JsonArray -> v.forEach { (it as? JsonObject)?.let { o -> add(o, null) } }
                    is JsonObject -> add(v, null)
                    else -> Unit
                }
            }
            else -> Unit
        }

        SeriesInfo(
            seriesId = id,
            name = info.str("name") ?: base?.name ?: "Untitled",
            cover = info.str("cover") ?: base?.cover,
            backdrop = info.firstStr("backdrop_path"),
            plot = info.str("plot") ?: base?.plot,
            cast = info.str("cast"),
            director = info.str("director"),
            genre = info.str("genre") ?: base?.genre,
            releaseDate = info.str("releaseDate") ?: info.str("release_date") ?: info.str("releasedate"),
            rating = info.dbl("rating")?.takeIf { it > 0 } ?: base?.rating,
            episodes = eps.mapValues { (_, v) -> v.distinctBy { it.id }.sortedBy { it.episodeNum } }.toSortedMap(),
            trailer = info.str("youtube_trailer") ?: info.str("trailer"),
            imdbId = (info.str("imdb_id") ?: info.str("imdb"))?.takeIf { it.startsWith("tt") },
        )
    }

    suspend fun shortEpg(streamId: Int): List<EpgEntry> {
        epgCache[streamId]?.let { (time, list) ->
            if (System.currentTimeMillis() - time < 5 * 60_000) return list
        }
        val list = try {
            val obj = getObject("get_short_epg", mapOf("stream_id" to streamId.toString(), "limit" to "8"))
            val now = System.currentTimeMillis()
            (obj["epg_listings"] as? JsonArray).orEmpty().mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val start = o.long("start_timestamp")?.times(1000) ?: parseEpgDate(o.str("start")) ?: return@mapNotNull null
                val end = o.long("stop_timestamp")?.times(1000) ?: parseEpgDate(o.str("end") ?: o.str("stop")) ?: return@mapNotNull null
                EpgEntry(
                    title = JsonParsing.decodeMaybeBase64(o.str("title")),
                    description = JsonParsing.decodeMaybeBase64(o.str("description")),
                    startMs = start,
                    endMs = end,
                )
            }.filter { it.endMs > now }.sortedBy { it.startMs }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        epgCache[streamId] = System.currentTimeMillis() to list
        return list
    }

    // ------------------------------------------------------------------ search

    /**
     * Searches names. With [franco] on, Latin text also matches Arabic titles by sound
     * ("ana esmy ahmed" finds "انا اسمي احمد").
     */
    suspend fun search(query: String, franco: Boolean = false): SearchResults = withContext(Dispatchers.Default) {
        val q = query.trim()
        if (q.length < 2) return@withContext SearchResults()
        val qSkel = if (franco && !Franco.hasArabic(q)) Franco.skeleton(q).takeIf { it.length >= 2 } else null

        fun <T> find(list: List<T>, cacheKey: String, limit: Int, name: (T) -> String): List<T> {
            val skeletons = if (qSkel != null) skeletonsFor(cacheKey, list, name) else null
            val out = ArrayList<T>()
            for (idx in list.indices) {
                val item = list[idx]
                val n = name(item)
                val hit = n.contains(q, ignoreCase = true) ||
                    (skeletons != null && skeletons[idx].isNotEmpty() && skeletons[idx].contains(qSkel!!))
                if (hit) {
                    out += item
                    if (out.size >= limit) break
                }
            }
            return out
        }

        SearchResults(
            live = find(cachedLive(), "live", 60) { it.name },
            movies = find(cachedMovies(), "vod", 80) { it.name },
            series = find(cachedSeries(), "series", 80) { it.name },
        )
    }

    // Franco skeletons are worked out once per list and reused for every keystroke.
    // Only Arabic names get one (Latin names already match by plain text).
    private val skeletonCache = ConcurrentHashMap<String, Pair<List<*>, Array<String>>>()

    private fun <T> skeletonsFor(key: String, list: List<T>, name: (T) -> String): Array<String> {
        skeletonCache[key]?.let { (src, sk) -> if (src === list) return sk }
        val sk = Array(list.size) { i ->
            val n = name(list[i])
            if (Franco.hasArabic(n)) Franco.skeleton(n) else ""
        }
        skeletonCache[key] = list to sk
        return sk
    }

    // ------------------------------------------------------------------ stream URLs

    fun liveUrl(streamId: Int, format: String): String {
        val a = acc()
        return "${a.server}/live/${enc(a.username)}/${enc(a.password)}/$streamId.$format"
    }

    fun movieUrl(streamId: Int, ext: String): String {
        val a = acc()
        return "${a.server}/movie/${enc(a.username)}/${enc(a.password)}/$streamId.$ext"
    }

    fun episodeUrl(episodeId: String, ext: String): String {
        val a = acc()
        return "${a.server}/series/${enc(a.username)}/${enc(a.password)}/$episodeId.$ext"
    }

    private fun enc(s: String) = Uri.encode(s)

    fun clearDiskCache() {
        File(context.cacheDir, "xtream").deleteRecursively()
        mem.clear()
        epgCache.clear()
    }

    // ------------------------------------------------------------------ plumbing

    private fun apiUrl(a: Account, action: String?, extra: Map<String, String> = emptyMap()): HttpUrl {
        val b = "${a.server}/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", a.username)
            .addQueryParameter("password", a.password)
        if (action != null) b.addQueryParameter("action", action)
        extra.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build()
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T : Any> cached(key: String, force: Boolean, load: suspend () -> T): T {
        if (!force) (mem[key] as? T)?.let { return it }
        val lock = locks.getOrPut(key) { Mutex() }
        return lock.withLock {
            val existing = if (!force) mem[key] as? T else null
            existing ?: load().also { mem[key] = it }
        }
    }

    private suspend fun <T> parseList(action: String, force: Boolean, mapper: (Map<String, String>) -> T?): List<T> {
        val file = fetchToFile(action, force)
        return withContext(Dispatchers.Default) {
            try {
                file.inputStream().buffered(64 * 1024).use { JsonParsing.readItems(it, mapper) }
            } catch (e: Exception) {
                file.delete() // corrupt cache; next attempt re-downloads
                throw IOException("Couldn't read the server's response for $action", e)
            }
        }
    }

    private fun cacheDir(a: Account): File {
        val id = Integer.toHexString((a.server + "|" + a.username).hashCode())
        return File(context.cacheDir, "xtream/$id").apply { mkdirs() }
    }

    private suspend fun fetchToFile(action: String, force: Boolean): File = withContext(Dispatchers.IO) {
        val a = acc()
        val f = File(cacheDir(a), "$action.json")
        val fresh = f.length() > 2 && System.currentTimeMillis() - f.lastModified() < LIST_TTL_MS
        if (fresh && !force) return@withContext f
        try {
            val tmp = File(f.parentFile, "$action.tmp")
            http.newCall(Request.Builder().url(apiUrl(a, action)).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IOException("Server returned HTTP ${resp.code}")
                val body = resp.body ?: throw IOException("Empty response from server")
                tmp.outputStream().use { out -> body.byteStream().copyTo(out, 64 * 1024) }
            }
            if (tmp.length() < 2) throw IOException("Empty response from server")
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, overwrite = true)
                tmp.delete()
            }
            f
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (f.length() > 2) f else throw e // fall back to last good copy
        }
    }

    private suspend fun getObject(action: String, extra: Map<String, String>): JsonObject = withContext(Dispatchers.IO) {
        val a = acc()
        val text = http.newCall(Request.Builder().url(apiUrl(a, action, extra)).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Server returned HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
        try {
            json.parseToJsonElement(text) as? JsonObject ?: EMPTY_OBJ
        } catch (e: Exception) {
            EMPTY_OBJ
        }
    }

    private fun parseEpgDate(s: String?): Long? {
        if (s.isNullOrBlank()) return null
        return try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(s)?.time
        } catch (e: Exception) {
            null
        }
    }

    // ------------------------------------------------------------------ mappers

    private fun Map<String, String>.toCategory(): Category? {
        val id = s("category_id") ?: return null
        return Category(id, s("category_name") ?: "Other")
    }

    private fun Map<String, String>.toLive(index: Int): LiveChannel? {
        val id = i("stream_id") ?: return null
        return LiveChannel(
            streamId = id,
            num = i("num") ?: index,
            name = s("name") ?: "Channel $id",
            icon = s("stream_icon"),
            categoryId = s("category_id"),
            epgId = s("epg_channel_id"),
            hasArchive = s("tv_archive") == "1",
        )
    }

    private fun Map<String, String>.toMovie(): Movie? {
        val id = i("stream_id") ?: return null
        val name = s("name") ?: s("title") ?: return null
        return Movie(
            streamId = id,
            name = name,
            poster = s("stream_icon") ?: s("cover"),
            rating = d("rating")?.takeIf { it > 0 } ?: d("rating_5based")?.takeIf { it > 0 }?.times(2),
            categoryId = s("category_id"),
            ext = s("container_extension") ?: "mp4",
            added = l("added") ?: 0L,
            year = s("year")?.take(4) ?: JsonParsing.YEAR_RE.find(name)?.groupValues?.get(1),
        )
    }

    private fun Map<String, String>.toSeries(): Series? {
        val id = i("series_id") ?: return null
        val name = s("name") ?: s("title") ?: return null
        return Series(
            seriesId = id,
            name = name,
            cover = s("cover"),
            plot = s("plot"),
            rating = d("rating")?.takeIf { it > 0 } ?: d("rating_5based")?.takeIf { it > 0 }?.times(2),
            categoryId = s("category_id"),
            genre = s("genre"),
            year = (s("releaseDate") ?: s("release_date") ?: s("year"))?.take(4)?.takeIf { it.all(Char::isDigit) }
                ?: JsonParsing.YEAR_RE.find(name)?.groupValues?.get(1),
            lastModified = l("last_modified") ?: 0L,
        )
    }

    companion object {
        const val LIST_TTL_MS = 12L * 60 * 60 * 1000

        /** Accepts "host:port", "http://host:port/", or a full player_api / get.php URL. */
        fun normalizeServer(input: String): String {
            var s = input.trim()
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            val pathStart = s.indexOf('/', s.indexOf("://") + 3)
            if (pathStart > 0) {
                val path = s.substring(pathStart)
                    .substringBefore("?")
                    .substringBefore("/player_api.php")
                    .substringBefore("/get.php")
                    .substringBefore("/panel_api.php")
                    .substringBefore("/xmltv.php")
                s = s.substring(0, pathStart) + path
            }
            return s.trimEnd('/')
        }

        /** Pulls server/user/pass out of an M3U link like http://host:8080/get.php?username=a&password=b&type=m3u */
        fun parseM3uLink(input: String): Account? {
            val url = input.trim().toHttpUrlOrNull() ?: return null
            val user = url.queryParameter("username") ?: return null
            val pass = url.queryParameter("password") ?: return null
            val defaultPort = (url.scheme == "http" && url.port == 80) || (url.scheme == "https" && url.port == 443)
            val port = if (defaultPort) "" else ":${url.port}"
            return Account("${url.scheme}://${url.host}$port", user, pass)
        }
    }
}
