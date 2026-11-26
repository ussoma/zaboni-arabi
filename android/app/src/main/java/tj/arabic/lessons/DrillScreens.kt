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

/** «Тестҳо» tab: three sections. */
@Composable
fun TestsHome(onDrills: () -> Unit, onBooks: () -> Unit, onAbwab: () -> Unit) {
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
                        Text(if (d.count > 0) "${d.count} савол · ҳар бор 10-тои нав" else if (d.generated) "Ҳар бор саволҳои нав" else "10 савол", color = Muted, fontSize = 13.sp)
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
    private var pool: android.media.SoundPool? = null
    private var id = 0
    private var ready = false
    fun play(ctx: android.content.Context) {
        try {
            val p = pool ?: android.media.SoundPool.Builder().setMaxStreams(2)
                .setAudioAttributes(android.media.AudioAttributes.Builder()
                    .setUsage(android.media.AudioAttributes.USAGE_GAME)
                    .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build().also { sp ->
                    pool = sp
                    sp.setOnLoadCompleteListener { s, sid, st -> if (st == 0) { ready = true; s.play(sid, 1f, 1f, 1, 0, 1f) } }
                    id = sp.load(ctx.applicationContext, R.raw.ok, 1)
                }
            if (ready) p.play(id, 1f, 1f, 1, 0, 1f)
        } catch (_: Throwable) {}
    }
}
