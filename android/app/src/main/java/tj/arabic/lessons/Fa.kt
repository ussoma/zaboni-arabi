package tj.arabic.lessons

import android.content.Context
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import org.json.JSONObject

/**
 * Dari in the app. The lessons come already translated from the server (header x-lang: fa); the app's own labels
 * are translated here from assets/fa.json, in the same way as the site does it: whole lines first, then patterns.
 */
object Fa {
    var on by mutableStateOf(false)
    private var exact = emptyMap<String, String>()
    private var patterns = emptyList<Pair<Regex, String>>()
    private val memo = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val cyr = Regex("[\\u0400-\\u04FF]")
    private val arg = Regex("\\$(\\d)")

    fun load(ctx: Context) {
        if (patterns.isNotEmpty()) return
        runCatching {
            val o = JSONObject(ctx.assets.open("fa.json").bufferedReader().use { it.readText() })
            val e = o.getJSONObject("exact"); val p = o.getJSONArray("patterns")
            exact = e.keys().asSequence().associateWith { e.getString(it) }
            patterns = (0 until p.length()).mapNotNull { i -> val a = p.getJSONArray(i); runCatching { Regex(a.getString(0)) to a.getString(1) }.getOrNull() }
        }
    }
    /** a text without letters of a right-to-left script («1 / 5», «12-K7P9QX») is read from left to right in Dari too */
    fun tr(s: String): String {
        if (!on) return s
        if (!cyr.containsMatchIn(s)) return if (s.length < 40 && s.any { it.isLetterOrDigit() } && !isArabic(s)) "\u2066$s\u2069" else s
        memo[s]?.let { return it }
        val r = exact[s] ?: s.split("\n").joinToString("\n") { line(it, 0) }
        if (memo.size > 2000) memo.clear()
        memo[s] = r
        return r
    }
    private fun line(s: String, d: Int): String {
        if (!cyr.containsMatchIn(s)) return s
        val k = s.trim()
        exact[k]?.let { return s.replace(k, it) }
        if (d > 6) return s
        if (" · " in s) {
            val o = s.split(" · ").joinToString(" · ") { line(it, d + 1) }
            if (!cyr.containsMatchIn(o)) return o
        }
        var first: String? = null
        for ((re, t) in patterns) {
            val m = re.find(k) ?: continue
            val o = arg.replace(t) { q -> line(m.groupValues.getOrElse(q.groupValues[1].toInt()) { "" }, d + 1) }
            if (!cyr.containsMatchIn(o)) return s.replace(k, o)
            if (first == null) first = o
        }
        return first ?: s
    }
}

/** Every text of the app goes through here (this Text is used instead of the library's one), so in Dari nothing stays untranslated. */
@Composable
fun Text(
    text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, minLines: Int = 1, style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(text = Fa.tr(text), modifier = modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, letterSpacing = letterSpacing,
    textAlign = textAlign, lineHeight = lineHeight, overflow = overflow, softWrap = softWrap, maxLines = maxLines, minLines = minLines, style = style)

@Composable
fun Text(
    text: androidx.compose.ui.text.AnnotatedString, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null, textAlign: TextAlign? = null, lineHeight: TextUnit = TextUnit.Unspecified, style: TextStyle = LocalTextStyle.current,
) = androidx.compose.material3.Text(text = text, modifier = modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, textAlign = textAlign, lineHeight = lineHeight, style = style)
