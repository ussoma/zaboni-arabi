package tj.arabic.lessons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

// Lessons with the text of the book: the information at the top is shown apart from the conversation,
// and only the names of the speakers are coloured. The same algorithm as matHtml() of the site (server/public/app/index.html).
private val MAT_SRC = Regex("^[\\u2066-\\u2069]*\\((Матни китоб|متن کتاب)[^\\n]*$", RegexOption.MULTILINE)
private val MAT_DLG = Regex("^[\\u2066-\\u2069]*[\\d۰-۹]+\\. (ҲИВОР|گفتگو)", RegexOption.MULTILINE)
private val MAT_WHO = Regex("^([^:«»؟?!.()\\[\\]]{1,60}):(?=\\s)")
private val MAT_BARE = Regex("[\\u064B-\\u0652\\u0670\\u2066-\\u2069\\s]")
private val SPEAKERS = listOf(Color(0xFF1B5E9B), Color(0xFFB23A0E), Color(0xFF6A3AA0), Color(0xFF0B7A55), Color(0xFFB0185E), Color(0xFF7A5C00), Color(0xFF00707F), Color(0xFF6D4C41))

/** the information at the top ("" — none) and the lesson itself */
fun materialParts(t: String): Pair<String, AnnotatedString> {
    val m = MAT_SRC.find(t) ?: return "" to AnnotatedString(t)
    val at = m.range.last + 1
    val info = t.substring(0, at)
    val body = t.substring(at).trimStart('\n')
    if (!MAT_DLG.containsMatchIn(info)) return info to AnnotatedString(body)
    val end = body.indexOf("\n\n").let { if (it < 0) body.length else it }
    return info to buildAnnotatedString {
        append(body)
        val col = HashMap<String, Int>()
        var c = -1; var pos = 0 // the Arabic remark chooses the colour, its translation on the next line takes the same one
        body.substring(0, end).split("\n").forEachIndexed { i, l ->
            val w = MAT_WHO.find(l)
            if (i % 2 == 0) c = if (w == null) -1 else col.getOrPut(w.groupValues[1].replace(MAT_BARE, "")) { col.size % SPEAKERS.size }
            if (w != null && c >= 0) addStyle(SpanStyle(color = SPEAKERS[c], fontWeight = FontWeight.Bold), pos, pos + w.value.length)
            pos += l.length + 1
        }
    }
}
