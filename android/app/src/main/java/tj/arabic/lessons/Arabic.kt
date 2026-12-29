package tj.arabic.lessons

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

/** Tajik text: Noto Serif. The same file also holds the Arabic letters of Noto Naskh Arabic, for Arabic words inside a Tajik sentence. */
val TjFont = FontFamily(
    Font(R.font.tajik_serif_regular, FontWeight.Normal),
    Font(R.font.tajik_serif_bold, FontWeight.Bold),
)
/** the size of Tajik reading text: 14 pt (1 pt = 4/3 of a screen unit, as in the site's CSS); titles are larger, small captions smaller */
val TjSize = 18.67.sp
val TjLine = 28.sp
/** Tajik text whose direction follows its first strong letter */
val TjText = TextStyle(fontFamily = TjFont, textDirection = TextDirection.Content)
val AppTypography = Typography().run {
    fun TextStyle.tj() = copy(fontFamily = TjFont)
    Typography(displayLarge.tj(), displayMedium.tj(), displaySmall.tj(), headlineLarge.tj(), headlineMedium.tj(), headlineSmall.tj(),
        titleLarge.tj(), titleMedium.tj(), titleSmall.tj(), bodyLarge.tj(), bodyMedium.tj(), bodySmall.tj(), labelLarge.tj(), labelMedium.tj(), labelSmall.tj())
}

/** Noto Naskh Arabic: Arabic letters only. */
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
    if (Fa.on) return s // the whole Dari page runs right-to-left: nothing to isolate
    if (!ltrChar.containsMatchIn(s) || !arRun.containsMatchIn(s)) return s
    // line by line: a line that is only Arabic needs no isolates
    return s.split("\n").joinToString("\n") { l -> if (!ltrChar.containsMatchIn(l)) l else arRun.replace(l) { "\u2068" + it.value + "\u2069" } }
}

// Номи китобҳо, чунон ки дар барнома навишта мешавад (сервер номҳои дохилиро мефиристад).
private val BOOK_NAMES = mapOf("Оҷуррумия" to "Ал-Оҷуррумия", "Қасасу Набийин" to "Қасас-ун-набийин", "Мадинаҳ" to "Мадина", "Дурусу Наҳвия" to "Ад-Дурус-ун-наҳвия", "Байна Ядайк" to "Байна ядайк", "Мабдаул Қироат" to "Мабдаъ-ул-қироат", "Қавоидул Эъроб" to "Қавоид-ул-эъроб", "Қатру Надо" to "Қатр-ун-надо", "Дурусул Балоға" to "Дурус-ул-балоға")
private val bookRe = Regex("^(Саволу ҷавоб: )?(" + BOOK_NAMES.keys.joinToString("|") + ")(?=[ \\dАВ,]*$)")
fun bookName(t: String): String = bookRe.replace(t) { it.groupValues[1] + BOOK_NAMES[it.groupValues[2]] }

fun isoJson(o: Any?): Any? = when (o) {
    is JSONObject -> { o.keys().asSequence().toList().forEach { k -> o.put(k, isoJson(o.get(k).let { v -> if ((k == "title" || k == "book") && v is String) bookName(v) else v })) }; o }
    is JSONArray -> { for (i in 0 until o.length()) o.put(i, isoJson(o.get(i))); o }
    is String -> isoArabic(o)
    else -> o
}
