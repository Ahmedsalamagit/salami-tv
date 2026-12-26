package com.salama.tv.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore by preferencesDataStore(name = "salama")

class Prefs(context: Context) {

    private val ds = context.applicationContext.dataStore
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object K {
        val ACCOUNT = stringPreferencesKey("account")
        val PROGRESS = stringPreferencesKey("progress")
        val FAVORITES = stringPreferencesKey("favorites")
        val RECENT = stringPreferencesKey("recent_channels")
        val LIVE_FORMAT = stringPreferencesKey("live_format")
        val USER_AGENT = stringPreferencesKey("user_agent")
        val OMDB_KEY = stringPreferencesKey("omdb_key")
        val ACCOUNTS = stringPreferencesKey("accounts")
        val FRANCO = booleanPreferencesKey("franco_search")
    }

    // Favorites, history and Continue Watching are kept per account (different servers
    // use different IDs). The original single-account keys are read as a fallback.
    private fun activeAccount(p: Preferences): Account? =
        p[K.ACCOUNT]?.let { runCatching { json.decodeFromString<Account>(it) }.getOrNull() }

    private fun scoped(base: String, p: Preferences) =
        stringPreferencesKey(base + "_" + (activeAccount(p)?.let { accountId(it) } ?: "none"))

    private fun read(base: String, legacy: Preferences.Key<String>, p: Preferences): String? =
        p[scoped(base, p)] ?: p[legacy]

    private fun decodeAccounts(p: Preferences): List<Account> {
        val list = p[K.ACCOUNTS]?.let { runCatching { json.decodeFromString<List<Account>>(it) }.getOrNull() }.orEmpty()
        return list.ifEmpty { listOfNotNull(activeAccount(p)) }
    }

    /** Every saved account; the active one is [account]. */
    val accounts: Flow<List<Account>> = ds.data.map { decodeAccounts(it) }.distinctUntilChanged()

    /** Makes [a] the active account and adds it to the saved list (replacing the same server+user). */
    suspend fun setAccount(a: Account?) {
        ds.edit { p ->
            if (a == null) {
                p.remove(K.ACCOUNT)
            } else {
                val others = decodeAccounts(p).filterNot { accountId(it) == accountId(a) }
                p[K.ACCOUNTS] = json.encodeToString(others + a)
                p[K.ACCOUNT] = json.encodeToString(a)
            }
        }
    }

    /** Removes a saved account. Returns the account that's active afterwards (null if none left). */
    suspend fun removeAccount(a: Account): Account? {
        var next: Account? = null
        ds.edit { p ->
            val remaining = decodeAccounts(p).filterNot { accountId(it) == accountId(a) }
            p[K.ACCOUNTS] = json.encodeToString(remaining)
            val active = activeAccount(p)
            next = if (active != null && accountId(active) != accountId(a)) active else remaining.firstOrNull()
            val n = next
            if (n == null) {
                p.remove(K.ACCOUNT)
            } else {
                p[K.ACCOUNT] = json.encodeToString(n)
            }
        }
        return next
    }

    val account: Flow<Account?> = ds.data.map { p ->
        p[K.ACCOUNT]?.let { runCatching { json.decodeFromString<Account>(it) }.getOrNull() }
    }.distinctUntilChanged()

    val progress: Flow<List<WatchProgress>> = ds.data.map { decodeProgress(it) }.distinctUntilChanged()
    val favorites: Flow<List<Favorite>> = ds.data.map { decodeFavorites(it) }.distinctUntilChanged()
    val recentChannels: Flow<List<Int>> = ds.data.map { decodeRecent(it) }.distinctUntilChanged()
    val liveFormat: Flow<String> = ds.data.map { it[K.LIVE_FORMAT] ?: "ts" }.distinctUntilChanged()
    val userAgent: Flow<String> = ds.data.map { it[K.USER_AGENT] ?: DEFAULT_USER_AGENT }.distinctUntilChanged()

    val francoSearch: Flow<Boolean> = ds.data.map { it[K.FRANCO] ?: false }.distinctUntilChanged()

    suspend fun setFrancoSearch(on: Boolean) {
        ds.edit { it[K.FRANCO] = on }
    }

    val omdbKey: Flow<String> = ds.data.map { it[K.OMDB_KEY].orEmpty() }.distinctUntilChanged()

    suspend fun setOmdbKey(key: String) {
        ds.edit { p ->
            if (key.isBlank()) {
                p.remove(K.OMDB_KEY)
            } else {
                p[K.OMDB_KEY] = key.trim()
            }
        }
    }


    suspend fun saveProgress(p: WatchProgress) {
        ds.edit { prefs ->
            val rest = decodeProgress(prefs).filterNot { it.key == p.key }
            val finished = p.durationMs > 0 && p.positionMs >= p.durationMs * 0.94
            // For a series, keep only the latest episode in Continue Watching.
            val trimmed = if (p.seriesId != null) rest.filterNot { it.seriesId == p.seriesId } else rest
            val list = if (finished) rest else (listOf(p) + trimmed)
            prefs[scoped("progress", prefs)] = json.encodeToString(list.take(60))
        }
    }

    suspend fun removeProgress(key: String) {
        ds.edit { prefs -> prefs[scoped("progress", prefs)] = json.encodeToString(decodeProgress(prefs).filterNot { it.key == key }) }
    }

    suspend fun clearHistory() {
        ds.edit {
            it[scoped("progress", it)] = "[]"
            it[scoped("recent", it)] = ""
        }
    }

    /** Returns true if the item is now a favorite. */
    suspend fun toggleFavorite(f: Favorite): Boolean {
        var added = false
        ds.edit { prefs ->
            val list = decodeFavorites(prefs)
            val exists = list.any { it.type == f.type && it.id == f.id }
            added = !exists
            val updated = if (exists) list.filterNot { it.type == f.type && it.id == f.id } else listOf(f) + list
            prefs[scoped("favorites", prefs)] = json.encodeToString(updated)
        }
        return added
    }

    suspend fun pushRecentChannel(streamId: Int) {
        ds.edit { prefs ->
            val list = listOf(streamId) + decodeRecent(prefs).filterNot { it == streamId }
            prefs[scoped("recent", prefs)] = list.take(20).joinToString(",")
        }
    }

    suspend fun setLiveFormat(format: String) {
        ds.edit { it[K.LIVE_FORMAT] = format }
    }

    suspend fun setUserAgent(ua: String) {
        ds.edit { p ->
            if (ua.isBlank()) {
                p.remove(K.USER_AGENT)
            } else {
                p[K.USER_AGENT] = ua.trim()
            }
        }
    }

    suspend fun accountNow(): Account? = account.first()

    private fun decodeProgress(p: Preferences): List<WatchProgress> =
        read("progress", K.PROGRESS, p)?.let { runCatching { json.decodeFromString<List<WatchProgress>>(it) }.getOrNull() }.orEmpty()

    private fun decodeFavorites(p: Preferences): List<Favorite> =
        read("favorites", K.FAVORITES, p)?.let { runCatching { json.decodeFromString<List<Favorite>>(it) }.getOrNull() }.orEmpty()

    private fun decodeRecent(p: Preferences): List<Int> =
        read("recent", K.RECENT, p)?.split(',')?.mapNotNull { it.toIntOrNull() }.orEmpty()

    companion object {
        fun accountId(a: Account): String = Integer.toHexString((a.server + "|" + a.username).hashCode())

        /** "john · line.example.com" */
        fun accountLabel(a: Account): String {
            val host = a.server.substringAfter("://").substringBefore('/').substringBefore(':')
            return "${a.username} · $host"
        }

        const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Linux; Android 12; Google TV) SalamaTV/1.0"
    }
}
