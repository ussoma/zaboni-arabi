package tj.arabic.lessons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val ArStyle = ArRtl
/** gold for the fāʿil endings, dark enough to read on the light green cards */
private val Gold2 = Color(0xFFB8860B)

@Composable
fun VerbSearch(onVerb: (Int) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var res by remember { mutableStateOf<List<VerbItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(q) {
        if (q.isBlank()) { res = null; err = null; return@LaunchedEffect }
        delay(300)
        try { res = Repo.searchVerbs(q.trim()); err = null } catch (e: Exception) { err = e.message }
    }
    SearchField(q, isoArabic("Феъл: ضَرَبَ, يَكْتُبُ, зад…")) { q = it }
    err?.let { Card { Text(it, color = Muted) } }
    res?.let { r ->
        if (r.isEmpty()) Card { Text(isoArabic("Феъл ёфт нашуд. Шакли дигарашро нависед (масалан, мозӣ: كَتَبَ)."), color = Muted) }
        r.forEach { VerbRowView(it) { onVerb(it.id) } }
    }
}

@Composable
fun VerbRowView(v: VerbItem, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            Text("${v.bab}", color = Green, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("${v.madi} · ${v.mudari}", color = Ink, fontSize = 21.sp, style = ArStyle)
            Text("${v.meaning} · ${v.babName}", color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun AbwabList(onBab: (Int) -> Unit) {
    var list by remember { mutableStateOf(Repo.abwabCache) }
    LaunchedEffect(Unit) { runCatching { list = Repo.abwab() } }
    val l = list ?: return
    Text("Феълҳо: 22 боб", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 4.dp))
    l.forEach { b ->
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
                .clickable { onBab(b.n) }.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Green), contentAlignment = Alignment.Center) {
                Text("${b.n}", color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(b.pattern, color = Ink, fontSize = 19.sp, style = ArStyle)
                Text("${b.name} · ${b.group} · ${b.count} феъл", color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Header(title: String, sub: String, onBack: () -> Unit) {
    GreenHeader {
        BackChip(onBack)
        Spacer(Modifier.height(10.dp))
        Text(title, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, style = ArStyle)
        Text(sub, color = BannerText, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
fun BabScreen(n: Int, onBack: () -> Unit, onVerb: (Int) -> Unit) {
    BackHandler(onBack = onBack)
    val bab = Repo.abwabCache?.firstOrNull { it.n == n }
    var verbs by remember { mutableStateOf<List<VerbItem>?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(n) { try { verbs = Repo.babVerbs(n) } catch (e: Exception) { err = e.message } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Header(bab?.pattern ?: "Боби $n", listOfNotNull(bab?.name, bab?.group).joinToString(" · "), onBack)
        err?.let { Card { Text(it, color = Muted) } }
        if (verbs == null && err == null) Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
        verbs?.forEach { VerbRowView(it) { onVerb(it.id) } }
    }
}

@Composable
fun VerbScreen(id: Int, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    var d by remember { mutableStateOf<VerbDetail?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var voice by rememberSaveable { mutableStateOf("m") }
    var sec by rememberSaveable { mutableStateOf("madi") }
    LaunchedEffect(id) { try { d = Repo.verb(id) } catch (e: Exception) { err = e.message } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        val v = d
        if (v == null) {
            Header("Феъл", "", onBack)
            err?.let { Card { Text(it, color = Muted) } } ?: Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
            return@Column
        }
        Header("${v.verb.madi} ${v.verb.mudari}", isoArabic((if (v.masdar.isNotEmpty()) v.masdar + " — " else "") + "${v.verb.masdarTj} · ${v.verb.babName} (${v.pattern}) · ${v.verb.group}" +
            (if (v.kind.isNotEmpty()) " · " + v.kind else "") + " · " + if (v.verb.lazim) "лозим" else "мутаъаддӣ"), onBack)
        VerbTableView("Сарфи сағир (12 сийға)", v.saghir)
        if (v.sections.isNotEmpty()) {
            val cur = v.sections.firstOrNull { it.key == sec } ?: v.sections[0]
            Text("12 сийға: якеро интихоб кунед", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp))
            v.sections.chunked(3).forEach { line ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    line.forEach { x -> SectionBtn(x, x.key == cur.key, Modifier.weight(1f)) { sec = x.key; voice = "m" } }
                    repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Card { Text(isoArabic("${cur.n}. ${cur.name} (${cur.ar}) — ${cur.desc}"), color = Muted, fontSize = TjSize, lineHeight = TjLine) }
            if (cur.j != null) Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceTab(isoArabic("Маълум · مَعْلُوم"), voice == "m", true, Modifier.weight(1f)) { voice = "m" }
                VoiceTab(isoArabic("Маҷҳул · مَجْهُول"), voice == "j", true, Modifier.weight(1f)) { voice = "j" }
            }
            val t = if (voice == "j" && cur.j != null) cur.j else cur.m
            if (t != null) VerbTableView(t.title, t.rows)
            if (cur.note.isNotEmpty()) Card { Text(cur.note, color = Muted, fontSize = TjSize, lineHeight = TjLine) }
        } else {
            if (v.tables.isNotEmpty()) {
                val hasJ = v.tables.any { it.voice == "j" }
                Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VoiceTab("Маълум", voice == "m", true, Modifier.weight(1f)) { voice = "m" }
                    VoiceTab("Маҷҳул", voice == "j", hasJ, Modifier.weight(1f)) { voice = "j" }
                }
                v.tables.filter { it.voice == voice }.forEach { VerbTableView(it.title, it.rows) }
            }
            if (v.note.isNotEmpty()) Card { Text(v.note, color = Muted, fontSize = TjSize, lineHeight = TjLine) }
        }
    }
}

@Composable
private fun SectionBtn(x: VerbSection, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (on) Green else Color.White)
            .border(2.dp, Green, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${x.n}. ${x.name}", color = if (on) Color.White else Green, fontWeight = FontWeight.Bold, fontSize = 12.sp, textAlign = TextAlign.Center)
        Text(x.ar, color = if (on) Color.White else Green, fontSize = 15.sp, style = ArStyle, textAlign = TextAlign.Center)
    }
}

@Composable
private fun VoiceTab(text: String, on: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.alpha(if (enabled) 1f else 0.4f).clip(RoundedCornerShape(14.dp)).background(if (on) Green else Color.White)
            .border(2.dp, Green, RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) Color.White else Green, fontWeight = FontWeight.Bold) }
}

@Composable
fun VerbTableView(title: String, rows: List<VerbRow>) {
    Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp))
    Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)) {
        rows.forEachIndexed { k, r ->
            if (k > 0) HorizontalDivider(color = Line)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(r.label, color = Muted, fontSize = 12.sp)
                    if (r.pronAr != null) {
                        Text(buildAnnotatedString {
                            withStyle(SpanStyle(color = Gold2, fontWeight = FontWeight.Bold, fontSize = 16.sp)) { append(r.pronAr) }
                            append(" · " + (r.pronTj ?: ""))
                        }, color = Ink, fontSize = 13.sp)
                        Text(r.pronGram ?: "", color = Gold2, fontSize = 14.sp, style = ArStyle)
                    }
                    Text(r.tj, color = Ink, fontSize = TjSize, lineHeight = TjLine)
                }
                Spacer(Modifier.width(10.dp))
                // the ending that marks the fāʿil is shown in gold
                Text(if (r.stem != null && r.end != null) buildAnnotatedString {
                    append(r.stem)
                    withStyle(SpanStyle(color = Gold2)) { append(r.end) } // colour only: a weight change would break the joining of letters
                } else AnnotatedString(r.ar), color = Ink, fontSize = 23.sp, textAlign = TextAlign.End, style = ArStyle)
            }
        }
    }
}
