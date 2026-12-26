package com.salama.tv.ui

import com.salama.tv.data.Favorite
import com.salama.tv.data.LiveChannel
import com.salama.tv.data.Movie
import com.salama.tv.data.Series
import com.salama.tv.data.WatchProgress
import com.salama.tv.ui.components.Tile
import com.salama.tv.ui.components.TileKind
import com.salama.tv.ui.components.TileRow

fun Movie.toTile() = Tile(
    key = "m$streamId", kind = TileKind.MOVIE, id = streamId, title = name,
    image = poster, rating = rating, year = year, ref = this,
)

fun Series.toTile() = Tile(
    key = "s$seriesId", kind = TileKind.SERIES, id = seriesId, title = name,
    image = cover, rating = rating, year = year, subtitle = genre, ref = this,
)

fun LiveChannel.toTile() = Tile(
    key = "l$streamId", kind = TileKind.LIVE, id = streamId, title = name,
    image = icon, subtitle = if (num > 0) "Ch $num" else null, ref = this,
)

fun WatchProgress.toTile() = Tile(
    key = "r$key", kind = TileKind.RESUME, id = id.toIntOrNull() ?: 0, title = title,
    image = image, subtitle = subtitle, progress = fraction, ref = this,
)

fun Movie.toFavorite() = Favorite("movie", streamId, name, poster)
fun Series.toFavorite() = Favorite("series", seriesId, name, cover)
fun LiveChannel.toFavorite() = Favorite("live", streamId, name, icon)

fun Tile.toFavorite(): Favorite? = when (val r = ref) {
    is Movie -> r.toFavorite()
    is Series -> r.toFavorite()
    is LiveChannel -> r.toFavorite()
    else -> null
}

/** Removes duplicate keys (providers sometimes list the same item twice) and empty rows. */
fun List<TileRow>.clean(): List<TileRow> = this
    .map { it.copy(tiles = it.tiles.distinctBy { t -> t.key }) }
    .filter { it.tiles.isNotEmpty() }
    .distinctBy { it.key }
