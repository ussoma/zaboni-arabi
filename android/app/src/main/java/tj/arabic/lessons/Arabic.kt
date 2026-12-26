package tj.arabic.lessons

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import org.json.JSONArray
import org.json.JSONObject

/** Noto Naskh Arabic (Arabic glyphs only, so Cyrillic and digits keep the system font). */
val ArFont = FontFamily(
    Font(R.font.noto_naskh_arabic_regular, FontWeight.Normal),
    Font(R.font.noto_naskh_arabic_bold, FontWeight.Bold),
)
/** pure Arabic text: right-to-left, Arabic font */
val ArRtl = TextStyle(fontFamily = ArFont, textDirection = TextDirection.Rtl)
/** text whose direction follows its first strong letter */
val ArAuto = TextStyle(fontFamily = ArFont, textDirection = TextDirection.Content)

private const val AR = "\\u0600-\\u06FF\\u0750-\\u077F\\u08A0-\\u08FF\\uFB50-\\uFDFF\\uFE70-\\uFEFF"
/** an Arabic phrase: Arabic letters together with the spaces, signs and arrows between them */
private val arRun = Regex("[$AR](?:[^\\n\\rA-Za-z\\u0400-\\u04FF0-9\\u2068\\u2069()\\[\\]«»·—–|/+]*[$AR])?")
private val ltrChar = Regex("[A-Za-z\\u0400-\\u04FF0-9]")

/**
 * Arabic phrases inside Tajik/Russian text are wrapped in Unicode isolates (FSI … PDI) so they keep their own
 * right-to-left order and do not mix with surrounding words, digits or brackets. The letters themselves are never reordered.
 */
fun isoArabic(s0: String): String {
    val s = s0.replace("\u2068", "").replace("\u2069", "")
    if (!ltrChar.containsMatchIn(s) || !arRun.containsMatchIn(s)) return s
    // line by line: a line that is only Arabic needs no isolates
    return s.split("\n").joinToString("\n") { l -> if (!ltrChar.containsMatchIn(l)) l else arRun.replace(l) { "\u2068" + it.value + "\u2069" } }
}

fun isoJson(o: Any?): Any? = when (o) {
    is JSONObject -> { o.keys().asSequence().toList().forEach { k -> o.put(k, isoJson(o.get(k))) }; o }
    is JSONArray -> { for (i in 0 until o.length()) o.put(i, isoJson(o.get(i))); o }
    is String -> isoArabic(o)
    else -> o
}
