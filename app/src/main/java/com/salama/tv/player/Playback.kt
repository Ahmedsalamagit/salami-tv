package com.salama.tv.player

import android.content.Context
import android.content.Intent
import com.salama.tv.SalamaApp
import com.salama.tv.data.Episode
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.MovieInfo
import com.salama.tv.data.PlayQueue
import com.salama.tv.data.QueueItem
import com.salama.tv.data.SeriesInfo
import com.salama.tv.data.WatchProgress
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

object Playback {
    const val EXTRA_MODE = "mode"
    const val EXTRA_STREAM_ID = "stream_id"
    const val EXTRA_FILTER = "filter"
    const val EXTRA_QUEUE = "queue"
    const val MODE_LIVE = "live"
    const val MODE_VOD = "vod"

    private val repo get() = SalamaApp.instance.repo

    fun playLive(context: Context, channel: LiveChannel, filter: String) {
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_MODE, MODE_LIVE)
                .putExtra(EXTRA_STREAM_ID, channel.streamId)
                .putExtra(EXTRA_FILTER, filter)
        )
    }

    fun playQueue(context: Context, queue: PlayQueue) {
        if (queue.items.isEmpty()) return
        context.startActivity(
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_MODE, MODE_VOD)
                .putExtra(EXTRA_QUEUE, Json.encodeToString(queue))
        )
    }

    fun playMovie(context: Context, info: MovieInfo, startMs: Long) {
        val m = info.movie
        playQueue(
            context,
            PlayQueue(
                items = listOf(
                    QueueItem(
                        url = repo.movieUrl(m.streamId, m.ext),
                        title = m.name,
                        subtitle = info.year,
                        image = info.backdrop ?: info.poster,
                        progressKey = "movie:${m.streamId}",
                        type = "movie",
                        id = m.streamId.toString(),
                        ext = m.ext,
                    )
                ),
                startPositionMs = startMs,
            )
        )
    }

    fun episodeItem(info: SeriesInfo, e: Episode) = QueueItem(
        url = repo.episodeUrl(e.id, e.ext),
        title = info.name,
        subtitle = "S${e.season}:E${e.episodeNum} · ${e.title}",
        image = e.image ?: info.backdrop ?: info.cover,
        progressKey = "ep:${e.id}",
        type = "episode",
        id = e.id,
        seriesId = info.seriesId,
        season = e.season,
        ext = e.ext,
    )

    /** Plays the episode and queues the rest of its season so the next one starts automatically. */
    fun playEpisode(context: Context, info: SeriesInfo, episode: Episode, startMs: Long) {
        val season = info.episodes[episode.season].orEmpty()
        val start = season.indexOfFirst { it.id == episode.id }.coerceAtLeast(0)
        val items = season.drop(start).map { episodeItem(info, it) }
        playQueue(context, PlayQueue(items = items.ifEmpty { listOf(episodeItem(info, episode)) }, startPositionMs = startMs))
    }

    /** Continue Watching: jump straight back in. */
    suspend fun resume(context: Context, p: WatchProgress) {
        if (p.type == "movie") {
            val id = p.id.toIntOrNull() ?: return
            playQueue(
                context,
                PlayQueue(
                    items = listOf(
                        QueueItem(
                            url = repo.movieUrl(id, p.ext), title = p.title, subtitle = p.subtitle, image = p.image,
                            progressKey = p.key, type = "movie", id = p.id, ext = p.ext,
                        )
                    ),
                    startPositionMs = p.positionMs,
                )
            )
        } else {
            val seriesId = p.seriesId
            val info = seriesId?.let { runCatching { repo.seriesInfo(it) }.getOrNull() }
            val episode = info?.episodes?.values?.flatten()?.firstOrNull { it.id == p.id }
            if (info != null && episode != null) {
                playEpisode(context, info, episode, p.positionMs)
            } else {
                playQueue(
                    context,
                    PlayQueue(
                        items = listOf(
                            QueueItem(
                                url = repo.episodeUrl(p.id, p.ext), title = p.title, subtitle = p.subtitle, image = p.image,
                                progressKey = p.key, type = "episode", id = p.id, seriesId = p.seriesId, season = p.season, ext = p.ext,
                            )
                        ),
                        startPositionMs = p.positionMs,
                    )
                )
            }
        }
    }
}
