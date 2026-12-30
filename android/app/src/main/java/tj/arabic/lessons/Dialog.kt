package tj.arabic.lessons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

// Only for the books «Байна Ядайк»: the information at the top is shown apart from the conversation,
// and only the names of the speakers are coloured. The same algorithm as matHtml() of the site (server/public/app/index.html).
private val MAT_BOOK = Regex("Байна [Яя]дайк|بین یدیک")
private val MAT_HEAD = Regex("^[\\d۰-۹]+\\. (?:(ҲИВОР:|МУКОЛАМАИ (?:ЯКУМ|ДУЮМ|СЕЮМ)|گفتگو:|گفتگوی (?:اول|دوم|سوم))|МАТН:|متن:)")
private val MAT_SRC = Regex("^\\(.*[\\d۰-۹].*\\)$")
private val MAT_WHO = Regex("^(?!Таваҷҷ|Эзоҳ|توجه|توضیح)([^:«»؟?!.,،\\[\\]]{1,60}):(?!\\d)")
private val MAT_BARE = Regex("[\\u064B-\\u0652\\u0670\\u0640\\u2066-\\u2069\\s]")
private val MAT_ISO = Regex("[\\u2066-\\u2069]")
private val SPEAKERS = listOf(Color(0xFF1B5E9B), Color(0xFFB23A0E), Color(0xFF6A3AA0), Color(0xFF0B7A55), Color(0xFFB0185E), Color(0xFF7A5C00), Color(0xFF00707F), Color(0xFF6D4C41))

/** the information at the top ("" — none) and the lesson itself */
fun materialParts(text: String, book: String): Pair<String, AnnotatedString> {
    if (!MAT_BOOK.containsMatchIn(book)) return "" to AnnotatedString(text)
    val t = text.split("\n")
    val names = HashMap<Int, Pair<Int, Int>>() // line → length of the name, colour
    var box = -1; var i = 0
    while (i < t.size) {
        val h = MAT_HEAD.find(t[i].replace(MAT_ISO, ""))
        if (h == null) { i++; continue }
        if (i + 1 < t.size && MAT_SRC.containsMatchIn(t[i + 1].replace(MAT_ISO, ""))) i++
        if (box < 0) box = i
        i++
        if (h.groupValues[1].isEmpty()) continue
        val col = HashMap<String, Int>(); var c = -1 // the Arabic remark chooses the colour, its translation takes the same one
        while (i < t.size && t[i].isNotBlank()) {
            val l = t[i]; val w = MAT_WHO.find(l)
            if (w != null) {
                val k = w.groupValues[1].replace(MAT_BARE, "")
                if (l.none { it in '\u0400'..'\u04FF' } && l.count { it in '\u064B'..'\u0652' } > 1) col.getOrPut(k) { col.size % SPEAKERS.size }
                col[k]?.let { c = it }
                if (c >= 0) names[i] = w.value.length to c
            }
            i++
        }
    }
    var from = box + 1
    while (box >= 0 && from < t.size && t[from].isEmpty()) from++
    return t.subList(0, box + 1).joinToString("\n") to buildAnnotatedString {
        for (k in from until t.size) {
            if (k > from) append("\n")
            val at = length
            append(t[k])
            names[k]?.let { (n, c) -> addStyle(SpanStyle(color = SPEAKERS[c], fontWeight = FontWeight.Bold), at, at + n) }
        }
    }
}
