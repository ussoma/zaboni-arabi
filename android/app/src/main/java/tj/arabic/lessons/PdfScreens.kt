package tj.arabic.lessons

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** «Китобҳо» tab: the PDF books. */
@Composable
fun PdfListScreen(onOpen: (PdfBook) -> Unit) {
    val list by Repo.pdfs.collectAsStateWithLifecycle()
    val downloads by Repo.pdfDownloads.collectAsStateWithLifecycle()
    val filesVersion by Repo.filesVersion.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { try { Repo.loadPdfs(); error = null } catch (e: Exception) { if (Repo.pdfs.value == null) error = e.message } }
    key(filesVersion) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            GreenHeader { BannerTitle("Китобҳо", "Китобҳои PDF барои хондан", "Китобро як бор зеркашӣ кунед ва баъд бе интернет хонед.") }
            val l = list
            when {
                l == null && error != null -> Card { Text(error ?: "", color = Muted) }
                l == null -> Box(Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Green) }
                l.isEmpty() -> Card { Text("Китобҳои PDF ба зудӣ илова мешаванд.", color = Muted) }
                else -> l.forEach { p -> PdfRow(p, downloads[p.id]) { onOpen(p) } }
            }
        }
    }
}

@Composable
fun PdfRow(p: PdfBook, progress: Float?, onClick: () -> Unit) {
    val saved = Repo.isPdfDownloaded(p)
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(CardC)
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color.White), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.PictureAsPdf, null, tint = Green)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, color = Ink, fontWeight = FontWeight.SemiBold, fontSize = TjSize, lineHeight = TjLine, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                (if (p.book.isNotEmpty()) p.book + " · " else "") + when {
                    progress != null -> "Зеркашӣ… ${(progress * 100).toInt()}%"
                    saved -> "дар телефон ✓"
                    else -> mb(p.size)
                }, color = if (progress != null) Green else Muted, fontSize = 13.sp,
            )
            if (progress != null) LinearProgressIndicator(progress = { progress }, Modifier.padding(top = 6.dp).fillMaxWidth().height(4.dp).clip(CircleShape), color = Green, trackColor = Line)
        }
        Spacer(Modifier.width(8.dp))
        Text(if (saved) "Хондан" else "Зеркашӣ", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Green).padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

/** Button shown on a book's and a lesson's page. */
@Composable
fun PdfButton(p: PdfBook, onOpen: (PdfBook) -> Unit) {
    val downloads by Repo.pdfDownloads.collectAsStateWithLifecycle()
    val d = downloads[p.id]
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(CardC)
            .clickable { onOpen(p) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.PictureAsPdf, null, tint = Green)
        Spacer(Modifier.width(8.dp))
        Text(if (d != null) "Зеркашӣ… ${(d * 100).toInt()}%" else "📖 Китобро кушодан", color = Green, fontWeight = FontWeight.Bold)
    }
}

/** Opens a PDF after downloading it once. */
fun openPdf(p: PdfBook, show: (PdfBook) -> Unit) {
    if (Repo.isPdfDownloaded(p)) show(p) else {
        Repo.messages.tryEmit("Китоб як бор зеркашӣ мешавад ва баъд бе интернет кушода мешавад")
        Repo.downloadPdf(p) { show(p) }
    }
}

/** Simple in-app reader: pages one under another, with zoom buttons. Audio keeps playing below. */
@Composable
fun PdfViewerScreen(p: PdfBook, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val file = Repo.pdfFile(p)
    val renderer = remember(file.path) {
        runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
    }
    DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
    val lock = remember { Mutex() }
    var zoom by remember { mutableFloatStateOf(1f) }
    val screenW = LocalConfiguration.current.screenWidthDp.dp
    val density = LocalDensity.current

    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(
            Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Banner)
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackChip(onBack)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${renderer?.pageCount ?: 0} саҳифа", color = BannerText, fontSize = 12.sp)
            }
            IconButton(onClick = { zoom = (zoom - 0.5f).coerceAtLeast(1f) }) { Icon(Icons.Rounded.Remove, "Хурд кардан", tint = Color.White) }
            Text("${(zoom * 100).toInt()}%", color = Color.White, fontSize = 12.sp)
            IconButton(onClick = { zoom = (zoom + 0.5f).coerceAtMost(3f) }) { Icon(Icons.Rounded.Add, "Калон кардан", tint = Color.White) }
        }
        if (renderer == null) {
            Text("Китоб кушода нашуд. Онро аз нав зеркашӣ кунед.", color = Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(30.dp))
            return@Column
        }
        val pageW = screenW * zoom
        val px = with(density) { pageW.roundToPx() }.coerceAtMost(2400)
        Box(Modifier.weight(1f).fillMaxWidth().horizontalScroll(rememberScrollState())) {
            LazyColumn(Modifier.width(pageW), contentPadding = PaddingValues(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items((0 until renderer.pageCount).toList()) { i -> PdfPage(renderer, lock, i, px, pageW) }
            }
        }
    }
}

@Composable
fun PdfPage(renderer: PdfRenderer, lock: Mutex, index: Int, px: Int, width: androidx.compose.ui.unit.Dp) {
    var bmp by remember(index, px) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(index, px) {
        bmp = withContext(Dispatchers.IO) {
            lock.withLock {
                runCatching {
                    val page = renderer.openPage(index)
                    try {
                        val h = (px.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                        Bitmap.createBitmap(px, h, Bitmap.Config.ARGB_8888).also {
                            it.eraseColor(android.graphics.Color.WHITE)
                            page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    } finally { page.close() }
                }.getOrNull()
            }
        }
    }
    val b = bmp
    if (b == null) Box(Modifier.width(width).aspectRatio(0.7f).background(Color.White), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(24.dp), color = Green, strokeWidth = 2.dp)
    } else Image(b.asImageBitmap(), "Саҳифаи ${index + 1}", Modifier.width(width).aspectRatio(b.width.toFloat() / b.height), contentScale = ContentScale.FillWidth)
}
