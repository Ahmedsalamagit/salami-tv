package com.salama.tv.player

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Opens trailers in the YouTube app on the TV. */
object Trailers {
    private const val YOUTUBE_TV = "com.google.android.youtube.tv"

    /** Accepts a bare YouTube id, a watch URL or a youtu.be link. */
    fun youtubeId(raw: String?): String? {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty()) return null
        Regex("""(?:v=|youtu\.be/|embed/|shorts/)([A-Za-z0-9_-]{11})""").find(s)?.let { return it.groupValues[1] }
        return s.takeIf { Regex("""^[A-Za-z0-9_-]{11}$""").matches(it) }
    }

    fun link(raw: String?, title: String, year: String?): String =
        youtubeId(raw)?.let { "https://www.youtube.com/watch?v=$it" }
            ?: "https://www.youtube.com/results?search_query=" + Uri.encode("$title ${year.orEmpty()} official trailer".trim())

    /** Plays the provider's trailer if it has one, otherwise searches YouTube for it. */
    fun open(context: Context, raw: String?, title: String, year: String?) {
        val id = youtubeId(raw)
        val attempts = buildList {
            if (id != null) {
                add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")).setPackage(YOUTUBE_TV))
                add(Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$id")))
                add(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$id")))
            } else {
                val q = "$title ${year.orEmpty()} official trailer".trim()
                add(Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE_TV).putExtra(SearchManager.QUERY, q))
                add(Intent(Intent.ACTION_VIEW, Uri.parse(link(null, title, year))))
            }
        }
        for (intent in attempts) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                // try the next way
            } catch (e: SecurityException) {
                // try the next way
            }
        }
        Toast.makeText(context, "Install YouTube on your TV to watch trailers", Toast.LENGTH_LONG).show()
    }
}
