package tj.arabic.lessons

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class Question(val text: String, val options: List<String>, val correct: Int)

data class Lesson(
    val id: Int,
    val title: String,
    val description: String,
    val audio: String?,
    val audioSize: Long,
    val duration: Int,
    val passPercent: Int,
    val questions: List<Question>,
    val chapterTitle: String,
) {
    /** Name of the local file. It changes when the admin replaces the audio, so a new file is fetched. */
    val fileName: String get() = audio?.substringAfterLast('/') ?: "lesson-$id"
}

data class Chapter(val id: Int, val title: String, val lessons: List<Lesson>)

data class Content(val appTitle: String, val version: Int, val chapters: List<Chapter>) {
    val allLessons: List<Lesson> = chapters.flatMap { it.lessons }

    companion object {
        fun parse(txt: String): Content {
            val o = JSONObject(txt)
            val chs = o.getJSONArray("chapters")
            val chapters = (0 until chs.length()).map { i ->
                val c = chs.getJSONObject(i)
                val ct = c.getString("title")
                val ls = c.getJSONArray("lessons")
                Chapter(c.getInt("id"), ct, (0 until ls.length()).map { j ->
                    val l = ls.getJSONObject(j)
                    val qs = l.optJSONArray("questions")
                    Lesson(
                        id = l.getInt("id"),
                        title = l.getString("title"),
                        description = l.optString("description", ""),
                        audio = if (l.isNull("audio")) null else l.getString("audio"),
                        audioSize = l.optLong("audio_size"),
                        duration = l.optInt("duration"),
                        passPercent = l.optInt("pass_percent", 70),
                        questions = if (qs == null) emptyList() else (0 until qs.length()).map { k ->
                            val q = qs.getJSONObject(k)
                            val op = q.getJSONArray("options")
                            Question(q.getString("text"), (0 until op.length()).map { op.getString(it) }, q.getInt("correct"))
                        },
                        chapterTitle = ct,
                    )
                })
            }
            return Content(o.optString("app_title", "Дарсҳои арабӣ"), o.optInt("version"), chapters)
        }
    }
}

/** Content, downloads and learner progress. Everything is kept on the phone. */
object Repo {
    private lateinit var app: Context
    private val prefs: SharedPreferences by lazy { app.getSharedPreferences("progress", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)

    val content = MutableStateFlow<Content?>(null)
    val loading = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    /** lessonId -> 0..1 while downloading */
    val downloads = MutableStateFlow<Map<Int, Float>>(emptyMap())
    val filesVersion = MutableStateFlow(0)
    val progressVersion = MutableStateFlow(0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)

    fun init(ctx: Context) {
        app = ctx.applicationContext
        runCatching { content.value = Content.parse(cacheFile().readText()) }
        refresh()
    }

    private fun cacheFile() = File(app.filesDir, "content.json")
    private fun audioDir() = File(app.filesDir, "audio").apply { mkdirs() }
    fun audioFile(l: Lesson) = File(audioDir(), l.fileName)
    fun isDownloaded(l: Lesson) = audioFile(l).let { it.exists() && it.length() > 0 }
    fun lesson(id: Int) = content.value?.allLessons?.firstOrNull { it.id == id }

    fun refresh() {
        if (loading.value) return
        loading.value = true
        scope.launch {
            try {
                val conn = (URL(BuildConfig.SERVER_URL + "/api/content").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 20000
                }
                val txt = conn.inputStream.bufferedReader().use { it.readText() }
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                val c = Content.parse(txt)
                cacheFile().writeText(txt)
                content.value = c
                error.value = null
                cleanupOldFiles(c)
            } catch (e: Exception) {
                if (content.value == null) error.value = "Барои бори аввал интернет лозим аст."
            } finally {
                loading.value = false
            }
        }
    }

    /** Remove files of lessons that were deleted or whose audio was replaced. */
    private fun cleanupOldFiles(c: Content) {
        val keep = c.allLessons.map { it.fileName }.toSet()
        audioDir().listFiles()?.forEach { f ->
            if (!f.name.endsWith(".part") && f.name !in keep) f.delete()
        }
        filesVersion.update { it + 1 }
    }

    fun download(l: Lesson, then: (() -> Unit)? = null) {
        if (l.audio == null) return
        if (isDownloaded(l)) { then?.invoke(); return }
        if (downloads.value.containsKey(l.id)) return
        downloads.update { it + (l.id to 0f) }
        scope.launch {
            val dest = audioFile(l)
            val part = File(dest.path + ".part")
            try {
                gate.withPermit {
                    val conn = (URL(BuildConfig.SERVER_URL + l.audio).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 15000; readTimeout = 30000
                    }
                    if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: l.audioSize
                    conn.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L
                            var last = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                done += n
                                if (total > 0 && done - last > 200_000) {
                                    last = done
                                    val p = (done.toFloat() / total).coerceIn(0f, 1f)
                                    downloads.update { it + (l.id to p) }
                                }
                            }
                        }
                    }
                    if (!part.renameTo(dest)) throw IllegalStateException("rename")
                }
                filesVersion.update { it + 1 }
                if (then != null) withContext(Dispatchers.Main) { then() }
            } catch (e: Exception) {
                part.delete()
                messages.tryEmit("«${l.title}» зеркашӣ нашуд. Интернетро санҷед.")
            } finally {
                downloads.update { it - l.id }
            }
        }
    }

    fun deleteFile(l: Lesson) {
        audioFile(l).delete()
        filesVersion.update { it + 1 }
        messages.tryEmit("Файли «${l.title}» нест шуд. Тест ва пешрафт боқӣ мемонанд.")
    }

    // ---- progress ----
    fun pos(id: Int): Long = prefs.getLong("pos_$id", 0L)
    fun setPos(id: Int, ms: Long) {
        prefs.edit().putLong("pos_$id", ms).apply()
        progressVersion.update { it + 1 }
    }
    fun listened(id: Int) = prefs.getBoolean("listened_$id", false)
    fun setListened(id: Int) {
        prefs.edit().putBoolean("listened_$id", true).apply()
        progressVersion.update { it + 1 }
    }
    fun passed(id: Int) = prefs.getBoolean("passed_$id", false)
    fun score(id: Int) = prefs.getString("score_$id", "") ?: ""
    fun setPassed(id: Int, score: String) {
        prefs.edit().putBoolean("passed_$id", true).putString("score_$id", score).apply()
        progressVersion.update { it + 1 }
    }

    /** The first lesson is always open. Others open after the previous lesson's test is passed. */
    fun isUnlocked(c: Content, l: Lesson): Boolean {
        val all = c.allLessons
        val i = all.indexOfFirst { it.id == l.id }
        if (i <= 0) return true
        val prev = all[i - 1]
        return passed(prev.id) || (prev.questions.isEmpty() && listened(prev.id))
    }

    fun nextLesson(c: Content, l: Lesson): Lesson? {
        val all = c.allLessons
        val i = all.indexOfFirst { it.id == l.id }
        return all.getOrNull(i + 1)
    }
}
