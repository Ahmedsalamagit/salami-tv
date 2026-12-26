package com.salama.tv.data

import kotlinx.serialization.Serializable

data class Category(val id: String, val name: String)

data class LiveChannel(
    val streamId: Int,
    val num: Int,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val epgId: String?,
    val hasArchive: Boolean,
)

data class Movie(
    val streamId: Int,
    val name: String,
    val poster: String?,
    val rating: Double?,
    val categoryId: String?,
    val ext: String,
    val added: Long,
    val year: String?,
)

data class Series(
    val seriesId: Int,
    val name: String,
    val cover: String?,
    val plot: String?,
    val rating: Double?,
    val categoryId: String?,
    val genre: String?,
    val year: String?,
    val lastModified: Long,
)

data class MovieInfo(
    val movie: Movie,
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val durationSecs: Int?,
    val backdrop: String?,
    val poster: String?,
    val rating: Double?,
    val trailer: String? = null,
    val imdbId: String? = null,
) {
    val year: String? get() = releaseDate?.take(4)?.takeIf { it.all(Char::isDigit) } ?: movie.year
}

data class Episode(
    val id: String,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val ext: String,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

data class SeriesInfo(
    val seriesId: Int,
    val name: String,
    val cover: String?,
    val backdrop: String?,
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val rating: Double?,
    val episodes: Map<Int, List<Episode>>,
    val trailer: String? = null,
    val imdbId: String? = null,
) {
    val seasons: List<Int> get() = episodes.keys.sorted()
    val year: String? get() = releaseDate?.take(4)?.takeIf { it.all(Char::isDigit) }
}

data class EpgEntry(
    val title: String,
    val description: String,
    val startMs: Long,
    val endMs: Long,
) {
    fun progress(now: Long = System.currentTimeMillis()): Float =
        if (endMs <= startMs) 0f else ((now - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}

data class AccountInfo(
    val status: String?,
    val expiresAtMs: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val isTrial: Boolean,
)

data class SearchResults(
    val live: List<LiveChannel> = emptyList(),
    val movies: List<Movie> = emptyList(),
    val series: List<Series> = emptyList(),
) {
    val isEmpty get() = live.isEmpty() && movies.isEmpty() && series.isEmpty()
}

// ---- Persisted (DataStore) models ----

@Serializable
data class Account(val server: String, val username: String, val password: String)

@Serializable
data class WatchProgress(
    val key: String,          // "movie:123" or "ep:456"
    val type: String,         // "movie" | "episode"
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val image: String? = null,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
    val seriesId: Int? = null,
    val season: Int? = null,
    val ext: String = "mp4",
) {
    val fraction: Float get() = if (durationMs <= 0) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

@Serializable
data class Favorite(val type: String, val id: Int, val name: String, val image: String? = null)

@Serializable
data class QueueItem(
    val url: String,
    val title: String,
    val subtitle: String? = null,
    val image: String? = null,
    val progressKey: String,
    val type: String,
    val id: String,
    val seriesId: Int? = null,
    val season: Int? = null,
    val ext: String = "mp4",
)

@Serializable
data class PlayQueue(
    val items: List<QueueItem>,
    val startIndex: Int = 0,
    val startPositionMs: Long = 0,
)
