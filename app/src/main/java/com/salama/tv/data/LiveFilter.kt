package com.salama.tv.data

/** Channel list filters shared by the Live TV screen and the player (for channel up/down). */
object LiveFilter {
    const val ALL = "__all"
    const val FAVORITES = "__fav"
    const val RECENT = "__recent"

    fun apply(
        filter: String,
        all: List<LiveChannel>,
        favorites: List<Favorite>,
        recent: List<Int>,
    ): List<LiveChannel> = when (filter) {
        ALL -> all
        FAVORITES -> {
            val byId = all.associateBy { it.streamId }
            favorites.filter { it.type == "live" }.mapNotNull { byId[it.id] }
        }
        RECENT -> {
            val byId = all.associateBy { it.streamId }
            recent.mapNotNull { byId[it] }
        }
        else -> all.filter { it.categoryId == filter }
    }
}
