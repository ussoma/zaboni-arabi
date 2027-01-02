package tj.arabic.lessons

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * A lesson's audio as an ordinary file of the phone: Music/Забони Арабӣ/<китоб>/…
 * It is seen by the phone's music player and file manager and stays there even if the app is removed.
 */
object PhoneSave {
    const val FOLDER = "Забони Арабӣ"
    private val marks = Regex("[\\u0610-\\u061A\\u064B-\\u065F\\u0670\\u0640]")
    private val bad = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")

    /** «Мадина 1», «Дарси 1 · …» → «Мадина 1 - Дарси 01 · ….m4a» (names are limited to 255 bytes) */
    fun fileName(book: String, title: String, ext: String): String {
        val t = title.replace(Regex("^Дарси (\\d)(?!\\d)"), "Дарси 0$1")
        var s = clean(if (book.isBlank()) t else "$book - $t")
        while (s.toByteArray().size > 200) s = s.dropLast(1)
        return s.trim().trimEnd('.', '·', ',', ';', ' ') + "." + ext
    }
    fun clean(s: String) = s.replace(marks, "").replace(bad, " ").replace(Regex("\\s+"), " ").trim().trim('.')

    private fun mime(ext: String) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.takeIf { it.startsWith("audio/") } ?: if (ext == "mp3") "audio/mpeg" else "audio/mp4"

    /** Writes the sound into the phone's music folder; an unfinished file is never left behind. */
    fun save(ctx: Context, book: String, name: String, write: (OutputStream) -> Unit): Uri {
        val ext = name.substringAfterLast('.', "m4a")
        val sub = listOf(FOLDER, clean(book)).filter { it.isNotEmpty() }.joinToString("/")
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = ctx.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, mime(ext))
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$sub")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: throw IOException("insert")
            try {
                (cr.openOutputStream(uri) ?: throw IOException("open")).use(write)
                cr.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) { runCatching { cr.delete(uri, null, null) }; throw e }
            return uri
        }
        // Android 8–9: an ordinary file (the permission is asked on the lesson page)
        @Suppress("DEPRECATION")
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), sub)
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("mkdirs")
        val f = File(dir, name); val part = File(dir, ".$name.part")
        try {
            part.outputStream().use(write)
            if (f.exists()) f.delete()
            if (!part.renameTo(f)) throw IOException("rename")
        } catch (e: Exception) { part.delete(); throw e }
        MediaScannerConnection.scanFile(ctx, arrayOf(f.path), null, null)
        return Uri.fromFile(f)
    }

    /** is the file saved earlier still on the phone? (the user may have deleted it in the music player) */
    fun exists(ctx: Context, uri: Uri): Boolean = runCatching {
        if (uri.scheme == "file") File(uri.path!!).exists()
        else ctx.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize > 0 } ?: false
    }.getOrDefault(false)

    fun copy(input: InputStream, out: OutputStream, total: Long, onProgress: (Float) -> Unit): Long {
        val buf = ByteArray(64 * 1024); var done = 0L; var last = 0L
        while (true) {
            val n = input.read(buf); if (n < 0) break
            out.write(buf, 0, n); done += n
            if (total > 0 && done - last > 200_000) { last = done; onProgress((done.toFloat() / total).coerceIn(0f, 1f)) }
        }
        return done
    }
}
