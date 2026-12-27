package tj.arabic.lessons

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

private val isAr = Regex("[\\u0600-\\u06FF]")

@Composable
private fun BigCard(icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardC)
            .clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp).clip(RoundedCornerShape(16.dp)).background(Green), contentAlignment = Alignment.Center) { Text(icon, fontSize = 26.sp) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(sub, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** «Тестҳо» tab: four sections. */
@Composable
fun TestsHome(onDrills: () -> Unit, onBooks: () -> Unit, onAbwab: () -> Unit, onMistakes: () -> Unit) {
    val me by Repo.me.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        GreenHeader {
            BannerTitle("Тестҳо", "Бахшро интихоб кунед")
            me?.stats?.let { Text("Миёнаи натиҷа: ${it.avgScore}% · супорида: ${it.completed}", color = BannerText, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
        }
        Spacer(Modifier.height(6.dp))
        BigCard("✍️", "Машқҳо", isoArabic("Машқҳои кӯтоҳ: «ال» ва танвин, исм ва феъл, сийғаҳо, маълум ва маҷҳул, бобҳо…"), onDrills)
        BigCard("📝", "Саволу ҷавоб аз 4 китоб", "Тестҳои ҳамаи дарсҳо: Амсила, Бидон, Муқаддимотӣ, Мутавассита", onBooks)
        BigCard("📚", "22 боби сарф", "Ҷустуҷӯи феъл: боб, сарфи сағир, 14 сийға, маълум ва маҷҳул", onAbwab)
        BigCard("❌", "Хатогиҳо", "Хатоҳои шумо дар тестҳо, аз рӯйи китобҳо", onMistakes)
    }
}

@Composable
private fun SubHeader(title: String, sub: String, onBack: () -> Unit) {
    GreenHeader {
        BackChip(onBack)
        Spacer(Modifier.height(10.dp))
        BannerTitle(title, sub)
    }
}

@Composable
fun AbwabScreen(onBack: () -> Unit, onVerb: (Int) -> Unit, onBab: (Int) -> Unit) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        SubHeader("22 боби сарф", "Феълро нависед ё бобро интихоб кунед", onBack)
        VerbSearch(onVerb)
        AbwabList(onBab)
    }
}

@Composable
fun DrillsScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    BackHandler(onBack = onBack)
    var list by remember { mutableStateOf(Repo.drillsCache) }
    var err by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { list = Repo.drills(); err = null } catch (e: Exception) { if (list == null) err = e.message } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        SubHeader("Машқҳо", "Ҷавоб фавран санҷида мешавад. Ба пешрафт ва рейтинг таъсир намерасонад.", onBack)
        err?.let { Card { Text(it, color = Muted) } }
        val l = list
        if (l == null && err == null) Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
        l?.groupBy { it.book }?.forEach { (book, sets) ->
            Text(book, color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp))
            sets.forEach { d ->
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
                        .clickable { onOpen(d.id) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (d.count > 0) "📝" else "✍️", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.title, color = Ink, fontWeight = FontWeight.SemiBold)
                        Text(d.info.ifBlank { if (d.count > 0) "${d.count} савол · ҳар бор 30-тои нав" else "Ҳар бор 30 саволи нав" }, color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DrillScreen(id: String, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var data by remember(id) { mutableStateOf<DrillData?>(null) }
    var err by remember(id) { mutableStateOf<String?>(null) }
    var index by remember(id) { mutableIntStateOf(0) }
    var right by remember(id) { mutableIntStateOf(0) }
    var picked by remember(id) { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()
    fun load() { scope.launch { try { data = Repo.drill(id); index = 0; right = 0; picked = null; err = null; scroll.scrollTo(0) } catch (e: Exception) { err = e.message } } }
    LaunchedEffect(id) { load() }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(bottom = 16.dp)) {
        val d = data
        SubHeader(d?.title ?: "Машқ", d?.book ?: "", onBack)
        if (d == null) {
            err?.let { Card { Text(it, color = Muted); Spacer(Modifier.height(10.dp)); BigButton("Аз нав кӯшиш кардан") { load() } } }
                ?: Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
            return@Column
        }
        val n = d.questions.size
        if (index >= n) {
            Card {
                Text(if (right >= n * 0.8) "🎉" else "📖", fontSize = 56.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Text("Натиҷа: $right аз $n", color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                BigButton("Боз саволҳои нав") { load() }
                Spacer(Modifier.height(8.dp))
                Text("Ба рӯйхати машқҳо", color = Green, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(10.dp), textAlign = TextAlign.Center)
            }
            return@Column
        }
        Text("📌 " + d.rule, color = Muted, fontSize = 14.sp, lineHeight = 20.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(SearchBg).padding(14.dp))
        LinearProgressIndicator(progress = { index.toFloat() / n }, Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(6.dp).clip(CircleShape), color = Green, trackColor = Line)
        val q = d.questions[index]
        SoundToggle()
        if (q.kind == "build") {
            BuildCard(q, index, n, onResult = { ok -> if (ok) { right++; OkSound.play(ctx) } },
                onNext = { index++; picked = null; scope.launch { scroll.animateScrollTo(0) } })
            return@Column
        }
        if (q.kind == "tashkil") {
            TashkilCard(q, index, n, onResult = { ok -> if (ok) { right++; OkSound.play(ctx) } },
                onNext = { index++; picked = null; scope.launch { scroll.animateScrollTo(0) } })
            return@Column
        }
        Card {
            Text("Саволи ${index + 1} аз $n", color = Muted, fontSize = 13.sp)
            Text(q.text, color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
            q.options.forEachIndexed { k, o ->
                val p = picked
                val bg = when { p == null -> Color.White; k == q.correct -> Color(0xFFE3F4EA); k == p -> Color(0xFFFBE9E5); else -> Color.White }
                val bd = when { p == null -> Color.Transparent; k == q.correct -> Color(0xFF1F8A5B); k == p -> Color(0xFFB4483A); else -> Color.Transparent }
                val ar = isPureArabic(o)
                Text(o, color = Ink, fontSize = if (ar) 25.sp else 17.sp, lineHeight = if (ar) 40.sp else 24.sp,
                    style = if (ar) ArAuto else androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content),
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bg).border(2.dp, bd, RoundedCornerShape(14.dp))
                        .clickable(enabled = p == null) { picked = k; if (k == q.correct) { right++; OkSound.play(ctx) } }.padding(horizontal = 14.dp, vertical = if (ar) 6.dp else 13.dp))
            }
            picked?.let { p ->
                Text((if (p == q.correct) "✓ Дуруст! " else "✗ Нодуруст. ") + q.explanation, color = Ink, fontSize = 15.sp, lineHeight = 22.sp,
                    modifier = Modifier.padding(top = 12.dp), style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
                Spacer(Modifier.height(12.dp))
                BigButton(if (index + 1 < n) "Саволи навбатӣ" else "Натиҷа") { index++; picked = null; scope.launch { scroll.animateScrollTo(0) } }
            }
        }
    }
}


/** Short chime for a correct answer in practice tests. */
object OkSound {
    var enabled by mutableStateOf(true)
    private var loaded = false
    fun init(ctx: android.content.Context) { if (!loaded) { loaded = true; enabled = ctx.getSharedPreferences("app", 0).getBoolean("sound", true) } }
    fun toggle(ctx: android.content.Context) { enabled = !enabled; ctx.getSharedPreferences("app", 0).edit().putBoolean("sound", enabled).apply() }
    private var pool: android.media.SoundPool? = null
    private var id = 0
    private var ready = false
    fun play(ctx: android.content.Context) {
        init(ctx); if (!enabled) return
        try {
            val p = pool ?: android.media.SoundPool.Builder().setMaxStreams(2)
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_GAME)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build().also { sp ->
                    pool = sp
                    sp.setOnLoadCompleteListener { s, sid, st -> if (st == 0) { ready = true; s.play(sid, 0.6f, 0.6f, 1, 0, 1f) } }
                    id = sp.load(ctx.applicationContext, R.raw.ok, 1)
                }
            if (ready) p.play(id, 0.6f, 0.6f, 1, 0, 1f)
        } catch (_: Throwable) {}
    }
}


private val TSK_MARKS = listOf("\u064E" to "фатҳа", "\u064F" to "замма", "\u0650" to "касра", "\u0652" to "сукун",
    "\u064B" to "танвини насб", "\u064C" to "танвини рафъ", "\u064D" to "танвини ҷарр")

/** Ҳаракатгузории дастӣ: хонанда ба ҳар ҳарф (ё охири ҳар калима) ҳаракат мегузорад. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TashkilCard(q: DrillQ, key: Int, n: Int, onResult: (Boolean) -> Unit, onNext: () -> Unit) {
    val units = q.units
    val vow = remember(key) { mutableStateListOf<String>().apply { repeat(units.size) { add("") } } }
    val sh = remember(key) { mutableStateListOf<Boolean>().apply { repeat(units.size) { add(false) } } }
    var sel by remember(key) { mutableIntStateOf(units.indexOfFirst { it.e }) }
    var done by remember(key) { mutableStateOf(false) }
    var warn by remember(key) { mutableStateOf(false) }
    fun cur(i: Int): String { val u = units[i]; return if (!u.e) u.b else u.b + (if (sh[i]) "\u0651" else "") + vow[i] + u.t }
    fun okAt(i: Int) = (if (sh[i]) "\u0651" else "") + vow[i] == units[i].a
    Card {
        Text("Саволи ${key + 1} аз $n", color = Muted, fontSize = 13.sp)
        Text(q.text, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
        Text(units.indices.joinToString(q.sep) { cur(it) }, style = ArRtl.copy(fontSize = 38.sp, lineHeight = 70.sp, textAlign = TextAlign.Center), color = Ink,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 10.dp, vertical = 4.dp))
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
            FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                units.forEachIndexed { i, u ->
                    val bd = when { done && u.e && okAt(i) -> Color(0xFF1F8A5B); done && u.e -> Color(0xFFB4483A); !done && i == sel -> Green; else -> Line }
                    val bg = when { done && u.e && okAt(i) -> Color(0xFFE3F4EA); done && u.e -> Color(0xFFFBE9E5); else -> Color.White }
                    Text(if (u.e) cur(i) else u.b.ifBlank { "·" }, style = ArRtl.copy(fontSize = 30.sp, lineHeight = 52.sp, textAlign = TextAlign.Center),
                        color = if (u.e) Ink else Muted,
                        modifier = Modifier.widthIn(min = 52.dp).clip(RoundedCornerShape(12.dp)).background(bg).border(2.dp, bd, RoundedCornerShape(12.dp))
                            .clickable(enabled = !done && u.e) { sel = i }.padding(horizontal = 10.dp))
                }
            }
        }
        if (!done) {
            val rows = (TSK_MARKS.map { it.first to it.second } + ("SH" to "шадда")).chunked(4)
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (m, name) ->
                        val on = m == "SH" && sel >= 0 && sh[sel]
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) Color(0xFFE3F4EA) else Color.White)
                            .border(2.dp, if (on) Green else Line, RoundedCornerShape(12.dp))
                            .clickable {
                                if (sel < 0) return@clickable
                                if (m == "SH") sh[sel] = !sh[sel] else {
                                    vow[sel] = m
                                    val nx = units.indices.firstOrNull { it > sel && units[it].e && vow[it].isEmpty() }
                                    if (nx != null) sel = nx
                                }
                            }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("ـ" + (if (m == "SH") "\u0651" else m), style = ArRtl.copy(fontSize = 28.sp, lineHeight = 44.sp), color = Ink)
                            Text(name, color = Muted, fontSize = 11.sp)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (warn) Text("Ба ҳамаи ҳарфҳо ҳаракат гузоред", color = Color(0xFFB4483A), fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(12.dp))
            BigButton("Санҷидан") {
                if (units.indices.any { units[it].e && vow[it].isEmpty() }) { warn = true; return@BigButton }
                done = true
                onResult(units.indices.all { !units[it].e || okAt(it) })
            }
        } else {
            val all = units.indices.all { !units[it].e || okAt(it) }
            Text((if (all) "✓ Дуруст! " else "✗ Нодуруст. ") + q.explanation, color = Ink, fontSize = 15.sp, lineHeight = 22.sp,
                modifier = Modifier.padding(top = 12.dp), style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
            Spacer(Modifier.height(12.dp))
            BigButton(if (key + 1 < n) "Саволи навбатӣ" else "Натиҷа") { onNext() }
        }
    }
}


@Composable
fun SoundToggle() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { OkSound.init(ctx) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
        Text((if (OkSound.enabled) "🔊 Садо: фаъол" else "🔇 Садо: хомӯш"), fontSize = 14.sp, color = Green,
            modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFFE3F4EA)).clickable { OkSound.toggle(ctx) }.padding(horizontal = 12.dp, vertical = 6.dp))
    }
}

/** Калимасозӣ ва ҷумласозӣ аз ҳарфҳо/калимаҳои омехта. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildCard(q: DrillQ, key: Int, n: Int, onResult: (Boolean) -> Unit, onNext: () -> Unit) {
    val pick = remember(key) { mutableStateListOf<Int>() }
    var done by remember(key) { mutableStateOf(false) }
    val ok = done && pick.map { q.tiles[it] } == q.answer
    val tileStyle = ArRtl.copy(fontSize = 28.sp, lineHeight = 48.sp, textAlign = TextAlign.Center)
    Card {
        Text("Саволи ${key + 1} аз $n", color = Muted, fontSize = 13.sp)
        Text(q.text, color = Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp, modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
            style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) {
            val bd = when { !done -> Line; ok -> Color(0xFF1F8A5B); else -> Color(0xFFB4483A) }
            val bg = when { !done -> Color.White; ok -> Color(0xFFE3F4EA); else -> Color(0xFFFBE9E5) }
            FlowRow(Modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp)).background(bg).border(2.dp, bd, RoundedCornerShape(14.dp)).padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (pick.isEmpty()) Text("Аз поён интихоб кунед", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(10.dp))
                pick.forEachIndexed { j, k ->
                    Text(q.tiles[k], style = tileStyle, color = Ink, modifier = Modifier.widthIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF2F8F4))
                        .border(2.dp, Green, RoundedCornerShape(12.dp)).clickable(enabled = !done) { pick.removeAt(j) }.padding(horizontal = 10.dp))
                }
            }
            if (q.sep.isEmpty() && pick.isNotEmpty())
                Text(pick.joinToString("") { q.tiles[it] }, style = ArRtl.copy(fontSize = 30.sp, lineHeight = 54.sp, textAlign = TextAlign.Center), color = Ink, modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            if (!done) FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                q.tiles.forEachIndexed { k, t ->
                    val used = k in pick
                    Text(t, style = tileStyle, color = if (used) Line else Ink, modifier = Modifier.widthIn(min = 46.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                        .border(2.dp, Line, RoundedCornerShape(12.dp)).clickable(enabled = !used) { pick.add(k) }.padding(horizontal = 10.dp))
                }
            }
        }
        if (!done) {
            Spacer(Modifier.height(12.dp))
            BigButton("Санҷидан", enabled = pick.isNotEmpty()) { done = true; onResult(pick.map { q.tiles[it] } == q.answer) }
        } else {
            Text((if (ok) "✓ Дуруст! " else "✗ Нодуруст. ") + "Ҷавоби дуруст:", color = Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text(q.full, style = ArRtl.copy(fontSize = 28.sp, lineHeight = 50.sp), color = Ink, modifier = Modifier.fillMaxWidth())
            Text(q.explanation, color = Ink, fontSize = 15.sp, lineHeight = 22.sp, style = androidx.compose.ui.text.TextStyle(textDirection = TextDirection.Content))
            Spacer(Modifier.height(12.dp))
            BigButton(if (key + 1 < n) "Саволи навбатӣ" else "Натиҷа") { onNext() }
        }
    }
}
