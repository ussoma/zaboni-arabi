package tj.arabic.lessons

import android.content.ComponentName
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.delay

// ---------- colors ----------
val Green = Color(0xFF0F5C4A)
val GreenDark = Color(0xFF0A3F33)
val Gold = Color(0xFFC8943B)
val GoldLight = Color(0xFFF3D79C)
val Bg = Color(0xFFF6F1E7)
val CardC = Color(0xFFFFFDF8)
val Ink = Color(0xFF1D2A26)
val Muted = Color(0xFF6B7A74)
val Line = Color(0xFFE6DCCB)
val Mint = Color(0xFFEEF4F1)
val RightC = Color(0xFF1F8A5B)
val WrongC = Color(0xFFC2452D)

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = s % 3600 / 60; val x = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%d:%02d".format(m, x)
}
fun mb(b: Long) = "%.1f МБ".format(b / 1048576.0)
fun isArabic(s: String) = s.any { it in '؀'..'ۿ' }

// ---------- player state ----------
class PlayerUi : Player.Listener {
    var controller: MediaController? = null
        private set
    var lessonId by mutableStateOf<Int?>(null)
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var speed by mutableFloatStateOf(1f)
    var quiz by mutableStateOf<Lesson?>(null)

    fun attach(c: MediaController) {
        controller = c
        c.addListener(this)
        sync()
        if (c.playbackState == Player.STATE_ENDED) handleEnded()
    }

    fun detach() {
        controller?.removeListener(this)
        controller = null
    }

    private fun sync() {
        val c = controller ?: return
        c.currentMediaItem?.mediaId?.toIntOrNull()?.let { lessonId = it }
        playing = c.isPlaying
        buffering = c.playbackState == Player.STATE_BUFFERING
        position = c.currentPosition
        if (c.duration > 0) duration = c.duration
        speed = c.playbackParameters.speed
    }

    override fun onEvents(player: Player, events: Player.Events) = sync()

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (!isPlaying) savePosition()
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) handleEnded()
    }

    private fun handleEnded() {
        val id = lessonId ?: return
        Repo.setPos(id, 0)
        Repo.setListened(id)
        val l = Repo.lesson(id) ?: return
        if (l.questions.isNotEmpty() && !Repo.passed(id)) quiz = l
    }

    fun savePosition() {
        val c = controller ?: return
        val id = lessonId ?: return
        if (c.playbackState == Player.STATE_ENDED || c.mediaItemCount == 0) return
        val p = c.currentPosition
        val d = c.duration
        if (d > 0 && d - p < 10_000) {
            Repo.setListened(id); Repo.setPos(id, 0)
        } else Repo.setPos(id, p)
    }

    fun play(l: Lesson) {
        val c = controller ?: return
        if (lessonId == l.id && c.mediaItemCount > 0) {
            if (c.isPlaying) c.pause() else {
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
                c.play()
            }
            return
        }
        savePosition()
        val item = MediaItem.Builder()
            .setMediaId(l.id.toString())
            .setUri(Uri.fromFile(Repo.audioFile(l)))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(l.title)
                    .setArtist(Repo.content.value?.appTitle ?: "")
                    .build()
            )
            .build()
        val start = Repo.pos(l.id)
        lessonId = l.id
        duration = l.duration * 1000L
        position = start
        c.setMediaItem(item, start)
        c.prepare()
        c.setPlaybackSpeed(speed)
        c.play()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }

    fun seekBy(ms: Long) {
        val c = controller ?: return
        val max = if (c.duration > 0) c.duration else Long.MAX_VALUE
        c.seekTo((c.currentPosition + ms).coerceIn(0, max))
        position = c.currentPosition
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        position = ms
    }

    fun changeSpeed(s: Float) {
        speed = s
        controller?.setPlaybackSpeed(s)
    }
}

// ---------- activity ----------
class MainActivity : ComponentActivity() {
    private val ui = PlayerUi()
    private var future: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Green, onPrimary = Color.White, background = Bg,
                    surface = CardC, onSurface = Ink, secondary = Gold,
                )
            ) { AppScreen(ui) }
        }
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        val f = MediaController.Builder(this, token).buildAsync()
        future = f
        f.addListener({ runCatching { ui.attach(f.get()) } }, ContextCompat.getMainExecutor(this))
        Repo.refresh()
    }

    override fun onStop() {
        ui.savePosition()
        ui.detach()
        future?.let { MediaController.releaseFuture(it) }
        future = null
        super.onStop()
    }
}

// ---------- screens ----------
@Composable
fun AppScreen(ui: PlayerUi) {
    val content by Repo.content.collectAsStateWithLifecycle()
    val loading by Repo.loading.collectAsStateWithLifecycle()
    val error by Repo.error.collectAsStateWithLifecycle()
    val downloads by Repo.downloads.collectAsStateWithLifecycle()
    val filesVersion by Repo.filesVersion.collectAsStateWithLifecycle()
    val progressVersion by Repo.progressVersion.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { Repo.messages.collect { snack.showSnackbar(it) } }
    LaunchedEffect(ui.playing) {
        var n = 0
        while (ui.playing) {
            ui.controller?.let { ui.position = it.currentPosition }
            delay(500)
            if (++n % 8 == 0) ui.savePosition()
        }
    }

    fun openLesson(l: Lesson) {
        val c = Repo.content.value ?: return
        when {
            !Repo.isUnlocked(c, l) -> Repo.messages.tryEmit("Аввал тести дарси пешинаро супоред 🔒")
            l.audio == null -> Repo.messages.tryEmit("Аудиои ин дарс ҳанӯз нест")
            Repo.isDownloaded(l) -> ui.play(l)
            downloads.containsKey(l.id) -> Unit
            else -> {
                Repo.messages.tryEmit("Дарс як бор зеркашӣ мешавад ва баъд бе интернет кор мекунад")
                Repo.download(l) { ui.play(l) }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Bg)) {
        val c = content
        when {
            c == null && error == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Green)
            c == null -> ErrorView(error ?: "", loading) { Repo.refresh() }
            else -> key(filesVersion, progressVersion) {
                LessonList(c, ui, downloads, loading, ::openLesson, onQuiz = { ui.quiz = it })
            }
        }
        if (ui.lessonId != null && c != null) {
            PlayerBar(ui, c, Modifier.align(Alignment.BottomCenter), ::openLesson)
        }
        SnackbarHost(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
        ui.quiz?.let { l ->
            QuizScreen(
                lesson = l,
                next = c?.let { Repo.nextLesson(it, l) },
                onClose = { ui.quiz = null },
                onNext = { nxt -> ui.quiz = null; openLesson(nxt) },
            )
        }
    }
}

@Composable
fun ErrorView(msg: String, loading: Boolean, retry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Rounded.WifiOff, null, tint = Muted, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(16.dp))
        Text(msg, textAlign = TextAlign.Center, color = Ink, fontSize = 17.sp)
        Spacer(Modifier.height(20.dp))
        Button(onClick = retry, enabled = !loading) { Text(if (loading) "Интизор шавед…" else "Аз нав кӯшиш кардан") }
    }
}

@Composable
fun Header(c: Content, loading: Boolean) {
    val all = c.allLessons
    val passed = all.count { Repo.passed(it.id) }
    val saved = all.count { Repo.isDownloaded(it) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Brush.linearGradient(listOf(Green, GreenDark)))
            .statusBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 26.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = GoldLight, strokeWidth = 2.dp)
            else IconButton(onClick = { Repo.refresh() }) { Icon(Icons.Rounded.Refresh, "Навсозӣ", tint = Color.White.copy(alpha = .8f)) }
        }
        Text("تَعَلَّمِ العَرَبِيَّة", color = GoldLight, fontSize = 34.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
        Spacer(Modifier.height(6.dp))
        Text(c.appTitle, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("Гӯш кунед, такрор кунед, ёд гиред", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Stat("$passed / ${all.size}", "тест супорида шуд", Modifier.weight(1f))
            Stat("$saved", "дарс дар телефон", Modifier.weight(1f))
        }
    }
}

@Composable
fun Stat(big: String, small: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .1f)).padding(12.dp)) {
        Text(big, color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text(small, color = Color.White.copy(alpha = .8f), fontSize = 12.sp)
    }
}

@Composable
fun LessonList(
    c: Content,
    ui: PlayerUi,
    downloads: Map<Int, Float>,
    loading: Boolean,
    onOpen: (Lesson) -> Unit,
    onQuiz: (Lesson) -> Unit,
) {
    val numbers = remember(c) { c.allLessons.mapIndexed { i, l -> l.id to i + 1 }.toMap() }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = if (ui.lessonId != null) 200.dp else 40.dp),
    ) {
        item { Header(c, loading) }
        if (c.chapters.isEmpty()) item {
            Text("Дарсҳо ба зудӣ илова мешаванд.", color = Muted, modifier = Modifier.padding(24.dp))
        }
        c.chapters.forEach { ch ->
            item(key = "ch${ch.id}") {
                val missing = ch.lessons.filter { it.audio != null && !Repo.isDownloaded(it) && Repo.isUnlocked(c, it) }
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 22.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(ch.title.uppercase(), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp, modifier = Modifier.weight(1f))
                    if (missing.size > 1) TextButton(onClick = {
                        missing.forEach { Repo.download(it) }
                        Repo.messages.tryEmit("${missing.size} дарс зеркашӣ мешавад. Беҳтар аст дар Wi-Fi.")
                    }) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp))
                        Text("Ҳамаро зеркашӣ", fontSize = 13.sp)
                    }
                }
            }
            items(ch.lessons, key = { it.id }) { l ->
                LessonRow(
                    l = l, number = numbers[l.id] ?: 0,
                    unlocked = Repo.isUnlocked(c, l),
                    downloaded = Repo.isDownloaded(l),
                    progress = downloads[l.id],
                    active = ui.lessonId == l.id,
                    playing = ui.lessonId == l.id && ui.playing,
                    onOpen = { onOpen(l) }, onQuiz = { onQuiz(l) },
                )
            }
        }
    }
}

@Composable
fun LessonRow(
    l: Lesson, number: Int, unlocked: Boolean, downloaded: Boolean, progress: Float?,
    active: Boolean, playing: Boolean, onOpen: () -> Unit, onQuiz: () -> Unit,
) {
    val passed = Repo.passed(l.id)
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .padding(horizontal = 14.dp, vertical = 5.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (unlocked) CardC else CardC.copy(alpha = .55f))
            .border(if (active) 2.dp else 1.dp, if (active) Green.copy(alpha = .6f) else Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onOpen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (passed) Green else Mint),
            contentAlignment = Alignment.Center,
        ) {
            when {
                !unlocked -> Icon(Icons.Rounded.Lock, null, tint = Muted, modifier = Modifier.size(20.dp))
                playing -> Icon(Icons.Rounded.GraphicEq, null, tint = if (passed) Color.White else Green)
                passed -> Icon(Icons.Rounded.Check, null, tint = Color.White)
                else -> Text("$number", color = Green, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (unlocked) Ink else Muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            when {
                !unlocked -> Text("Аввал тести дарси ${number - 1}-ро супоред", fontSize = 13.sp, color = Muted)
                progress != null -> {
                    Text("Зеркашӣ… ${(progress * 100).toInt()}%", fontSize = 13.sp, color = Green)
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().height(4.dp).clip(CircleShape),
                        color = Gold, trackColor = Line)
                }
                else -> {
                    val pos = Repo.pos(l.id)
                    val info = buildString {
                        append("${(l.duration + 30) / 60} дақ")
                        if (downloaded) append(" · дар телефон ✓") else if (l.audioSize > 0) append(" · ${mb(l.audioSize)}")
                    }
                    Text(info, fontSize = 13.sp, color = Muted)
                    if (pos > 5000 && l.duration > 0) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { (pos / 1000f / l.duration).coerceIn(0f, 1f) },
                            Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Gold, trackColor = Line)
                    }
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        if (unlocked) {
            if (l.questions.isNotEmpty()) {
                val shape = RoundedCornerShape(50)
                Text(
                    if (passed) "✓ ${Repo.score(l.id)}" else "Тест",
                    fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = if (passed) Green else Color(0xFF8A6420),
                    modifier = Modifier.clip(shape)
                        .background(if (passed) Color(0xFFE4F1EC) else Color(0xFFFBF0D9))
                        .clickable(onClick = onQuiz)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
            if (!downloaded && progress == null && l.audio != null) {
                Icon(Icons.Rounded.Download, "Зеркашӣ", tint = Green, modifier = Modifier.padding(start = 6.dp))
            }
            if (downloaded) Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Бештар", tint = Muted)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text("Нест кардани файл (ҷой холӣ мешавад)") },
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; Repo.deleteFile(l) },
                    )
                }
            }
        }
    }
}

@Composable
fun PlayerBar(ui: PlayerUi, c: Content, modifier: Modifier, onOpen: (Lesson) -> Unit) {
    val l = c.allLessons.firstOrNull { it.id == ui.lessonId } ?: return
    var dragging by remember { mutableStateOf<Float?>(null) }
    val dur = if (ui.duration > 0) ui.duration else l.duration * 1000L
    val shown = dragging?.toLong() ?: ui.position
    Column(
        modifier
            .fillMaxWidth()
            .shadow(16.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .background(CardC)
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(l.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (ui.buffering) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Green)
        }
        Slider(
            value = shown.toFloat().coerceIn(0f, dur.toFloat().coerceAtLeast(1f)),
            onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { ui.seekTo(it.toLong()) }; dragging = null },
            valueRange = 0f..dur.toFloat().coerceAtLeast(1f),
            colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green, inactiveTrackColor = Line),
        )
        Row {
            Text(fmt(shown), fontSize = 12.sp, color = Muted)
            Spacer(Modifier.weight(1f))
            Text(fmt(dur), fontSize = 12.sp, color = Muted)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            val all = c.allLessons
            val i = all.indexOf(l)
            IconButton(onClick = { all.getOrNull(i - 1)?.let(onOpen) }, enabled = i > 0) {
                Icon(Icons.Rounded.SkipPrevious, "Дарси пешина", Modifier.size(28.dp))
            }
            IconButton(onClick = { ui.seekBy(-10_000) }) { Icon(Icons.Rounded.Replay10, "10 сония ба қафо", Modifier.size(30.dp)) }
            FilledIconButton(
                onClick = { ui.toggle() }, modifier = Modifier.size(62.dp),
                colors = IconButtonDefaults.filledIconButtonColors(containerColor = Green),
            ) {
                Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Оғоз/Таваққуф", Modifier.size(34.dp))
            }
            IconButton(onClick = { ui.seekBy(10_000) }) { Icon(Icons.Rounded.Forward10, "10 сония ба пеш", Modifier.size(30.dp)) }
            IconButton(onClick = { all.getOrNull(i + 1)?.let(onOpen) }, enabled = i < all.size - 1) {
                Icon(Icons.Rounded.SkipNext, "Дарси навбатӣ", Modifier.size(28.dp))
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center) {
            listOf(0.75f, 1f, 1.25f, 1.5f).forEach { s ->
                val on = ui.speed == s
                Text(
                    "${if (s == 1f) "1" else s.toString()}×", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (on) Color.White else Ink,
                    modifier = Modifier.padding(horizontal = 3.dp).clip(RoundedCornerShape(50))
                        .background(if (on) Ink else Color.White)
                        .border(1.dp, if (on) Ink else Line, RoundedCornerShape(50))
                        .clickable { ui.changeSpeed(s) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
fun QuizScreen(lesson: Lesson, next: Lesson?, onClose: () -> Unit, onNext: (Lesson) -> Unit) {
    BackHandler(onBack = onClose)
    var index by remember(lesson.id) { mutableIntStateOf(0) }
    var picked by remember(lesson.id) { mutableStateOf<Int?>(null) }
    var checked by remember(lesson.id) { mutableStateOf(false) }
    var right by remember(lesson.id) { mutableIntStateOf(0) }
    val qs = lesson.questions
    val n = qs.size

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState()).padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${lesson.title} · Тест", color = Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (index < n) Text("${index + 1} / $n", color = Muted, fontSize = 14.sp)
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Пӯшидан") }
            }

            if (index >= n) {
                // result
                val ok = right * 100 >= lesson.passPercent * n
                LaunchedEffect(Unit) { if (ok) Repo.setPassed(lesson.id, "$right/$n") }
                Spacer(Modifier.height(48.dp))
                Text(if (ok) "🎉" else "📖", fontSize = 64.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(if (ok) "Офарин! Тест супорида шуд" else "Боз як бор кӯшиш кунед",
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                val need = (lesson.passPercent * n + 99) / 100
                Text(
                    "Ҷавобҳои дуруст: $right аз $n\n" + when {
                        !ok -> "Барои гузаштан камаш $need ҷавоби дуруст лозим аст. Дарсро боз гӯш кунед."
                        next != null -> "«${next.title}» кушода шуд."
                        else -> "Шумо ҳамаи дарсҳоро тамом кардед!"
                    },
                    color = Muted, fontSize = 16.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                if (ok && next != null) BigButton("Ба дарси навбатӣ") { onNext(next) }
                else if (!ok) BigButton("Аз нав супоридан") { index = 0; picked = null; checked = false; right = 0 }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Ба рӯйхат баргаштан", color = Muted) }
                return@Column
            }

            val q = qs[index]
            LinearProgressIndicator(progress = { index.toFloat() / n }, Modifier.fillMaxWidth().padding(vertical = 10.dp).height(5.dp).clip(CircleShape),
                color = Green, trackColor = Line)
            Spacer(Modifier.height(10.dp))
            Text(q.text, fontSize = if (isArabic(q.text) && q.text.length < 12) 34.sp else 20.sp,
                fontWeight = FontWeight.Bold, lineHeight = 28.sp)
            Spacer(Modifier.height(18.dp))
            q.options.forEachIndexed { k, opt ->
                val (bg, bd) = when {
                    checked && k == q.correct -> Color(0xFFE3F4EA) to RightC
                    checked && k == picked -> Color(0xFFFBE9E5) to WrongC
                    picked == k -> Mint to Green
                    else -> Color.White to Line
                }
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp))
                        .background(bg).border(1.5.dp, bd, RoundedCornerShape(14.dp))
                        .clickable(enabled = !checked) { picked = k }
                        .padding(horizontal = 16.dp, vertical = if (isArabic(opt)) 8.dp else 15.dp),
                    contentAlignment = if (isArabic(opt)) Alignment.Center else Alignment.CenterStart,
                ) {
                    Text(opt, fontSize = if (isArabic(opt)) 28.sp else 16.sp, color = Ink)
                }
            }
            Spacer(Modifier.height(16.dp))
            BigButton(
                text = if (!checked) "Тафтиш" else if (index + 1 < n) "Саволи навбатӣ" else "Натиҷа",
                enabled = picked != null,
            ) {
                if (!checked) {
                    checked = true
                    if (picked == q.correct) right++
                } else {
                    index++; picked = null; checked = false
                }
            }
        }
    }
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Green),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}
