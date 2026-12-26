package com.salama.tv.data

/**
 * Franco (Arabizi) search: lets you type "ana esmy ahmed" and find "انا اسمي احمد".
 *
 * Both the Arabic title and your Franco text are reduced to the same Latin "consonant
 * skeleton". Vowels, alif/waw/ya, hamza, 3 (ع), 2, and q/ق are dropped because people
 * write them inconsistently; letters that sound alike are merged (7/h/ح/ه, s/ص/س/ث,
 * d/ض/د, z/ذ/ز/ظ, t/6/ط/ت, g/j/ج, sh/ch/ش, kh/5/خ/k). Repeated letters collapse.
 *   "ana esmy ahmed" → N SM HMD → "nsmhmd"
 *   "انا اسمي احمد"   → N SM HMD → "nsmhmd"
 */
object Franco {

    private val arabic: Map<Char, String> = buildMap {
        "اأإآءئؤىيوةعق".forEach { put(it, "") }
        put('ب', "b"); put('پ', "b")
        put('ت', "t"); put('ط', "t")
        put('ث', "s"); put('س', "s"); put('ص', "s")
        put('ج', "j"); put('گ', "j")
        put('ح', "h"); put('ه', "h")
        put('خ', "k"); put('ك', "k")
        put('د', "d"); put('ض', "d")
        put('ذ', "z"); put('ز', "z"); put('ظ', "z")
        put('ر', "r")
        put('ش', "c"); put('چ', "c")
        put('غ', "g")
        put('ف', "f"); put('ڤ', "f")
        put('ل', "l"); put('م', "m"); put('ن', "n")
    }

    private val digraphs = listOf(
        "sh" to "c", "ch" to "c", "kh" to "k", "gh" to "g", "th" to "s", "dh" to "z",
        "3'" to "g", "7'" to "k", "ou" to "", "ee" to "", "oo" to "",
    )

    private val latin: Map<Char, String> = buildMap {
        "aeiouyw".forEach { put(it, "") }
        put('2', ""); put('3', ""); put('8', ""); put('q', "")
        put('7', "h"); put('5', "k"); put('6', "t"); put('9', "s")
        put('b', "b"); put('p', "b"); put('t', "t"); put('s', "s"); put('c', "k")
        put('j', "j"); put('g', "j"); put('h', "h"); put('k', "k"); put('x', "ks")
        put('d', "d"); put('z', "z"); put('r', "r"); put('f', "f"); put('v', "f")
        put('l', "l"); put('m', "m"); put('n', "n")
    }

    private fun isTashkeel(c: Char) = c in '\u064B'..'\u0652' || c == '\u0670' || c == 'ـ'

    /** Skeleton of any title or query, Arabic, Franco, or a mix of both. */
    fun skeleton(text: String): String {
        val out = StringBuilder(text.length)
        // Franco: drop a word-final 'h' after a vowel ("fatmah" = "fatma" = فاطمة)
        val lower = text.lowercase().replace(Regex("""(?<=[aeiou])h\b"""), "")
        var i = 0
        while (i < lower.length) {
            val c = lower[i]
            if (isTashkeel(c)) {
                i++
                continue
            }
            val ar = arabic[c]
            if (ar != null) {
                out.append(ar)
                i++
                continue
            }
            val pair = if (i + 1 < lower.length) lower.substring(i, i + 2) else ""
            val di = digraphs.firstOrNull { it.first == pair }
            if (di != null) {
                out.append(di.second)
                i += 2
                continue
            }
            val la = latin[c]
            if (la != null) out.append(la)
            i++ // anything else (spaces, punctuation, other digits) is skipped
        }
        // collapse doubled letters (shadda, "ahmmed")
        val sb = StringBuilder(out.length)
        for (ch in out) if (sb.isEmpty() || sb[sb.length - 1] != ch) sb.append(ch)
        return sb.toString()
    }

    fun hasArabic(text: String) = text.any { it in '\u0600'..'\u06FF' }
}
