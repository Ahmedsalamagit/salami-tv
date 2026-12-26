package com.salama.tv.data

import android.util.Base64
import android.util.JsonReader
import android.util.JsonToken
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.InputStream
import java.io.InputStreamReader

/**
 * Xtream panels are notoriously inconsistent: numbers arrive as strings (or vice versa),
 * empty objects arrive as [], fields go missing, lists can be huge. Everything here is
 * written to tolerate that.
 */
object JsonParsing {

    /**
     * Streams a JSON array of flat objects without building a full tree, so 50k+ item
     * catalogs don't blow up memory on a TV. Nested values are skipped.
     * Also tolerates panels that return an object keyed by index instead of an array.
     */
    fun <T> readItems(input: InputStream, mapper: (Map<String, String>) -> T?): List<T> {
        val out = ArrayList<T>()
        JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { r ->
            r.isLenient = true
            when (r.peek()) {
                JsonToken.BEGIN_ARRAY -> {
                    r.beginArray()
                    while (r.hasNext()) readOne(r, mapper)?.let(out::add)
                    r.endArray()
                }
                JsonToken.BEGIN_OBJECT -> {
                    r.beginObject()
                    while (r.hasNext()) {
                        r.nextName()
                        readOne(r, mapper)?.let(out::add)
                    }
                    r.endObject()
                }
                else -> r.skipValue()
            }
        }
        return out
    }

    private fun <T> readOne(r: JsonReader, mapper: (Map<String, String>) -> T?): T? {
        if (r.peek() != JsonToken.BEGIN_OBJECT) {
            r.skipValue()
            return null
        }
        val m = HashMap<String, String>(24)
        r.beginObject()
        while (r.hasNext()) {
            val key = r.nextName()
            when (r.peek()) {
                JsonToken.STRING, JsonToken.NUMBER -> m[key] = r.nextString()
                JsonToken.BOOLEAN -> m[key] = r.nextBoolean().toString()
                JsonToken.NULL -> r.nextNull()
                else -> r.skipValue()
            }
        }
        r.endObject()
        return try {
            mapper(m)
        } catch (e: Exception) {
            null // one bad row never kills the whole catalog
        }
    }

    fun decodeMaybeBase64(s: String?): String {
        if (s.isNullOrBlank()) return ""
        val t = s.trim()
        if (t.length % 4 != 0 || !BASE64_RE.matches(t)) return t
        return try {
            val decoded = String(Base64.decode(t, Base64.DEFAULT), Charsets.UTF_8).trim()
            val looksLikeText = decoded.isNotEmpty() && decoded.none { it == '\uFFFD' || (it.isISOControl() && it != '\n' && it != '\r' && it != '\t') }
            if (looksLikeText) decoded else t
        } catch (e: IllegalArgumentException) {
            t
        }
    }

    private val BASE64_RE = Regex("^[A-Za-z0-9+/=\\r\\n]+$")
    val YEAR_RE = Regex("""[(\[](\d{4})[)\]]""")

    fun parseDuration(s: String?): Int? {
        if (s.isNullOrBlank()) return null
        val parts = s.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            2 -> parts[0] * 60 + parts[1]
            1 -> parts[0] * 60 // usually minutes
            else -> null
        }
    }
}

// ---- Flat-map helpers (streamed lists) ----

internal fun Map<String, String>.s(k: String): String? =
    this[k]?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }

internal fun Map<String, String>.i(k: String): Int? = s(k)?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }
internal fun Map<String, String>.l(k: String): Long? = s(k)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
internal fun Map<String, String>.d(k: String): Double? = s(k)?.replace(',', '.')?.toDoubleOrNull()

// ---- JsonObject helpers (detail endpoints) ----

internal fun JsonObject.str(k: String): String? {
    val p = this[k] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content.trim().takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
}

internal fun JsonObject.int(k: String): Int? = str(k)?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.toInt() }
internal fun JsonObject.long(k: String): Long? = str(k)?.let { it.toLongOrNull() ?: it.toDoubleOrNull()?.toLong() }
internal fun JsonObject.dbl(k: String): Double? = str(k)?.replace(',', '.')?.toDoubleOrNull()
internal fun JsonObject.obj(k: String): JsonObject? = this[k] as? JsonObject

/** backdrop_path can be a string, an array of strings, or garbage. */
internal fun JsonObject.firstStr(k: String): String? = when (val v = this[k]) {
    is JsonArray -> v.firstNotNullOfOrNull { (it as? JsonPrimitive)?.takeIf { p -> p !is JsonNull }?.content?.takeIf { s -> s.isNotBlank() } }
    is JsonPrimitive -> if (v is JsonNull) null else v.content.takeIf { it.isNotBlank() }
    else -> null
}

internal val EMPTY_OBJ = JsonObject(emptyMap())
