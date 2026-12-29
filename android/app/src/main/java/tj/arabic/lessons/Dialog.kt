package tj.arabic.lessons

// Conversations in the lesson text: every speaker has a colour of his own (the name and the remarks, Arabic and translation).
// The same algorithm as dialogLines() of the site (server/public/app/index.html).
private const val DLG_N = 6
private val DLG_H = Regex("^[\\d۰-۹]+\\. (МУКОЛАМА|ҲИВОР|گفتگو|حوار)")
private val DLG_S = Regex("^([^:«»؟?!()]{1,32}?) ?: ?(?=\\S)")
private val DLG_NOTE = Regex("^(این همان|Таваҷҷ|Хулоса|Эзоҳ|توجه|خلاصه|توضیح)")
private val DLG_IN = Regex("^[\\d۰-۹]+\\. .*(ҲИВОР|МАТНҲО|گفتگو|متن‌ها)")
private val DLG_T = Regex("(^|[.؟?!…] ?|— )([^\\s:.؟?!…«»()—،,]{2,14}(?: [^\\s:.؟?!…«»()—،,]{2,14})?) ?: ")
private val DLG_NOT = Regex("^(قال|هم$|هي$|وهي$)|гуфт|(^| )گفت")
private val DLG_NEXT = Regex("^[\\u2066-\\u2069]*[\\d۰-۹]+\\. ")
private val ISO = Regex("[\\u2066-\\u2069]")
private val BARE = Regex("[\\u064B-\\u0652\\u0670\\u0640\\u2066-\\u2069\\s]")
private val CYR = Regex("[\\u0400-\\u04FF]")

/** a piece of a line: its text, the length of the speaker's name at its beginning, the colour (-1 — none) */
class DlgPart(val t: String, val n: Int, val c: Int)

private class DlgStart(val n: Int, val who: String, val ar: Boolean)
private class DlgTurn(val at: Int, val n: Int, val who: String, val tr: Boolean, var c: Int = 0)

private fun bare(s: String) = s.replace(BARE, "")
private fun isArLine(s: String) = !CYR.containsMatchIn(s) && s.count { it in '\u064B'..'\u0652' } > 1 // vowel signs: Arabic, not Dari
private fun dlgStart(t: String): DlgStart? {
    if (DLG_NOTE.containsMatchIn(t.replace(ISO, ""))) return null
    val m = DLG_S.find(t) ?: return null
    return DlgStart(m.value.length, bare(m.groupValues[1]), isArLine(t.substring(m.value.length)))
}

fun dialogLines(text: String): List<List<DlgPart>> {
    val t = text.split("\n")
    val out = t.map { listOf(DlgPart(it, 0, -1)) }.toMutableList()
    var i = 0
    while (i < t.size) {
        val head = t[i].replace(ISO, "")
        val pairs = DLG_H.containsMatchIn(head)
        if (!pairs && !DLG_IN.containsMatchIn(head)) { i++; continue }
        val col = HashMap<String, Int>()
        var count = 0; var cur = -1; var tr = false; var k = i + 1
        while (k < t.size && t[k].isNotBlank() && !DLG_NEXT.containsMatchIn(t[k])) {
            val s = t[k]
            if (!pairs) { // remarks written one after another in a line, sometimes with the translation after «—»
                val x = ArrayList<DlgTurn>()
                for (m in DLG_T.findAll(s)) {
                    val who = bare(m.groupValues[2]); val g = m.groupValues[1]
                    if (!DLG_NOT.containsMatchIn(who)) x.add(DlgTurn(m.range.first + g.length, m.value.length - g.length, who, g == "— " || (x.isNotEmpty() && x.last().tr)))
                }
                val src = x.filter { !it.tr }; val dst = x.filter { it.tr }
                if (src.isNotEmpty() && (src.size > 1 || dst.isNotEmpty()) && (dst.isEmpty() || dst.size == src.size)) {
                    src.forEach { y -> y.c = col.getOrPut(y.who) { count++ % DLG_N } }
                    dst.forEachIndexed { z, y -> y.c = src[z].c }
                    val p = ArrayList<DlgPart>(); var j = 0
                    x.forEachIndexed { z, y ->
                        if (y.at > j) p.add(DlgPart(s.substring(j, y.at), 0, -1))
                        j = if (z + 1 < x.size) x[z + 1].at else s.length
                        if (z + 1 < x.size && x[z + 1].tr && !y.tr) j -= 2
                        p.add(DlgPart(s.substring(y.at, j), y.n, y.c))
                    }
                    out[k] = p
                }
                k++; continue
            }
            val st = dlgStart(s)
            if (st != null && (st.ar || (tr && !CYR.containsMatchIn(s)))) {
                // a new remark: the colour goes by the person; the translated name helps when the Arabic one is spelled differently
                var j = k + 1
                while (j < t.size && t[j].isNotBlank() && dlgStart(t[j]) == null && isArLine(t[j])) j++
                val x = if (j < t.size) dlgStart(t[j]) else null
                val who = if (x != null && !x.ar) x.who else ""
                cur = col[st.who] ?: col[who] ?: (count++ % DLG_N)
                col[st.who] = cur
                if (who.isNotEmpty()) col[who] = cur
                tr = false; out[k] = listOf(DlgPart(s, st.n, cur))
            } else if (st != null && cur >= 0) { out[k] = listOf(DlgPart(s, st.n, cur)); tr = true }
            else if (cur >= 0 && !s.contains("«") && (tr || (!CYR.containsMatchIn(s) && s.any { it in '\u064B'..'\u0652' }))) out[k] = listOf(DlgPart(s, 0, cur))
            else if (cur >= 0) cur = -1
            k++
        }
        i = k
    }
    return out
}
