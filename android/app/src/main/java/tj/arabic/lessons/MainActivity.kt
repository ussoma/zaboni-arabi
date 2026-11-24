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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------- colors (unchanged green theme) ----------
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
val Sand = Color(0xFFEFE7D6)

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = s % 3600 / 60; val x = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%d:%02d".format(m, x)
}
fun mb(b: Long) = "%.1f МБ".format(b / 1048576.0)
fun isArabic(s: String) = s.any { it in '؀'..'ۿ' }
fun ago(t: Long): String {
    if (t <= 0) return "—"
    val d = System.currentTimeMillis() / 1000 - t
    return when { d < 120 -> "ҳозир"; d < 3600 -> "${d / 60} дақ пеш"; d < 86400 -> "${d / 3600} соат пеш"; else -> "${d / 86400} рӯз пеш" }
}
fun day(t: Long): String = SimpleDateFormat("dd.MM", Locale.US).format(Date(t * 1000))

// ---------- player state ----------
class PlayerUi : Player.Listener {
    var controller: MediaController? = null
        private set
    var lessonId by mutableStateOf<Int?>(null)
    var title by mutableStateOf("")
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var speed by mutableFloatStateOf(1f)

    fun attach(c: MediaController) { controller = c; c.addListener(this); sync() }
    fun detach() { controller?.removeListener(this); controller = null }
    private fun sync() {
        val c = controller ?: return
        c.currentMediaItem?.mediaId?.toIntOrNull()?.let { lessonId = it }
        c.currentMediaItem?.mediaMetadata?.title?.let { title = it.toString() }
        playing = c.isPlaying
        buffering = c.playbackState == Player.STATE_BUFFERING
        position = c.currentPosition
        if (c.duration > 0) duration = c.duration
        speed = c.playbackParameters.speed
    }
    override fun onEvents(player: Player, events: Player.Events) = sync()

    fun play(l: LessonItem, startSec: Double) {
        val c = controller ?: return
        if (lessonId == l.id && c.mediaItemCount > 0) { toggle(); return }
        val item = MediaItem.Builder()
            .setMediaId(l.id.toString())
            .setUri(Uri.fromFile(Repo.audioFile(l)))
            .setMediaMetadata(MediaMetadata.Builder().setTitle(l.title).setArtist(Repo.books.value?.appTitle ?: "Забони Арабӣ").build())
            .build()
        val start = if (startSec > l.duration - 10) 0L else (startSec * 1000).toLong()
        lessonId = l.id; title = l.title; duration = l.duration * 1000L; position = start
        c.setMediaItem(item, start); c.prepare(); c.setPlaybackSpeed(speed); c.play()
    }
    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else {
            if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            c.play()
        }
    }
    fun seekBy(ms: Long) { val c = controller ?: return; val max = if (c.duration > 0) c.duration else Long.MAX_VALUE; c.seekTo((c.currentPosition + ms).coerceIn(0, max)) }
    fun seekTo(ms: Long) { controller?.seekTo(ms); position = ms }
    fun changeSpeed(s: Float) { speed = s; controller?.setPlaybackSpeed(s) }
    fun stop() { controller?.run { stop(); clearMediaItems() }; lessonId = null }
}

// ---------- activity ----------
class MainActivity : ComponentActivity() {
    private val ui = PlayerUi()
    private var future: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Color.White, background = Bg, surface = CardC, onSurface = Ink, secondary = Gold)) {
                Root(ui)
            }
        }
    }
    override fun onStart() {
        super.onStart()
        val f = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({ runCatching { ui.attach(f.get()) } }, ContextCompat.getMainExecutor(this))
    }
    override fun onStop() {
        ui.detach()
        future?.let { MediaController.releaseFuture(it) }
        future = null
        super.onStop()
    }
}

sealed interface Screen {
    data object Home : Screen
    data class Lesson(val id: Int) : Screen
    data object Rating : Screen
    data object Profile : Screen
}

@Composable
fun Root(ui: PlayerUi) {
    val token by Repo.token.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Repo.messages.collect { snack.showSnackbar(it) } }
    Box(Modifier.fillMaxSize().background(Bg)) {
        if (token == null) {
            LaunchedEffect(Unit) { ui.stop() }
            AuthScreen()
        } else MainScreens(ui)
        SnackbarHost(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
    }
}

// ---------- shared pieces ----------
@Composable
fun GreenHeader(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(Brush.linearGradient(listOf(Green, GreenDark)))
            .statusBarsPadding()
            .padding(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 26.dp),
        content = content,
    )
}

@Composable
fun ArabicTitle(text: String = "تَعَلَّمِ العَرَبِيَّة") =
    Text(text, color = GoldLight, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)

@Composable
fun Card(modifier: Modifier = Modifier, alpha: Float = 1f, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.padding(horizontal = 14.dp, vertical = 7.dp).fillMaxWidth().alpha(alpha)
            .clip(RoundedCornerShape(18.dp)).background(CardC).border(1.dp, Line, RoundedCornerShape(18.dp)).padding(18.dp),
        content = content,
    )
}

@Composable
fun BigButton(text: String, enabled: Boolean = true, secondary: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(
        onClick = onClick, enabled = enabled, modifier = modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (secondary) Sand else Green, contentColor = if (secondary) Ink else Color.White),
    ) { Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
}

@Composable
fun Field(label: String, value: String, onChange: (String) -> Unit, password: Boolean = false) {
    Text(label, color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 5.dp))
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
        visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text),
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, unfocusedBorderColor = Line, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White),
    )
}

@Composable
fun AvatarPicker(selected: String, onPick: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AVATARS.entries.chunked(8).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { (k, e) ->
                    Box(
                        Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (k == selected) Color(0xFFDCEFE7) else Mint)
                            .border(2.dp, if (k == selected) Green else Color.Transparent, RoundedCornerShape(12.dp))
                            .clickable { onPick(k) },
                        contentAlignment = Alignment.Center,
                    ) { Text(e, fontSize = 20.sp) }
                }
            }
        }
    }
}

// ---------- auth ----------
@Composable
fun AuthScreen() {
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var ava by remember { mutableStateOf("a1") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        GreenHeader {
            ArabicTitle()
            Spacer(Modifier.height(6.dp))
            Text("Забони Арабӣ", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text("Гӯш кунед, такрор кунед, ёд гиред", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
        }
        Card(Modifier.padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Sand).padding(4.dp)) {
                listOf(false to "Даромадан", true to "Сабти ном").forEach { (r, t) ->
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (register == r) Color.White else Color.Transparent)
                            .clickable { register = r; error = "" }.padding(10.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(t, fontWeight = FontWeight.SemiBold, color = if (register == r) Ink else Muted) }
                }
            }
            if (register) Field("Номи шумо", name, { name = it })
            Field("Логин", username, { username = it.trim() })
            Field("Парол", password, { password = it }, password = true)
            if (register) {
                Text("Аватар", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                AvatarPicker(ava) { ava = it }
            }
            if (error.isNotEmpty()) Text(error, color = WrongC, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(14.dp))
            BigButton(if (busy) "Интизор шавед…" else if (register) "Сабти ном" else "Даромадан", enabled = !busy) {
                busy = true; error = ""
                scope.launch {
                    try { if (register) Repo.register(name.trim(), username, password, ava) else Repo.login(username, password) }
                    catch (e: Exception) { error = e.message ?: "Хато" }
                    busy = false
                }
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ---------- main screens with bottom navigation ----------
@Composable
fun MainScreens(ui: PlayerUi) {
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { Repo.loadBooks() }; runCatching { Repo.loadMe() } }
    LaunchedEffect(ui.playing) { while (ui.playing) { ui.controller?.let { ui.position = it.currentPosition }; delay(500) } }

    fun openLesson(l: LessonItem) {
        when (l.state) {
            "locked" -> Repo.messages.tryEmit("Аввал тести дарси пешинаро супоред 🔒")
            "closed" -> Repo.messages.tryEmit("Ин дарс ҳозир баста аст")
            else -> screen = Screen.Lesson(l.id)
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (val s = screen) {
                    Screen.Home -> HomeScreen(ui, ::openLesson)
                    is Screen.Lesson -> LessonScreen(s.id, ui, onBack = { screen = Screen.Home; scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() } } },
                        onOpen = { id -> screen = Screen.Lesson(id) })
                    Screen.Rating -> RatingScreen()
                    Screen.Profile -> ProfileScreen()
                }
            }
            if (ui.lessonId != null) PlayerBar(ui)
            BottomNav(screen) { screen = it }
        }
    }
}

@Composable
fun BottomNav(screen: Screen, go: (Screen) -> Unit) {
    Row(Modifier.fillMaxWidth().background(CardC).border(1.dp, Line).navigationBarsPadding()) {
        listOf(Triple(Screen.Home, "📚", "Дарсҳо"), Triple(Screen.Rating, "🏆", "Рейтинг"), Triple(Screen.Profile, "👤", "Профил")).forEach { (s, icon, label) ->
            val on = s == screen || (s == Screen.Home && screen is Screen.Lesson)
            Column(Modifier.weight(1f).clickable { go(s) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(icon, fontSize = 20.sp)
                Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) Green else Muted)
            }
        }
    }
}

// ---------- home ----------
@Composable
fun HomeScreen(ui: PlayerUi, onOpen: (LessonItem) -> Unit) {
    val books by Repo.books.collectAsStateWithLifecycle()
    val me by Repo.me.collectAsStateWithLifecycle()
    val downloads by Repo.downloads.collectAsStateWithLifecycle()
    val filesVersion by Repo.filesVersion.collectAsStateWithLifecycle()
    var bookId by rememberSaveable { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val b = books
    if (b == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Green)
            Spacer(Modifier.height(16.dp))
            Text("Барои бори аввал интернет лозим аст", color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            BigButton("Аз нав кӯшиш кардан") { scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() }.onFailure { Repo.messages.tryEmit(it.message ?: "") } } }
        }
        return
    }
    val current = b.books.firstOrNull { it.id == bookId } ?: b.books.firstOrNull { it.lessons.isNotEmpty() } ?: b.books.firstOrNull()
    key(filesVersion) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                GreenHeader {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        if (loading) CircularProgressIndicator(Modifier.size(18.dp), color = GoldLight, strokeWidth = 2.dp)
                        else IconButton(onClick = {
                            loading = true
                            scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() }.onFailure { Repo.messages.tryEmit(it.message ?: "") }; loading = false }
                        }) { Icon(Icons.Rounded.Refresh, "Навсозӣ", tint = Color.White.copy(alpha = .8f)) }
                    }
                    ArabicTitle()
                    Spacer(Modifier.height(6.dp))
                    Text(b.appTitle, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                    Text("Гӯш кунед, такрор кунед, ёд гиред", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                    Spacer(Modifier.height(18.dp))
                    val st = me?.stats
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Stat("${st?.points ?: 0}", "хол", Modifier.weight(1f))
                        Stat("${st?.completed ?: 0} / ${st?.totalLessons ?: 0}", "дарс тамом шуд", Modifier.weight(1f))
                        Stat("${st?.rank ?: "—"}", "ҷой дар рейтинг", Modifier.weight(1f))
                    }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    b.books.forEach { bk ->
                        val on = bk.id == current?.id
                        Text(
                            "${bk.title}  ${bk.lessons.count { it.passed }}/${bk.lessons.size}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                            color = if (on) Color.White else Ink,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Green else CardC)
                                .border(1.dp, if (on) Green else Line, RoundedCornerShape(50)).clickable { bookId = bk.id }
                                .padding(horizontal = 16.dp, vertical = 9.dp),
                        )
                    }
                }
            }
            if (current != null) {
                item {
                    Text(current.title.uppercase(), color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
                        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp))
                }
                if (current.lessons.isEmpty()) item { Card { Text("Дар ин китоб дарсҳо ба зудӣ илова мешаванд.", color = Muted) } }
                items(current.lessons, key = { it.id }) { l ->
                    LessonRow(l, current.lessons.indexOf(l) + 1, Repo.isDownloaded(l), downloads[l.id], ui.lessonId == l.id && ui.playing) { onOpen(l) }
                }
            }
        }
    }
}

@Composable
fun Stat(big: String, small: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = .1f)).padding(12.dp)) {
        Text(big, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(small, color = Color.White.copy(alpha = .8f), fontSize = 12.sp, lineHeight = 15.sp)
    }
}

@Composable
fun LessonRow(l: LessonItem, number: Int, downloaded: Boolean, progress: Float?, playing: Boolean, onClick: () -> Unit) {
    val open = l.open
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(if (open) CardC else CardC.copy(alpha = .55f)).border(1.dp, Line, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (l.passed) Green else Mint), contentAlignment = Alignment.Center) {
            when {
                !open -> Icon(Icons.Rounded.Lock, null, tint = Muted, modifier = Modifier.size(20.dp))
                playing -> Icon(Icons.Rounded.GraphicEq, null, tint = if (l.passed) Color.White else Green)
                l.passed -> Icon(Icons.Rounded.Check, null, tint = Color.White)
                else -> Text("$number", color = Green, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = if (open) Ink else Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            val info = when {
                l.state == "closed" -> "Ҳозир баста аст"
                !open -> "Аввал тести дарси ${number - 1}-ро супоред"
                progress != null -> "Зеркашӣ… ${(progress * 100).toInt()}%"
                l.passed -> "Тамом шуд ✓ · тест ${l.best}%"
                l.listened > 0 -> "Гӯш кардед ${l.listened}%" + if (downloaded) " · дар телефон ✓" else ""
                else -> "${(l.duration + 30) / 60} дақ" + if (downloaded) " · дар телефон ✓" else if (l.audioSize > 0) " · ${mb(l.audioSize)}" else ""
            }
            Text(info, fontSize = 13.sp, color = if (progress != null) Green else Muted)
            if (open) {
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(progress = { progress ?: if (l.passed) 1f else (l.listened / 100f).coerceIn(0f, 1f) },
                    Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Gold, trackColor = Line)
            }
        }
        if (open && l.questions > 0) {
            Spacer(Modifier.width(8.dp))
            Text(if (l.passed) "✓ ${l.best}%" else "Тест", fontSize = 12.sp, fontWeight = FontWeight.Bold,
                color = if (l.passed) Green else Color(0xFF8A6420),
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (l.passed) Color(0xFFE4F1EC) else Color(0xFFFBF0D9)).padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

// ---------- lesson: listen → material → test ----------
@Composable
fun LessonScreen(id: Int, ui: PlayerUi, onBack: () -> Unit, onOpen: (Int) -> Unit) {
    BackHandler(onBack = onBack)
    val scope = rememberCoroutineScope()
    var detail by remember(id) { mutableStateOf<LessonDetail?>(null) }
    var error by remember(id) { mutableStateOf<String?>(null) }
    var reload by remember(id) { mutableIntStateOf(0) }
    var quiz by remember(id) { mutableStateOf(false) }
    val heard by Repo.listened.collectAsStateWithLifecycle()
    val downloads by Repo.downloads.collectAsStateWithLifecycle()
    val filesVersion by Repo.filesVersion.collectAsStateWithLifecycle()
    val books by Repo.books.collectAsStateWithLifecycle()
    val item = books?.all?.firstOrNull { it.id == id }

    LaunchedEffect(id, reload) {
        try { detail = Repo.lesson(id); error = null } catch (e: Exception) { if (detail == null) error = e.message }
    }
    // when the service reports that enough was heard, fetch the lesson again to unlock the material
    val liveListened = heard[id]
    LaunchedEffect(liveListened) {
        val d = detail
        if (liveListened != null && d != null && !d.stepListened && liveListened >= d.listenNeeded) {
            reload++; Repo.messages.tryEmit("Аудио гӯш карда шуд ✓ Акнун маводро хонед")
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GreenHeader {
            Text("← Ба дарсҳо", color = Color.White, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = .14f)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 8.dp))
            Spacer(Modifier.height(14.dp))
            Text(detail?.title ?: item?.title ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(listOfNotNull(detail?.book, detail?.let { fmt(it.duration * 1000L) }).joinToString(" · "), color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
        }
        val d = detail
        if (d == null) {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                if (error != null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(error ?: "", color = Muted, textAlign = TextAlign.Center); Spacer(Modifier.height(12.dp)); BigButton("Аз нав кӯшиш кардан") { reload++ }
                } else CircularProgressIndicator(color = Green)
            }
            return@Column
        }
        val listenedPct = maxOf(d.listened, liveListened ?: 0)

        // 1. listen
        key(filesVersion) {
            Card {
                StepHead(1, "Гӯш кардани дарс", d.stepListened)
                Text(if (d.stepListened) "Аудио гӯш карда шуд ✓" else "Гӯш карда шуд: $listenedPct%. Барои гузаштан бояд камаш ${d.listenNeeded}%-и аудиоро воқеан гӯш кунед.",
                    color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { (listenedPct / 100f).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Gold, trackColor = Line)
                Spacer(Modifier.height(14.dp))
                val dl = downloads[id]
                when {
                    item == null -> {}
                    dl != null -> {
                        Text("Зеркашӣ… ${(dl * 100).toInt()}%", color = Green, fontSize = 14.sp)
                        LinearProgressIndicator(progress = { dl }, Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(CircleShape), color = Green, trackColor = Line)
                    }
                    !Repo.isDownloaded(item) -> BigButton("⬇ Зеркашӣ ва гӯш кардан") {
                        Repo.messages.tryEmit("Дарс як бор зеркашӣ мешавад ва баъд бе интернет кор мекунад")
                        Repo.download(item) { ui.play(item, d.pos) }
                    }
                    else -> {
                        val mine = ui.lessonId == id
                        BigButton(when {
                            mine && ui.playing -> "⏸ Таваққуф"
                            d.pos > 5 && d.pos < d.duration - 10 -> "▶ Давом додан аз ${fmt((d.pos * 1000).toLong())}"
                            d.stepListened -> "▶ Аз нав гӯш кардан"
                            else -> "▶ Гӯш кардан"
                        }) { if (mine) ui.toggle() else ui.play(item, d.pos) }
                        Text("Нест кардани файл аз телефон", color = Muted, fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).clickable { if (ui.lessonId == id) ui.stop(); Repo.deleteFile(item) })
                    }
                }
            }
        }

        // 2. material
        Card(alpha = if (d.stepListened) 1f else .5f) {
            StepHead(2, "Маводи таълимӣ", d.stepListened && d.stepMaterial)
            when {
                !d.hasMaterial -> Text("Ин дарс маводи иловагӣ надорад", color = Muted, fontSize = 13.sp)
                !d.stepListened -> Text("Баъди гӯш кардани аудио кушода мешавад 🔒", color = Muted, fontSize = 13.sp)
                else -> {
                    Text(if (d.materialRead) "Хонда шуд ✓" else "Маводро бодиққат хонед", color = Muted, fontSize = 13.sp)
                    SelectionContainer {
                        Text(d.material, fontSize = 17.sp, lineHeight = 28.sp, color = Ink,
                            modifier = Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFFCF5))
                                .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp))
                    }
                    if (!d.materialRead) {
                        Spacer(Modifier.height(14.dp))
                        BigButton("Хондам ✓") {
                            scope.launch {
                                try { val r = Repo.markMaterial(id); reload++; if (r.optBoolean("passed")) Repo.messages.tryEmit("Дарс тамом шуд ✓") }
                                catch (e: Exception) { Repo.messages.tryEmit(e.message ?: "") }
                            }
                        }
                    }
                }
            }
        }

        // 3. test
        val testReady = d.stepListened && d.stepMaterial
        Card(alpha = if (testReady) 1f else .5f) {
            StepHead(3, "Тест", d.passed)
            when {
                d.questionCount == 0 -> Text("Ин дарс тест надорад", color = Muted, fontSize = 13.sp)
                !testReady -> Text("Баъди гӯш кардан ва хондани мавод кушода мешавад 🔒", color = Muted, fontSize = 13.sp)
                else -> {
                    Text(
                        (if (d.passed) "Супорида шуд ✓ · натиҷаи беҳтарин ${d.best}%" else if (d.attempts > 0) "Натиҷаи беҳтарин ${d.best}% · барои гузаштан ${d.passPercent}% лозим"
                        else "${d.questionCount} савол · барои гузаштан ${d.passPercent}% лозим") + if (d.attempts > 0) " · кӯшишҳо: ${d.attempts}" else "",
                        color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    BigButton(if (d.passed) "Боз супоридан" else if (d.attempts > 0) "Аз нав супоридан" else "Тестро оғоз кунед") {
                        if (ui.playing) ui.toggle(); quiz = true
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    val d = detail
    if (quiz && d != null) {
        QuizScreen(d,
            onClose = { quiz = false; reload++; scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() } } },
            onNext = { next -> quiz = false; scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() }; onOpen(next) } })
    }
}

@Composable
fun StepHead(n: Int, title: String, done: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(if (done) Green else Mint), contentAlignment = Alignment.Center) {
            Text(if (done) "✓" else "$n", color = if (done) Color.White else Green, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

// ---------- quiz (graded on the server) ----------
@Composable
fun QuizScreen(lesson: LessonDetail, onClose: () -> Unit, onNext: (Int) -> Unit) {
    BackHandler(onBack = onClose)
    val scope = rememberCoroutineScope()
    var index by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<Int?>(null) }
    val answers = remember { mutableStateListOf<Int>() }
    var result by remember { mutableStateOf<QuizResult?>(null) }
    var sending by remember { mutableStateOf(false) }
    val qs = lesson.questions
    val n = qs.size

    Surface(Modifier.fillMaxSize(), color = Bg) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${lesson.title} · Тест", color = Muted, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (result == null && n > 0) Text("${index + 1} / $n", color = Muted, fontSize = 14.sp)
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Пӯшидан") }
            }
            val r = result
            if (r != null) {
                Spacer(Modifier.height(40.dp))
                Text(if (r.passed) "🎉" else "📖", fontSize = 64.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(if (r.passed) "Офарин! Тест супорида шуд" else "Боз як бор кӯшиш кунед", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Ҷавобҳои дуруст: ${r.correct} аз ${r.total} (${r.percent}%)\n" + when {
                    !r.passed -> "Барои гузаштан ${r.passPercent}% лозим аст. Дарс ва маводро такрор кунед."
                    r.nextTitle != null -> "«${r.nextTitle}» кушода шуд."
                    else -> "Ин дарс тамом шуд!"
                }, color = Muted, fontSize = 16.sp, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    r.results.forEachIndexed { i, ok ->
                        Text("${i + 1}: ${if (ok) "✓" else "✗"}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (ok) RightC else WrongC,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ok) Color(0xFFE3F4EA) else Color(0xFFFBE9E5)).padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
                Spacer(Modifier.height(26.dp))
                when {
                    r.passed && r.nextId != null -> BigButton("Ба дарси навбатӣ") { onNext(r.nextId) }
                    !r.passed -> BigButton("Аз нав супоридан") { index = 0; picked = null; answers.clear(); result = null }
                }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Пӯшидан", color = Muted) }
                return@Column
            }
            if (n == 0) { Text("Саволҳо бор нашуданд. Интернетро санҷед.", color = Muted); return@Column }
            val q = qs[index]
            LinearProgressIndicator(progress = { index.toFloat() / n }, Modifier.fillMaxWidth().padding(vertical = 10.dp).height(5.dp).clip(CircleShape), color = Green, trackColor = Line)
            Spacer(Modifier.height(10.dp))
            Text(q.text, fontSize = if (isArabic(q.text) && q.text.length < 12) 34.sp else 20.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp)
            Spacer(Modifier.height(18.dp))
            q.options.forEachIndexed { k, opt ->
                val sel = picked == k
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) Mint else Color.White)
                        .border(1.5.dp, if (sel) Green else Line, RoundedCornerShape(14.dp)).clickable { picked = k }
                        .padding(horizontal = 16.dp, vertical = if (isArabic(opt)) 8.dp else 15.dp),
                    contentAlignment = if (isArabic(opt)) Alignment.Center else Alignment.CenterStart,
                ) { Text(opt, fontSize = if (isArabic(opt)) 28.sp else 16.sp, color = Ink) }
            }
            Spacer(Modifier.height(16.dp))
            BigButton(if (sending) "Санҷида истодааст…" else if (index + 1 < n) "Саволи навбатӣ" else "Супоридан", enabled = picked != null && !sending) {
                answers.add(picked!!); picked = null
                if (index + 1 < n) index++ else {
                    sending = true
                    scope.launch {
                        try { result = Repo.submitQuiz(lesson.id, answers.toList()) }
                        catch (e: Exception) { Repo.messages.tryEmit(e.message ?: ""); answers.removeAt(answers.lastIndex) }
                        sending = false
                    }
                }
            }
        }
    }
}

// ---------- player bar ----------
@Composable
fun PlayerBar(ui: PlayerUi) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val dur = ui.duration.coerceAtLeast(1L)
    val shown = dragging?.toLong() ?: ui.position
    Column(
        Modifier.fillMaxWidth().shadow(16.dp, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
            .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(CardC)
            .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(ui.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (ui.buffering) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = Green)
        }
        Slider(
            value = shown.toFloat().coerceIn(0f, dur.toFloat()), onValueChange = { dragging = it },
            onValueChangeFinished = { dragging?.let { ui.seekTo(it.toLong()) }; dragging = null }, valueRange = 0f..dur.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Green, activeTrackColor = Green, inactiveTrackColor = Line),
        )
        Row { Text(fmt(shown), fontSize = 12.sp, color = Muted); Spacer(Modifier.weight(1f)); Text(fmt(dur), fontSize = 12.sp, color = Muted) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { ui.seekBy(-10_000) }) { Icon(Icons.Rounded.Replay10, "10 сония ба қафо", Modifier.size(30.dp)) }
            FilledIconButton(onClick = { ui.toggle() }, modifier = Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = Green)) {
                Icon(if (ui.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Оғоз/Таваққуф", Modifier.size(32.dp))
            }
            IconButton(onClick = { ui.seekBy(10_000) }) { Icon(Icons.Rounded.Forward10, "10 сония ба пеш", Modifier.size(30.dp)) }
            Row {
                listOf(1f, 1.25f, 1.5f, 0.75f).firstOrNull { it == ui.speed }.let { cur ->
                    val next = when (cur) { 0.75f -> 1f; 1f -> 1.25f; 1.25f -> 1.5f; else -> 0.75f }
                    Text("${if (ui.speed == 1f) "1" else ui.speed.toString()}×", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Ink,
                        modifier = Modifier.clip(RoundedCornerShape(50)).border(1.dp, Line, RoundedCornerShape(50)).clickable { ui.changeSpeed(next) }
                            .padding(horizontal = 12.dp, vertical = 7.dp))
                }
            }
        }
    }
}

// ---------- rating ----------
@Composable
fun RatingScreen() {
    var board by remember { mutableStateOf<Leaderboard?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { board = Repo.leaderboard() } catch (e: Exception) { error = e.message } }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 20.dp)) {
        item {
            GreenHeader {
                ArabicTitle("لَوْحَةُ الشَّرَف")
                Spacer(Modifier.height(6.dp))
                Text("Рейтинг", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                Text("Барои ҳар дарси тамомшуда 100 хол + натиҷаи тест, барои ҳар рӯзи омӯзиш 10 хол", color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
            }
            Spacer(Modifier.height(10.dp))
        }
        val b = board
        if (b == null) item {
            Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                if (error != null) Text(error ?: "", color = Muted, textAlign = TextAlign.Center) else CircularProgressIndicator(color = Green)
            }
        } else {
            if (b.top.isEmpty()) item { Card { Text("Ҳоло касе нест. Аввалин шавед!", color = Muted) } }
            items(b.top, key = { it.id }) { LeaderRowView(it) }
            if (b.me != null && b.top.none { it.me }) {
                item { Text("…", color = Muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                item { LeaderRowView(b.me) }
            }
        }
    }
}

@Composable
fun LeaderRowView(r: LeaderRow) {
    Row(
        Modifier.padding(horizontal = 14.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
            .border(if (r.me) 2.dp else 1.dp, if (r.me) Green.copy(alpha = .6f) else Line, RoundedCornerShape(16.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(if (r.rank in 1..3) listOf("🥇", "🥈", "🥉")[r.rank - 1] else "${r.rank}", fontWeight = FontWeight.Bold, color = Muted,
            modifier = Modifier.width(32.dp), textAlign = TextAlign.Center)
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(Mint), contentAlignment = Alignment.Center) { Text(avatar(r.avatar), fontSize = 24.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(r.name + if (r.me) " (шумо)" else "", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${r.completed} дарс · ${r.activeDays} рӯзи фаъол", color = Muted, fontSize = 13.sp)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("${r.points}", color = Green, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("хол", color = Muted, fontSize = 11.sp)
        }
    }
}

// ---------- profile ----------
@Composable
fun ProfileScreen() {
    val me by Repo.me.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { Repo.loadMe() }.onFailure { Repo.messages.tryEmit(it.message ?: "") } }
    val m = me
    var name by remember(m?.user?.name) { mutableStateOf(m?.user?.name ?: "") }
    var ava by remember(m?.user?.avatar) { mutableStateOf(m?.user?.avatar ?: "a1") }
    var oldPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GreenHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                    Text(avatar(m?.user?.avatar), fontSize = 36.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(m?.user?.name ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("@" + (m?.user?.username ?: ""), color = Color.White.copy(alpha = .8f), fontSize = 14.sp)
                }
            }
        }
        if (m == null) { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }; return@Column }
        val s = m.stats
        Card {
            listOf(
                listOf("${s.points}" to "хол", (if (s.rank != null) "${s.rank} / ${s.users}" else "—") to "ҷой дар рейтинг"),
                listOf("${s.completed} / ${s.totalLessons}" to "дарси тамомшуда", "${s.percent}%" to "пешрафти умумӣ"),
                listOf("${s.activeDays}" to "рӯзи фаъол", ago(m.user.lastActive) to "охирин фаъолият"),
            ).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                    row.forEach { (big, small) ->
                        Column(Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(Bg).padding(12.dp)) {
                            Text(big, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(small, fontSize = 12.sp, color = Muted)
                        }
                    }
                }
            }
            LinearProgressIndicator(progress = { s.percent / 100f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Gold, trackColor = Line)
        }
        Card {
            Text("Таърихи тестҳо", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            if (m.history.isEmpty()) Text("Ҳанӯз тест насупоридаед", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            m.history.forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(h.lesson, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${h.book} · ${day(h.createdAt)}", color = Muted, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("${h.percent}%", fontWeight = FontWeight.Bold, color = if (h.passed) RightC else WrongC)
                        Text("${h.correct}/${h.total} ${if (h.passed) "✓" else "✗"}", color = Muted, fontSize = 12.sp)
                    }
                }
                HorizontalDivider(color = Line)
            }
        }
        Card {
            Text("Тағйир додани профил", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Field("Ном", name, { name = it })
            Text("Аватар", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            AvatarPicker(ava) { ava = it }
            Spacer(Modifier.height(14.dp))
            BigButton("Нигоҳ доштан") {
                scope.launch {
                    try { Repo.updateProfile(name.trim(), ava); Repo.loadMe(); Repo.messages.tryEmit("Нигоҳ дошта шуд ✓") } catch (e: Exception) { Repo.messages.tryEmit(e.message ?: "") }
                }
            }
            Field("Пароли кӯҳна", oldPw, { oldPw = it }, password = true)
            Field("Пароли нав", newPw, { newPw = it }, password = true)
            Spacer(Modifier.height(14.dp))
            BigButton("Иваз кардани парол", secondary = true) {
                scope.launch {
                    try { Repo.changePassword(oldPw, newPw); oldPw = ""; newPw = ""; Repo.messages.tryEmit("Парол иваз шуд ✓") } catch (e: Exception) { Repo.messages.tryEmit(e.message ?: "") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(onClick = { scope.launch { Repo.logout() } }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Sand, contentColor = WrongC)) { Text("Баромадан", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        }
        Spacer(Modifier.height(16.dp))
    }
}
