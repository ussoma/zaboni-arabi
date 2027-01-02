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
import androidx.compose.material.icons.outlined.*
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
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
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

// ---------- colors: white background, dark green banner, green buttons, light green cards ----------
val Banner = Color(0xFF123D2B)
val Green = Color(0xFF246344)
val GreenDark = Banner
val CardC = Color(0xFFE5EFE8)
val SearchBg = Color(0xFFF0F5F1)
val Ink = Color(0xFF17452F)
val Muted = Color(0xFF668071)
val BannerText = Color(0xFFD6EBDD)
val Line = Color(0xFFDDE8DF)
val Bg = Color(0xFFFFFFFF)
val Gold = Green
val GoldLight = BannerText
val Mint = Color(0xFFFFFFFF)
val Sand = SearchBg
val RightC = Green
val WrongC = Color(0xFFB4483A)

fun fmt(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = s % 3600 / 60; val x = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, x) else "%d:%02d".format(m, x)
}
fun mb(b: Long) = "%.1f МБ".format(b / 1048576.0)
fun isArabic(s: String) = s.any { it in '؀'..'ۿ' }
/** Arabic text without Cyrillic/Latin letters */
/** In Dari the meanings are written with the same letters, so there only a text with vowel signs counts as Arabic. */
fun isPureArabic(s: String) = isArabic(s) && (!Fa.on || s.count { it in '\u064B'..'\u0652' } > 1) && s.none { it in 'A'..'z' || it in 'Ѐ'..'ӿ' }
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
    /** ✕ close: stops playback and removes the lesson from the player (the player bar disappears) */
    fun stop() { controller?.run { stop(); clearMediaItems() }; lessonId = null; playing = false }
    /** ⏹ Stop: playback stops and returns to the beginning; the player stays open */
    fun halt() { val c = controller ?: return; c.pause(); c.seekTo(0); position = 0 }
}

// ---------- activity ----------
class MainActivity : ComponentActivity() {
    private val ui = PlayerUi()
    private var future: ListenableFuture<MediaController>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Green, onPrimary = Color.White, background = Bg, surface = CardC, onSurface = Ink, secondary = Gold), typography = AppTypography) {
                // Dari is written from right to left
                CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides if (Fa.on) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) { Root(ui) }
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
    data object Books : Screen
    data class Book(val id: Int) : Screen
    data class Series(val name: String) : Screen
    data class Lesson(val id: Int) : Screen
    data object Tests : Screen
    data object Dict : Screen
    data object Mistakes : Screen
    data class Pdf(val id: Int) : Screen
    data class Verb(val id: Int) : Screen
    data class BabS(val n: Int) : Screen
    data object TestBooks : Screen
    data object AbwabS : Screen
    data object Drills : Screen
    data class Drill(val id: String) : Screen
    data object Rating : Screen
    data object Profile : Screen
}

@Composable
fun Root(ui: PlayerUi) {
    val token by Repo.token.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { Repo.messages.collect { snack.showSnackbar(Fa.tr(it)) } }
    Box(Modifier.fillMaxSize().background(Bg)) {
        if (token == null) {
            // same phone → same account: try to sign back in automatically before asking for a name
            var checking by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { ui.stop(); Repo.deviceLogin(); checking = false }
            if (checking) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
            else AuthScreen()
        } else MainScreens(ui)
        SnackbarHost(snack, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp))
    }
}

// ---------- shared pieces ----------
/** Dark green rounded banner at the top of every screen. */
@Composable
fun GreenHeader(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp).fillMaxWidth()
            .clip(RoundedCornerShape(24.dp)).background(Banner).padding(22.dp),
        content = content,
    )
}

@Composable
fun BannerTitle(title: String, subtitle: String? = null, extra: String? = null) {
    Text(title, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
    if (subtitle != null) Text(subtitle, color = BannerText, fontSize = 18.sp, fontWeight = FontWeight.Medium, lineHeight = 24.sp, modifier = Modifier.padding(top = 8.dp))
    if (extra != null) Text(extra, color = BannerText.copy(alpha = .85f), fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun Card(modifier: Modifier = Modifier, alpha: Float = 1f, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().alpha(alpha)
            .clip(RoundedCornerShape(18.dp)).background(CardC).padding(18.dp),
        content = content,
    )
}

/** The second download button of a lesson: the file goes into the phone itself (music player, file manager), not into the app. */
@Composable
fun SaveToPhone(item: LessonItem) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val saving by Repo.saving.collectAsStateWithLifecycle()
    val progress = saving[item.id]
    val saved by produceState(false, item.id, progress == null) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Repo.isSavedToPhone(item) } }
    // only Android 8–9 ask for a permission to write into the music folder
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) Repo.saveToPhone(item) else Repo.messages.tryEmit("Барои захира кардан дар телефон иҷозат лозим аст")
    }
    Spacer(Modifier.height(12.dp))
    if (progress != null) {
        Text("Ба телефон зеркашӣ… ${(progress * 100).toInt()}%", color = Green, fontSize = 14.sp)
        LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().padding(top = 6.dp).height(6.dp).clip(CircleShape), color = Green, trackColor = Line)
        return
    }
    // small and in the middle: the main button of the card stays «Зеркашӣ ва гӯш кардан»
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        OutlinedButton(
            onClick = {
                val perm = android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                if (android.os.Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(ctx, perm) != android.content.pm.PackageManager.PERMISSION_GRANTED) ask.launch(perm)
                else Repo.saveToPhone(item)
            },
            enabled = !saved, modifier = Modifier.height(36.dp), shape = CircleShape, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, if (saved) Line else Green),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Green, disabledContentColor = Green),
        ) { Text(if (saved) "Дар телефон захира шудааст ✓" else "⬇ Зеркашӣ ба худи телефон", fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    }
    Text("Файл дар плеери мусиқии телефон ва дар папкаи «Music» → «Забони Арабӣ» пайдо мешавад.", color = Muted, fontSize = 12.sp, lineHeight = 16.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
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

// ---------- start: only a name ----------
@Composable
fun AuthScreen() {
    var restore by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var ava by remember { mutableStateOf("a1") }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
        GreenHeader { LangChip(Modifier.align(Alignment.End)); BannerTitle("Забони Арабӣ", "Ба номи Аллоҳи бахшандаи меҳрубон.", "Ин барнома махсус барои омӯзиши забони арабӣ бо тарзи содда ва бисёр осон пешбинӣ шудааст ва ба ҳеҷ гурӯҳ ё ҳизбе алоқамандӣ надорад.\nБа саволҳое, ки ба забони арабӣ вобастагӣ надоранд, қатъан посух дода намешавад.\nОмӯзиш, фаҳмиш ва такмили дониши забони арабӣ.") }
        Card(Modifier.padding(top = 10.dp)) {
            if (!restore) {
                Text("Хуш омадед! 👋", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Номи худро нависед. Ҳамин ном дар рейтинг нишон дода мешавад.", color = Muted, fontSize = 13.sp)
                Field("Номи шумо", name, { if (it.length <= 30) name = it })
                Text("Аватар", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                AvatarPicker(ava) { ava = it }
            } else {
                Text("Барқарор кардани ҳисоб", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Рамзеро, ки дар профили худ дида будед, нависед. Масалан: 12-K7P9QX", color = Muted, fontSize = 13.sp)
                Field("Рамзи барқарорсозӣ", code, { code = it.uppercase().trim() })
            }
            if (error.isNotEmpty()) Text(error, color = WrongC, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(14.dp))
            BigButton(if (busy) "Интизор шавед…" else if (restore) "Барқарор кардан" else "Оғоз кардан", enabled = !busy) {
                busy = true; error = ""
                scope.launch {
                    try { if (restore) Repo.restore(code) else Repo.start(name.trim(), ava) } catch (e: Exception) { error = e.message ?: "Хато" }
                    busy = false
                }
            }
            TextButton(onClick = { restore = !restore; error = "" }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                Text(if (restore) "← Ба қафо" else "Ман аллакай ҳисоб дорам (рамзи барқарорсозӣ)", color = Green, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(30.dp))
    }
}

// ---------- main screens with bottom navigation ----------
@Composable
fun MainScreens(ui: PlayerUi) {
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val screen = stack.last()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { Repo.loadBooks() }; runCatching { Repo.loadMe() }; Repo.checkUpdate() }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) { Repo.checkUpdate(); runCatching { Repo.loadBooks() } }
    }
    LaunchedEffect(ui.playing) { while (ui.playing) { ui.controller?.let { ui.position = it.currentPosition }; delay(500) } }
    UpdateDialog()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val web = remember { WebPages(ctx) }
    DisposableEffect(web) { onDispose { web.destroy() } }
    val webVersion by Repo.webVersion.collectAsStateWithLifecycle()
    LaunchedEffect(webVersion) { if (webVersion > 0) web.reload() }

    fun go(s: Screen) { stack.clear(); stack.add(s) }
    fun push(s: Screen) { stack.add(s) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) else if (screen != Screen.Home) go(Screen.Home) }
    fun refresh() { scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() } } }
    fun openLesson(l: LessonItem) {
        when (l.state) {
            "locked" -> Repo.messages.tryEmit("Аввал тести дарси пешинаро супоред 🔒")
            "closed" -> Repo.messages.tryEmit("Ин дарс ҳозир баста аст")
            else -> push(Screen.Lesson(l.id))
        }
    }
    if (stack.size > 1 || screen != Screen.Home) BackHandler { back() }

    Column(Modifier.fillMaxSize().background(Bg)) {
        Box(Modifier.weight(1f)) {
            when (val s = screen) {
                Screen.Home -> HomeScreen(ui, onBook = { push(Screen.Book(it)) }, onOpen = ::openLesson, onTests = { go(Screen.Tests) }, onRating = { go(Screen.Rating) }, onSeries = { push(Screen.Series(it)) })
                is Screen.Series -> SeriesScreen(s.name, onBack = ::back, onBook = { push(Screen.Book(it)) })
                Screen.Books -> PdfListScreen { p -> openPdf(p) { push(Screen.Pdf(it.id)) } }
                is Screen.Pdf -> {
                    val p = Repo.adhocPdfs[s.id] ?: Repo.pdfs.value?.firstOrNull { it.id == s.id } ?: Repo.books.value?.books?.mapNotNull { it.pdf }?.firstOrNull { it.id == s.id }
                    if (p != null) PdfViewerScreen(p, onBack = ::back) else LaunchedEffect(Unit) { back() }
                }
                is Screen.Book -> BookScreen(s.id, ui, onBack = ::back, onOpen = ::openLesson, onPdf = { p -> openPdf(p) { push(Screen.Pdf(it.id)) } })
                is Screen.Lesson -> LessonScreen(s.id, ui, onBack = { back(); refresh() }, onOpen = { id -> stack[stack.lastIndex] = Screen.Lesson(id) },
                    onPdf = { p -> openPdf(p) { push(Screen.Pdf(it.id)) } })
                Screen.Tests -> TestsHome(onDrills = { push(Screen.Drills) }, onBooks = { push(Screen.TestBooks) }, onAbwab = { push(Screen.AbwabS) }, onMistakes = { push(Screen.Mistakes) })
                Screen.Dict -> WebScreen(web, "dict", onBack = ::back)
                Screen.Mistakes -> WebScreen(web, "mist", onBack = ::back)
                Screen.TestBooks -> TestsScreen(::openLesson, onBack = ::back)
                Screen.AbwabS -> AbwabScreen(onBack = ::back, onVerb = { push(Screen.Verb(it)) }, onBab = { push(Screen.BabS(it)) })
                Screen.Drills -> DrillsScreen(onBack = ::back, onOpen = { push(Screen.Drill(it)) })
                is Screen.Drill -> DrillScreen(s.id, onBack = ::back)
                is Screen.Verb -> VerbScreen(s.id, onBack = ::back)
                is Screen.BabS -> BabScreen(s.n, onBack = ::back, onVerb = { push(Screen.Verb(it)) })
                Screen.Rating -> RatingScreen()
                Screen.Profile -> ProfileScreen()
            }
        }
        if (ui.lessonId != null) PlayerBar(ui, onClose = { ui.stop(); if (screen is Screen.Lesson) { back(); refresh() } })
        BottomNav(stack.first(), screen) { go(it) }
    }
}

@Composable
fun BottomNav(root: Screen, screen: Screen, go: (Screen) -> Unit) {
    val tab = when {
        screen is Screen.Book || screen is Screen.Series || screen is Screen.Lesson || screen is Screen.Pdf || screen is Screen.Verb || screen is Screen.BabS ||
            screen is Screen.TestBooks || screen is Screen.AbwabS || screen is Screen.Drills || screen is Screen.Drill || screen is Screen.Mistakes -> root
        else -> screen
    }
    Column(Modifier.fillMaxWidth().background(Bg).navigationBarsPadding()) {
        HorizontalDivider(color = Line)
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            listOf(
                Triple(Screen.Home, Icons.Outlined.Home, "Асосӣ"),
                Triple(Screen.Dict, Icons.Rounded.Search, "Вожаҷӯ"),
                Triple(Screen.Books, Icons.Outlined.Book, "Китобҳо"),
                Triple(Screen.Tests, Icons.Outlined.Quiz, "Тестҳо"),
                Triple(Screen.Rating, Icons.Outlined.EmojiEvents, "Рейтинг"),
                Triple(Screen.Profile, Icons.Outlined.Person, "Профил"),
            ).forEach { (s, icon, label) ->
                val on = s == tab
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { go(s) }.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) CardC else Color.Transparent).padding(horizontal = 14.dp, vertical = 3.dp)) {
                        Icon(icon, null, tint = Green, modifier = Modifier.size(24.dp))
                    }
                    Text(label, fontSize = 11.sp, softWrap = false, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = Green, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun SearchField(query: String, placeholder: String = "Ҷустуҷӯи дарсҳо…", onChange: (String) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(SearchBg).padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Search, null, tint = Muted)
        TextField(
            value = query, onValueChange = onChange, singleLine = true, modifier = Modifier.weight(1f),
            placeholder = { Text(placeholder, color = Muted, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            textStyle = TjText.copy(fontSize = 17.sp, color = Ink),
            colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Green),
        )
        if (query.isNotEmpty()) IconButton(onClick = { onChange("") }) { Icon(Icons.Rounded.Close, "Тоза кардан", tint = Muted) }
    }
}

// Китобҳое, ки чанд қисм доранд (масалан «Байна Ядайк 1А», «Байна Ядайк 1В»), дар саҳифаи асосӣ як корт мешаванд
val SERIES = listOf("Байна ядайк", "Ад-Дурус-ун-наҳвия", "Мадина", "Мабдаъ-ул-қироат", "بین یدیک", "دروس نحویه", "مدینه", "مبدأ القراءة")
fun seriesOf(title: String): String? = SERIES.firstOrNull { title.startsWith(it) }
fun partName(title: String, series: String): String = "Китоби " + title.removePrefix(series).trim()

@Composable
fun BookTile(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(CardC).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 16.dp)) {
        Icon(Icons.Outlined.MenuBook, null, tint = Green, modifier = Modifier.size(30.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, color = Ink, fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Muted, fontSize = 13.sp)
    }
}

@Composable
fun BookGrid(books: List<Book>, onBook: (Int) -> Unit, onSeries: (String) -> Unit = {}) {
    // ҳар унсур: ё як китоб, ё як силсила (номи силсила ва қисмҳояш)
    val tiles = mutableListOf<Pair<String?, List<Book>>>()
    books.forEach { b ->
        val sr = seriesOf(b.title)
        if (sr == null) tiles.add(null to listOf(b))
        else { val i = tiles.indexOfFirst { it.first == sr }; if (i < 0) tiles.add(sr to listOf(b)) else tiles[i] = sr to (tiles[i].second + b) }
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { (sr, list) ->
                    if (sr == null) {
                        val b = list[0]
                        BookTile(b.title, if (b.lessons.isEmpty()) "Ба зудӣ" else "${b.lessons.count { it.passed }} / ${b.lessons.size} дарс", Modifier.weight(1f)) { onBook(b.id) }
                    } else {
                        val all = list.flatMap { it.lessons }
                        BookTile(sr, "${list.size} китоб · ${all.count { it.passed }} / ${all.size} дарс", Modifier.weight(1f)) { onSeries(sr) }
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun SeriesScreen(name: String, onBack: () -> Unit, onBook: (Int) -> Unit) {
    val b = NeedBooks() ?: return
    val parts = b.books.filter { seriesOf(it.title) == name }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        GreenHeader {
            BackChip(onBack)
            Spacer(Modifier.height(14.dp))
            BannerTitle(name, "Китобро интихоб кунед")
        }
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            parts.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { p ->
                        Column(Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(CardC).clickable { onBook(p.id) }.padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Outlined.MenuBook, null, tint = Green, modifier = Modifier.size(if (Fa.on) 18.dp else 22.dp))
                            Spacer(Modifier.height(if (Fa.on) 0.dp else 4.dp))
                            Text(p.title.removePrefix(name).trim(), color = Ink, fontSize = if (Fa.on) 17.sp else 20.sp, lineHeight = if (Fa.on) 26.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text(if (p.lessons.isEmpty()) "Ба зудӣ" else "${p.lessons.size} дарс", color = Muted, fontSize = 11.sp, lineHeight = if (Fa.on) 18.sp else TextUnit.Unspecified, maxLines = 1)
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
fun NeedBooks(): Books? {
    val books by Repo.books.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    if (books == null) {
        Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Green)
            Spacer(Modifier.height(16.dp))
            Text("Барои бори аввал интернет лозим аст", color = Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(16.dp))
            BigButton("Аз нав кӯшиш кардан") { scope.launch { runCatching { Repo.loadBooks(); Repo.loadMe() }.onFailure { Repo.messages.tryEmit(it.message ?: "") } } }
        }
    }
    return books
}

// ---------- home ----------
@Composable
fun HomeScreen(ui: PlayerUi, onBook: (Int) -> Unit, onOpen: (LessonItem) -> Unit, onTests: () -> Unit, onRating: () -> Unit, onSeries: (String) -> Unit = {}) {
    val b = NeedBooks() ?: return
    val downloads by Repo.downloads.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        GreenHeader {
            Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { LangChip(); RefreshButton() }
            BannerTitle(b.appTitle, "Ба номи Аллоҳи бахшандаи меҳрубон.", "Ин барнома махсус барои омӯзиши забони арабӣ бо тарзи содда ва бисёр осон пешбинӣ шудааст ва ба ҳеҷ гурӯҳ ё ҳизбе алоқамандӣ надорад.\nБа саволҳое, ки ба забони арабӣ вобастагӣ надоранд, қатъан посух дода намешавад.\nОмӯзиш, фаҳмиш ва такмили дониши забони арабӣ.")
        }
        UpdateCard()
        SearchField(query) { query = it }
        val q = query.trim().lowercase()
        if (q.isNotEmpty()) {
            val found = b.books.flatMap { bk -> bk.lessons.mapIndexed { i, l -> Triple(bk, i + 1, l) } }
                .filter { (bk, _, l) -> l.title.lowercase().contains(q) || l.description.lowercase().contains(q) || bk.title.lowercase().contains(q) }
            if (found.isEmpty()) Text("Ҳеҷ чиз ёфт нашуд", color = Muted, modifier = Modifier.padding(24.dp))
            found.forEach { (bk, n, l) -> LessonRow(l, n, Repo.isDownloaded(l), downloads[l.id], ui.lessonId == l.id && ui.playing, bk.title) { onOpen(l) } }
        } else {
            Spacer(Modifier.height(10.dp))
            BookGrid(b.books, onBook, onSeries)
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton("Тестҳо", modifier = Modifier.weight(1f), onClick = onTests)
                BigButton("Рейтинг", modifier = Modifier.weight(1f), onClick = onRating)
            }
        }
    }
}

/** Tajik ↔ Dari, as on the site: the button names the other language. */
@Composable
fun LangChip(modifier: Modifier = Modifier) {
    androidx.compose.material3.Text(if (Fa.on) "Тоҷикӣ" else "دری", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .12f)).border(1.dp, Color.White.copy(alpha = .35f), RoundedCornerShape(50))
            .clickable { Repo.setLang(!Fa.on) }.padding(horizontal = 14.dp, vertical = 7.dp))
}

/** Refresh: loads the newest lessons, books and tests from the server and checks for a new app version. */
@Composable
fun RefreshButton(modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Box(modifier.size(40.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f)).clickable(enabled = !busy) {
        busy = true
        scope.launch { try { Repo.refreshAll() } finally { busy = false } }
    }, contentAlignment = Alignment.Center) {
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
        else Icon(Icons.Rounded.Refresh, "Навсозӣ", tint = Color.White)
    }
}

/** Asks once per app start (on any screen) to install a newer version found on the server. */
@Composable
fun UpdateDialog() {
    val update by Repo.update.collectAsStateWithLifecycle()
    val asked by Repo.updateAsked.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val u = update ?: return
    if (asked) return
    AlertDialog(
        onDismissRequest = { Repo.updateAsked.value = true },
        title = { Text("Версияи нав: $u", fontWeight = FontWeight.Bold) },
        text = { Text("Шумо версияи ${BuildConfig.VERSION_NAME}-ро истифода мебаред. «Навсозӣ»-ро пахш кунед: версияи нав дар браузер зеркашӣ мешавад. Баъд файлро кушоед ва «Насб»-ро пахш кунед. Ҳисоб, пешрафт ва дарсҳои зеркашидаатон нигоҳ дошта мешаванд.") },
        confirmButton = { TextButton(onClick = { Repo.updateAsked.value = true; Repo.installUpdate(ctx) }) { Text("Навсозӣ", color = Green, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { Repo.updateAsked.value = true }) { Text("Баъдтар", color = Muted) } },
        containerColor = Color.White,
    )
}

/** Version of the installed app and of the newest one on the server. */
@Composable
fun VersionCard() {
    val latest by Repo.latestVersion.collectAsStateWithLifecycle()
    val update by Repo.update.collectAsStateWithLifecycle()
    Card {
        Text("ℹ️ Версияи барнома", fontWeight = FontWeight.Bold, fontSize = 17.sp)
        Text("Дар ин телефон: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", color = Ink, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        Text("Охирин дар сервер: " + (latest ?: "…"), color = Ink, fontSize = 15.sp)
        Text(if (update != null) "Версияи нав ҳаст — тугмаи «Навсозӣ»-ро дар саҳифаи асосӣ ё дар поён пахш кунед." else if (latest != null) "Шумо версияи охиринро доред ✓" else "",
            color = if (update != null) Gold else Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
    }
    UpdateCard()
}

/** Shows when a newer app version is on the server; the new APK installs over this one. */
@Composable
fun UpdateCard() {
    val update by Repo.update.collectAsStateWithLifecycle()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    if (update == null) return
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardC).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.SystemUpdate, null, tint = Green)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Версияи нав ҳаст", color = Ink, fontWeight = FontWeight.Bold)
            Text("«Навсозӣ»-ро пахш кунед: версияи нав зеркашӣ мешавад ва болои ҳамин барнома насб мегардад. Ҳисоб ва пешрафтатон нигоҳ дошта мешаванд.", color = Muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        Button(onClick = { Repo.installUpdate(ctx) },
            shape = RoundedCornerShape(12.dp), colors = ButtonDefaults.buttonColors(containerColor = Green)) {
            Text("Навсозӣ", fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun BooksScreen(onBook: (Int) -> Unit) {
    val b = NeedBooks() ?: return
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        GreenHeader { BannerTitle("Китобҳо", "Китобро интихоб кунед") }
        Spacer(Modifier.height(10.dp))
        BookGrid(b.books, onBook)
    }
}

@Composable
fun BookScreen(id: Int, ui: PlayerUi, onBack: () -> Unit, onOpen: (LessonItem) -> Unit, onPdf: (PdfBook) -> Unit) {
    val b = NeedBooks() ?: return
    val downloads by Repo.downloads.collectAsStateWithLifecycle()
    val filesVersion by Repo.filesVersion.collectAsStateWithLifecycle()
    val book = b.books.firstOrNull { it.id == id } ?: return
    key(filesVersion) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            item {
                GreenHeader {
                    BackChip(onBack)
                    Spacer(Modifier.height(14.dp))
                    BannerTitle(book.title, "${book.lessons.count { it.passed }} аз ${book.lessons.size} дарс тамом шуд")
                }
                book.pdf?.let { PdfButton(it, onPdf) }
                Spacer(Modifier.height(6.dp))
            }
            if (book.lessons.isEmpty()) item { Card { Text("Дар ин китоб дарсҳо ба зудӣ илова мешаванд.", color = Muted) } }
            items(book.lessons, key = { it.id }) { l ->
                LessonRow(l, book.lessons.indexOf(l) + 1, Repo.isDownloaded(l), downloads[l.id], ui.lessonId == l.id && ui.playing) { onOpen(l) }
            }
        }
    }
}

@Composable
fun BackChip(onBack: () -> Unit) {
    Text("← Ба қафо", color = Color.White, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = .14f)).clickable(onClick = onBack).padding(horizontal = 12.dp, vertical = 8.dp))
}

@Composable
fun TestsScreen(onOpen: (LessonItem) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val b = NeedBooks() ?: return
    val me by Repo.me.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        GreenHeader {
            BackChip(onBack)
            Spacer(Modifier.height(10.dp))
            BannerTitle("Саволу ҷавоб аз 4 китоб", "Тестро супоред — дарси навбатӣ кушода мешавад. Гӯш кардан ихтиёрӣ аст.")
            me?.stats?.let { Text("Миёнаи натиҷа: ${it.avgScore}% · супорида: ${it.completed}", color = BannerText, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp)) }
        }
        b.books.filter { bk -> bk.lessons.any { it.questions > 0 } }.forEach { bk ->
            Text(bk.title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 4.dp))
            bk.lessons.filter { it.questions > 0 }.forEach { l ->
                val ready = l.open // listening is optional: the test is always available
                val status = when {
                    l.passed -> "✓ ${l.best}%"
                    !l.open -> "🔒"
                    else -> if (l.attempts > 0) "${l.best}%" else "Омода"
                }
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
                        .clickable { onOpen(l) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Quiz, null, tint = Green)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(l.title, color = Ink, fontSize = TjSize, lineHeight = TjLine, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${l.questions} савол · барои гузаштан ${l.passPercent}%" + if (l.attempts > 0) " · кӯшишҳо: ${l.attempts}" else "", color = Muted, fontSize = 13.sp)
                    }
                    Text(status, color = if (ready || l.passed) Color.White else Green, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ready || l.passed) Green else Bg).padding(horizontal = 12.dp, vertical = 6.dp))
                }
            }
        }
        if (b.books.none { bk -> bk.lessons.any { it.questions > 0 } }) Card { Text("Ҳоло тест нест", color = Muted) }
    }
}

@Composable
fun LessonRow(l: LessonItem, number: Int, downloaded: Boolean, progress: Float?, playing: Boolean, bookTitle: String? = null, onClick: () -> Unit) {
    val open = l.open
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(CardC).alpha(if (open) 1f else .6f).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (l.passed) Green else Color.White), contentAlignment = Alignment.Center) {
            when {
                !open -> Icon(Icons.Rounded.Lock, null, tint = Muted, modifier = Modifier.size(20.dp))
                playing -> Icon(Icons.Rounded.GraphicEq, null, tint = if (l.passed) Color.White else Green)
                l.passed -> Icon(Icons.Rounded.Check, null, tint = Color.White)
                else -> Text("$number", color = Green, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(l.title, fontWeight = FontWeight.SemiBold, fontSize = TjSize, lineHeight = TjLine, color = Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            val info = when {
                l.state == "closed" -> "Ҳозир баста аст"
                !open -> "Аввал тести дарси ${number - 1}-ро супоред"
                progress != null -> "Зеркашӣ… ${(progress * 100).toInt()}%"
                l.passed -> "Тамом шуд ✓ · тест ${l.best}%"
                l.kind == "video" -> "🎬 Видеодарс"
                l.kind == "pdf" -> "📄 Дарси PDF"
                l.kind == "text" -> "📝 Дарси матнӣ"
                l.listened > 0 -> "Гӯш кардед ${l.listened}%" + if (downloaded) " · дар телефон ✓" else ""
                else -> "${(l.duration + 30) / 60} дақ" + if (downloaded) " · дар телефон ✓" else if (l.audioSize > 0) " · ${mb(l.audioSize)}" else ""
            }
            Text((bookTitle?.let { "$it · " } ?: "") + info, fontSize = 13.sp, color = Muted)
            if (open) {
                Spacer(Modifier.height(7.dp))
                LinearProgressIndicator(progress = { progress ?: if (l.passed) 1f else (l.listened / 100f).coerceIn(0f, 1f) },
                    Modifier.fillMaxWidth().height(4.dp).clip(CircleShape), color = Green, trackColor = Line)
            }
        }
        if (open && l.questions > 0) {
            Spacer(Modifier.width(8.dp))
            Text(if (l.passed) "✓ ${l.best}%" else "Тест", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (l.passed) Color.White else Green,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (l.passed) Green else Color.White).padding(horizontal = 12.dp, vertical = 7.dp))
        }
    }
}

// ---------- lesson: listen → material → test ----------
@Composable
fun LessonScreen(id: Int, ui: PlayerUi, onBack: () -> Unit, onOpen: (Int) -> Unit, onPdf: (PdfBook) -> Unit) {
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
            BackChip(onBack)
            Spacer(Modifier.height(14.dp))
            Text(detail?.title ?: item?.title ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text(listOfNotNull(detail?.book, detail?.let { if (it.kind == "audio") fmt(it.duration * 1000L) else mapOf("video" to "Видеодарс", "pdf" to "Дарси PDF", "text" to "Дарси матнӣ")[it.kind] }).joinToString(" · "), color = BannerText, fontSize = 14.sp)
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
        books?.books?.firstOrNull { bk -> bk.lessons.any { it.id == id } }?.pdf?.let { PdfButton(it, onPdf) }

        // 1. listen (video / PDF / text lessons have their own first step)
        if (d.kind != "audio") LessonMediaStep(d, onPdf)
        else key(filesVersion) {
            Card {
                val heard = listenedPct >= d.listenNeeded
                StepHead(1, "Гӯш кардани дарс (ихтиёрӣ)", heard)
                Text((if (heard) "Аудио гӯш карда шуд ✓" else if (listenedPct > 0) "Гӯш карда шуд: $listenedPct%" else "Метавонед гӯш кунед ё рост ба тест гузаред.") +
                    " Дарси навбатӣ танҳо баъди супоридани тест кушода мешавад.",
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
                            listenedPct >= d.listenNeeded -> "▶ Аз нав гӯш кардан"
                            else -> "▶ Гӯш кардан"
                        }) { if (mine) ui.toggle() else ui.play(item, d.pos) }
                        Text("Нест кардани файл аз телефон", color = Muted, fontSize = 13.sp,
                            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).clickable { if (ui.lessonId == id) ui.stop(); Repo.deleteFile(item) })
                    }
                }
                if (item?.audio != null) SaveToPhone(item)
            }
        }

        // 2. material
        Card {
            StepHead(2, "Маводи таълимӣ", d.materialRead)
            when {
                !d.hasMaterial -> Text("Ин дарс маводи иловагӣ надорад", color = Muted, fontSize = 13.sp)
                else -> {
                    Text(if (d.materialRead) "Хонда шуд ✓" else "Маводро бодиққат хонед", color = Muted, fontSize = 13.sp)
                    SelectionContainer {
                        // every line goes in the direction of its own language, as on the site
                        val dir = LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content)
                        val (info, body) = remember(d.material) { materialParts(d.material, d.book) }
                        Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFFCF5))
                            .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(14.dp)) {
                            if (info.isNotEmpty()) {
                                Text(info, fontSize = 15.sp, lineHeight = 25.sp, color = Color(0xFF555555), style = dir,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Color(0xFFEEF5F1)).padding(horizontal = 12.dp, vertical = 10.dp))
                                Spacer(Modifier.height(18.dp))
                            }
                            Text(body, fontSize = TjSize, lineHeight = 31.sp, color = if (info.isEmpty()) Ink else Color(0xFF111111), // «Байна ядайк»: black, only the names are coloured
                                style = dir, modifier = Modifier.fillMaxWidth())
                        }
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

        if (d.task.isNotBlank()) Card {
            Text("✍️ Супориши амалӣ", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            SelectionContainer { Text(d.task, fontSize = TjSize, lineHeight = TjLine, color = Ink, modifier = Modifier.padding(top = 8.dp)) }
        }
        if (d.files.isNotEmpty()) LessonFilesCard(d.id, d.files, onPdf)

        // 3. test
        val testReady = true // listening and reading are optional
        Card(alpha = if (testReady) 1f else .5f) {
            StepHead(3, "Тест", d.passed)
            when {
                d.questionCount == 0 -> Text("Ин дарс тест надорад", color = Muted, fontSize = 13.sp)
                !testReady -> Text("Баъди гӯш кардан ва хондани мавод кушода мешавад 🔒", color = Muted, fontSize = 13.sp)
                else -> {
                    Text(
                        (if (d.passed) "Супорида шуд ✓ · натиҷаи беҳтарин ${d.best}%" else if (d.attempts > 0) "Натиҷаи беҳтарин ${d.best}% · барои гузаштан ${d.passPercent}% лозим"
                        else "${d.questionCount} савол · барои гузаштан ${d.passPercent}% лозим") + (if (d.attempts > 0) " · кӯшишҳо: ${d.attempts}" else "") +
                            (if (d.maxAttempts > 0 && !d.passed) (if (d.attemptsLeft == 0) " · кӯшишҳо тамом шуданд. Ба омӯзгор муроҷиат кунед." else " · боқӣ: ${d.attemptsLeft} аз ${d.maxAttempts}") else ""),
                        color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(14.dp))
                    if (d.passed || d.attemptsLeft != 0) BigButton(if (d.passed) "Боз супоридан" else if (d.attempts > 0) "Аз нав супоридан" else "Тестро оғоз кунед") {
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
                }, color = Muted, fontSize = TjSize, lineHeight = TjLine, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                    r.results.forEachIndexed { i, ok ->
                        Text("${i + 1}: ${if (ok) "✓" else "✗"}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (ok) RightC else WrongC,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (ok) Color(0xFFE3F4EA) else Color(0xFFFBE9E5)).padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
                if (r.review.isNotEmpty()) {
                    Text("Хатоҳои шумо ва ҷавобҳои дуруст", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Ink, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
                    r.review.forEach { w -> MistakeCard(w) }
                }
                r.explanations.forEachIndexed { i, e ->
                    if (e.isNotBlank()) Text("${i + 1}. $e", fontSize = TjSize, lineHeight = TjLine, color = Ink,
                        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CardC).padding(10.dp))
                }
                if (!r.passed && r.attemptsLeft != null) Text("Кӯшишҳои боқимонда: ${r.attemptsLeft}", color = Muted, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp), textAlign = TextAlign.Center)
                Spacer(Modifier.height(26.dp))
                when {
                    r.passed && r.nextId != null -> BigButton("Ба дарси навбатӣ") { onNext(r.nextId) }
                    !r.passed && r.attemptsLeft != 0 -> BigButton("Аз нав супоридан") { index = 0; picked = null; answers.clear(); result = null }
                }
                TextButton(onClick = onClose, modifier = Modifier.fillMaxWidth()) { Text("Пӯшидан", color = Muted) }
                return@Column
            }
            if (n == 0) { Text("Саволҳо бор нашуданд. Интернетро санҷед.", color = Muted); return@Column }
            val q = qs[index]
            LinearProgressIndicator(progress = { index.toFloat() / n }, Modifier.fillMaxWidth().padding(vertical = 10.dp).height(5.dp).clip(CircleShape), color = Green, trackColor = Line)
            Spacer(Modifier.height(10.dp))
            Text(q.text, fontSize = if (isPureArabic(q.text) && q.text.length < 12) 34.sp else 20.sp, fontWeight = FontWeight.Bold, lineHeight = if (isPureArabic(q.text)) 44.sp else 30.sp,
                style = if (isPureArabic(q.text)) ArRtl else TjText)
            Spacer(Modifier.height(18.dp))
            q.options.forEachIndexed { k, opt ->
                val sel = picked == k
                Box(
                    Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) CardC else Color.White)
                        .border(1.5.dp, if (sel) Green else Line, RoundedCornerShape(14.dp)).clickable { picked = k }
                        .padding(horizontal = 16.dp, vertical = if (isArabic(opt)) 8.dp else 15.dp),
                    contentAlignment = if (if (Fa.on) isPureArabic(opt) else isArabic(opt)) Alignment.Center else Alignment.CenterStart,
                ) { Text(opt, fontSize = if (isPureArabic(opt)) 28.sp else TjSize, lineHeight = if (isPureArabic(opt)) 44.sp else TjLine, color = Ink, style = if (isPureArabic(opt)) ArRtl else TjText) }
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

@Composable
fun MistakeCard(w: QuizMistake) {
    val dir = TjText
    @Composable
    fun Answer(label: String, value: String, fg: Color, bg: Color) {
        Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(bg).padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = fg)
            val v = value.ifBlank { "—" }
            Text(v, fontSize = if (isPureArabic(v)) 24.sp else TjSize, lineHeight = if (isPureArabic(v)) 40.sp else TjLine, color = fg, style = if (isPureArabic(v)) ArRtl else dir,
                modifier = Modifier.fillMaxWidth())
        }
    }
    Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White)
        .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(12.dp)) {
        Text("${w.n}. ${w.text}", fontSize = TjSize, lineHeight = TjLine, color = Ink, style = dir)
        Answer("✗ Ҷавоби шумо", w.picked, WrongC, Color(0xFFFBE9E5))
        Answer("✓ Ҷавоби дуруст", w.correct, RightC, Color(0xFFE3F4EA))
        if (w.explanation.isNotBlank()) Text(w.explanation, fontSize = TjSize, lineHeight = TjLine, color = Muted, style = dir, modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------- player bar ----------
@Composable
fun PlayerBar(ui: PlayerUi, onClose: () -> Unit) {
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
            Spacer(Modifier.width(10.dp))
            // ✕ — closes the player completely (different from ⏹ Stop below)
            Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0xFFF3E7E4)).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, "Плеерро пӯшидан", tint = Color(0xFFC2452D), modifier = Modifier.size(20.dp))
            }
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
            IconButton(onClick = { ui.halt() }) { Icon(Icons.Rounded.Stop, "Қатъ кардан (аз аввал)", Modifier.size(32.dp)) }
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
                BannerTitle("Рейтинг", extra = "Барои ҳар дарси тамомшуда 100 хол + натиҷаи тест, барои ҳар рӯзи омӯзиш 10 хол")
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
            items(b.top, key = { "r" + it.rank }) { LeaderRowView(it) }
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
            .border(2.dp, if (r.me) Green else Color.Transparent, RoundedCornerShape(16.dp)).padding(12.dp),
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
    val code by Repo.recovery.collectAsStateWithLifecycle()
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GreenHeader {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = .15f)), contentAlignment = Alignment.Center) {
                    Text(avatar(m?.user?.avatar), fontSize = 36.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(m?.user?.name ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    m?.stats?.rank?.let { Text("$it-ум дар рейтинг", color = BannerText, fontSize = 14.sp) }
                }
            }
        }
        if (m == null) { Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }; return@Column }
        val s = m.stats
        Card {
            listOf(
                listOf("${s.points}" to "хол", (if (s.rank != null) "${s.rank}" else "—") to "ҷой дар рейтинг"),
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
        }
        Card {
            Text("🔑 Рамзи барқарорсозӣ", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("Агар барномаро нест кунед ё телефонро иваз кунед, бо ин рамз пешрафти худро бармегардонед. Онро нависед ё скриншот гиред ва ба касе надиҳед.",
                color = Muted, fontSize = 13.sp)
            Text(code ?: "—", fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, color = Green,
                modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp), textAlign = TextAlign.Center)
            BigButton("Нусха бардоштан", secondary = true, enabled = code != null) {
                code?.let { clipboard.setText(androidx.compose.ui.text.AnnotatedString(it)); Repo.messages.tryEmit("Нусха бардошта шуд ✓") }
            }
        }
        VersionCard()
        Spacer(Modifier.height(16.dp))
    }
}
