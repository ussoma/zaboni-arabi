package tj.arabic.lessons

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun openExternal(ctx: android.content.Context, path: String, type: String?) {
    val uri = Uri.parse(Repo.withToken(path))
    val i = Intent(Intent.ACTION_VIEW).apply { if (type.isNullOrEmpty()) data = uri else setDataAndType(uri, type); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
    try { ctx.startActivity(i) } catch (e: Exception) {
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e2: Exception) { Repo.messages.tryEmit("Барномае барои кушодани ин файл ёфт нашуд") }
    }
}

@Composable
private fun FileRow(icon: String, title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 24.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontWeight = FontWeight.SemiBold)
            if (sub.isNotEmpty()) Text(sub, color = Muted, fontSize = 12.sp)
        }
    }
}

/** First step of a video, PDF or text lesson. */
@Composable
fun LessonMediaStep(d: LessonDetail, onPdf: (PdfBook) -> Unit) {
    val ctx = LocalContext.current
    Card {
        StepHead(1, when (d.kind) { "video" -> "Тамошои видео"; "pdf" -> "Хондани дарс (PDF)"; else -> "Дарс" }, true)
        val m = d.media
        when {
            d.kind == "text" -> Text("Матни дарс дар қадами 2 аст", color = Muted, fontSize = 13.sp)
            m == null -> Text("Файл ҳоло нест", color = Muted, fontSize = 13.sp)
            d.kind == "video" -> FileRow("▶️", "Тамошо кардани видео", mb(d.mediaSize)) { openExternal(ctx, m, d.mediaType.ifEmpty { "video/*" }) }
            else -> FileRow("📄", "Кушодани дарс", mb(d.mediaSize)) {
                onPdf(Repo.adhocPdf(PdfBook(-d.id * 1000, d.title, d.book, d.mediaSize, m)))
            }
        }
    }
}

@Composable
fun LessonFilesCard(lessonId: Int, files: List<LessonFile>, onPdf: (PdfBook) -> Unit) {
    val ctx = LocalContext.current
    Card {
        Text("📎 Маводи иловагӣ", color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        files.forEach { f ->
            val icon = when (f.kind) { "video" -> "🎬"; "doc" -> "📄"; "audio" -> "🎧"; else -> "📎" }
            FileRow(icon, f.title, mb(f.size)) {
                if (f.isPdf) onPdf(Repo.adhocPdf(PdfBook(-(lessonId * 1000 + f.id), f.title, "", f.size, f.url)))
                else openExternal(ctx, f.url, f.type.ifEmpty { null })
            }
        }
    }
}
