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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

// ---------- models ----------
data class User(val id: Int, val username: String, val name: String, val avatar: String, val lastActive: Long)

data class Stats(
    val points: Int, val rank: Int?, val users: Int, val completed: Int, val totalLessons: Int,
    val percent: Int, val activeDays: Int, val avgScore: Int,
)

data class HistoryItem(val lesson: String, val book: String, val correct: Int, val total: Int, val percent: Int, val passed: Boolean, val createdAt: Long)

data class Me(val user: User, val stats: Stats, val history: List<HistoryItem>)

data class LessonItem(
    val id: Int, val title: String, val description: String, val duration: Int, val audio: String?, val audioSize: Long,
    val hasMaterial: Boolean, val questions: Int, val passPercent: Int, val state: String, val passed: Boolean,
    val listened: Int, val pos: Double, val materialRead: Boolean, val best: Int, val attempts: Int,
    val kind: String = "audio",
) {
    val fileName: String get() = audio?.substringAfterLast('/') ?: "lesson-$id"
    val open: Boolean get() = state == "open"
}

data class Bab(val n: Int, val name: String, val group: String, val pattern: String, val count: Int)
data class VerbItem(val id: Int, val madi: String, val mudari: String, val masdar: String, val meaning: String, val masdarTj: String,
    val bab: Int, val babName: String, val group: String, val lazim: Boolean)
data class VerbRow(val label: String, val ar: String, val tj: String, val stem: String? = null, val end: String? = null,
    val pronAr: String? = null, val pronTj: String? = null, val pronGram: String? = null)
data class VerbTable(val title: String, val voice: String, val rows: List<VerbRow>)
data class VerbSection(val key: String, val n: Int, val name: String, val ar: String, val desc: String, val m: VerbTable?, val j: VerbTable?, val note: String)
data class VerbDetail(val verb: VerbItem, val pattern: String, val saghir: List<VerbRow>, val tables: List<VerbTable>, val note: String,
    val sections: List<VerbSection> = emptyList(), val kind: String = "", val masdar: String = "")

data class DrillSet(val id: String, val title: String, val book: String, val rule: String, val generated: Boolean, val count: Int = 0, val info: String = "")
data class TUnit(val b: String, val a: String, val t: String, val e: Boolean)
data class DrillQ(val text: String, val options: List<String>, val correct: Int, val explanation: String,
    val kind: String = "", val sep: String = "", val units: List<TUnit> = emptyList(),
    val tiles: List<String> = emptyList(), val answer: List<String> = emptyList(), val full: String = "")
data class DrillData(val id: String, val title: String, val book: String, val rule: String, val questions: List<DrillQ>)

data class PdfBook(val id: Int, val title: String, val book: String, val size: Long, val url: String) {
    val fileName: String get() = url.substringAfterLast('/')
}

data class Book(val id: Int, val title: String, val lessons: List<LessonItem>, val pdf: PdfBook? = null)
data class Books(val appTitle: String, val books: List<Book>) {
    val all: List<LessonItem> get() = books.flatMap { it.lessons }
}

data class Question(val text: String, val options: List<String>)

data class LessonDetail(
    val id: Int, val title: String, val book: String, val duration: Int, val material: String, val hasMaterial: Boolean,
    val questions: List<Question>, val questionCount: Int, val passPercent: Int, val listenNeeded: Int,
    val listened: Int, val pos: Double, val materialRead: Boolean, val passed: Boolean, val best: Int, val attempts: Int,
    val stepListened: Boolean, val stepMaterial: Boolean,
    val kind: String = "audio", val media: String? = null, val mediaType: String = "", val mediaSize: Long = 0,
    val files: List<LessonFile> = emptyList(), val task: String = "", val maxAttempts: Int = 0, val attemptsLeft: Int? = null,
)
data class LessonFile(val id: Int, val kind: String, val title: String, val type: String, val size: Long, val url: String) {
    val fileName: String get() = url.substringAfterLast('/')
    val isPdf: Boolean get() = type == "application/pdf" || url.endsWith(".pdf")
}

data class QuizResult(
    val correct: Int, val total: Int, val percent: Int, val passPercent: Int, val passed: Boolean,
    val results: List<Boolean>, val nextId: Int?, val nextTitle: String?,
    val explanations: List<String> = emptyList(), val attemptsLeft: Int? = null,
)

data class LeaderRow(val rank: Int, val id: Int, val name: String, val avatar: String, val points: Int, val completed: Int, val activeDays: Int, val me: Boolean)
data class Leaderboard(val top: List<LeaderRow>, val me: LeaderRow?, val users: Int)

class ApiException(message: String, val code: Int) : Exception(message)

val AVATARS = linkedMapOf(
    "a1" to "🦁", "a2" to "🐯", "a3" to "🦊", "a4" to "🐻", "a5" to "🐼", "a6" to "🐨", "a7" to "🐸", "a8" to "🦉",
    "a9" to "🦅", "a10" to "🐬", "a11" to "🐎", "a12" to "🐪", "a13" to "🌙", "a14" to "⭐", "a15" to "📚", "a16" to "🌴",
)
fun avatar(key: String?) = AVATARS[key] ?: "🙂"

private fun JSONObject.list(name: String): List<JSONObject> {
    val a = optJSONArray(name) ?: return emptyList()
    return (0 until a.length()).map { a.getJSONObject(it) }
}

private fun parseUser(o: JSONObject) = User(o.getInt("id"), o.getString("username"), o.getString("name"), o.optString("avatar", "a1"), o.optLong("last_active"))

private fun parseBooks(o: JSONObject) = Books(
    o.optString("app_title", "Забони Арабӣ"),
    o.list("books").map { b ->
        Book(b.getInt("id"), b.getString("title"), pdf = b.optJSONObject("pdf")?.let { p ->
            PdfBook(p.getInt("id"), p.optString("title"), b.getString("title"), p.optLong("size"), p.getString("url"))
        }, lessons = b.list("lessons").map { l ->
            LessonItem(
                id = l.getInt("id"), title = l.getString("title"), description = l.optString("description"),
                duration = l.optInt("duration"), audio = if (l.isNull("audio")) null else l.optString("audio"),
                audioSize = l.optLong("audio_size"), hasMaterial = l.optBoolean("has_material"), questions = l.optInt("questions"),
                passPercent = l.optInt("pass_percent", 70), state = l.optString("state", "locked"), passed = l.optBoolean("passed"),
                listened = l.optInt("listened"), pos = l.optDouble("pos", 0.0), materialRead = l.optBoolean("material_read"),
                best = l.optInt("best"), attempts = l.optInt("attempts"), kind = l.optString("kind", "audio"),
            )
        })
    },
)

private fun parseLesson(o: JSONObject): LessonDetail {
    val p = o.getJSONObject("progress")
    val s = o.getJSONObject("steps")
    return LessonDetail(
        id = o.getInt("id"), title = o.getString("title"), book = o.optString("book"), duration = o.optInt("duration"),
        material = o.optString("material"), hasMaterial = o.optBoolean("has_material"),
        questions = o.list("questions").map { q ->
            val op = q.getJSONArray("options"); Question(q.getString("text"), (0 until op.length()).map { op.getString(it) })
        },
        questionCount = o.optInt("question_count"), passPercent = o.optInt("pass_percent", 70), listenNeeded = o.optInt("listen_needed", 90),
        listened = p.optInt("listened"), pos = p.optDouble("pos", 0.0), materialRead = p.optBoolean("material_read"),
        passed = p.optBoolean("passed"), best = p.optInt("best"), attempts = p.optInt("attempts"),
        stepListened = s.optBoolean("listened"), stepMaterial = s.optBoolean("material"),
        kind = o.optString("kind", "audio"), media = if (o.isNull("media")) null else o.optString("media").ifEmpty { null },
        mediaType = o.optString("media_type"), mediaSize = o.optLong("media_size"),
        files = o.list("files").map { LessonFile(it.optInt("id"), it.optString("kind"), it.optString("title"), it.optString("type"), it.optLong("size"), it.optString("url")) },
        task = o.optString("task"), maxAttempts = o.optInt("max_attempts"),
        attemptsLeft = if (o.isNull("attempts_left") || !o.has("attempts_left")) null else o.optInt("attempts_left"),
    )
}

/** Talks to the server, keeps the login, downloads audio once and queues listening reports while offline. */
object Repo {
    private lateinit var app: Context
    private val prefs: SharedPreferences by lazy { app.getSharedPreferences("auth", Context.MODE_PRIVATE) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val gate = Semaphore(2)
    private val queueLock = Mutex()

    val token = MutableStateFlow<String?>(null)
    val recovery = MutableStateFlow<String?>(null)
    val books = MutableStateFlow<Books?>(null)
    val me = MutableStateFlow<Me?>(null)
    val downloads = MutableStateFlow<Map<Int, Float>>(emptyMap())
    val filesVersion = MutableStateFlow(0)
    /** lessonId -> latest listened % reported by the server */
    val listened = MutableStateFlow<Map<Int, Int>>(emptyMap())
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    /** name of a newer app version on the server, if there is one */
    val update = MutableStateFlow<String?>(null)
    val updateAsked = MutableStateFlow(false)
    val latestVersion = MutableStateFlow<String?>(null)

    /** null = idle, 0..1 = downloading, 2 = ready to install */
    val updateProgress = MutableStateFlow<Float?>(null)
    private fun updateFile() = File(File(app.cacheDir, "updates").apply { mkdirs() }, "zaboni-arabi.apk")
    /** Downloads the new version inside the app and opens the system installer (the app is updated in place, nothing is lost). */
    fun installUpdate(ctx: Context) {
        if (updateProgress.value != null && updateProgress.value!! < 2f) return
        if (android.os.Build.VERSION.SDK_INT >= 26 && !ctx.packageManager.canRequestPackageInstalls()) {
            messages.tryEmit("Барои навсозӣ иҷозати «Насб аз ин манбаъ»-ро як бор фаъол кунед ва ба барнома баргардед")
            runCatching {
                ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    android.net.Uri.parse("package:" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        updateProgress.value = 0f
        scope.launch {
            val f = updateFile(); val part = File(f.path + ".part")
            try {
                val conn = (URL(BuildConfig.SERVER_URL + "/download").openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 30000 }
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input -> part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L; var last = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n
                        if (total > 0 && done - last > 300_000) { last = done; updateProgress.value = (done.toFloat() / total).coerceIn(0f, 0.99f) } }
                } }
                if (total > 0 && part.length() != total) throw IllegalStateException("incomplete")
                f.delete(); if (!part.renameTo(f)) throw IllegalStateException("rename")
                checkApk(ctx, f)?.let { problem -> f.delete(); updateProgress.value = null; messages.tryEmit(problem); return@launch }
                updateProgress.value = 2f
                withContext(Dispatchers.Main) { openInstaller(ctx, f) }
            } catch (e: Exception) {
                part.delete(); updateProgress.value = null
                messages.tryEmit("Версияи нав зеркашӣ нашуд. Интернетро санҷед ва боз кӯшиш кунед.")
            }
        }
    }
    /** null when the downloaded APK can be installed over this app; otherwise a message for the user */
    private fun checkApk(ctx: Context, f: File): String? = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 28) return@runCatching null
        val pm = ctx.packageManager
        val flag = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
        val arch = pm.getPackageArchiveInfo(f.path, flag) ?: return@runCatching "Файли зеркашидашуда вайрон аст. Боз кӯшиш кунед."
        if (arch.packageName != ctx.packageName) return@runCatching "Файли нодуруст зеркашӣ шуд."
        val mine = pm.getPackageInfo(ctx.packageName, flag)
        fun certs(i: android.content.pm.PackageInfo) = i.signingInfo?.apkContentsSigners?.map { it.toCharsString() }?.toSet() ?: emptySet()
        if (certs(arch).isNotEmpty() && certs(mine).isNotEmpty() && certs(arch) != certs(mine))
            "Ин барнома бо версияи кӯҳнаи имзо насб шудааст ва навсозӣ болои он ғайриимкон аст. Як бор: рамзи барқарорсозиро аз «Профил» нависед, барномаро нест кунед ва аз ${BuildConfig.SERVER_URL}/download аз нав насб кунед."
        else null
    }.getOrNull()

    fun openInstaller(ctx: Context, f: File = updateFile()) {
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        runCatching {
            ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { messages.tryEmit("Насбкунанда кушода нашуд") }
    }

    /** the refresh button: newest content from the server + check for a newer app version */
    suspend fun refreshAll() {
        val ok = runCatching { loadBooks(); loadMe() }.isSuccess
        checkUpdate()
        when {
            update.value != null -> { updateAsked.value = false; messages.tryEmit("Версияи нави барнома ҳаст: ${update.value}") }
            ok -> messages.tryEmit("Ҳамаи дарсҳо ва маводҳо нав карда шуданд ✓")
            else -> messages.tryEmit("Пайваст нашуд. Интернетро санҷед ва боз пахш кунед.")
        }
    }

    suspend fun checkUpdate() {
        runCatching {
            val o = withContext(Dispatchers.IO) { request("GET", "/api/app-version") }
            latestVersion.value = "${o.optString("version_name")} (${o.optInt("version_code")})"
            if (o.optInt("version_code") > BuildConfig.VERSION_CODE) update.value = o.optString("version_name")
        }
    }

    fun init(ctx: Context) {
        app = ctx.applicationContext
        token.value = prefs.getString("token", null)
        recovery.value = prefs.getString("recovery", null)
        runCatching { books.value = parseBooks(JSONObject(cacheFile().readText())) }
    }

    private fun cacheFile() = File(app.filesDir, "books.json")
    private fun audioDir() = File(app.filesDir, "audio").apply { mkdirs() }
    fun audioFile(l: LessonItem) = File(audioDir(), l.fileName)
    fun isDownloaded(l: LessonItem) = audioFile(l).let { it.exists() && it.length() > 0 }
    fun lessonItem(id: Int) = books.value?.all?.firstOrNull { it.id == id }

    // ---------- http ----------
    private fun request(method: String, path: String, body: JSONObject? = null): JSONObject {
        val conn = (URL(BuildConfig.SERVER_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("content-type", "application/json")
            token.value?.let { setRequestProperty("authorization", "Bearer $it") }
            if (body != null) { doOutput = true; outputStream.use { it.write(body.toString().toByteArray()) } }
        }
        val code = conn.responseCode
        val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() } ?: "{}"
        val json = runCatching { isoJson(JSONObject(text)) as JSONObject }.getOrElse { JSONObject() }
        if (code == 401 && token.value != null && !path.startsWith("/api/auth/")) { clearLogin(); throw ApiException("Аз нав ворид шавед", 401) }
        if (code >= 400) throw ApiException(json.optString("error", "Хато $code"), code)
        return json
    }
    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            try { request(method, path, body) } catch (e: ApiException) { throw e } catch (e: Exception) {
                throw ApiException("Интернет нест. Пайвастшавиро санҷед.", 0)
            }
        }

    // ---------- auth ----------
    private fun saveLogin(o: JSONObject) {
        val t = o.getString("token")
        val code = o.optString("recovery").takeIf { it.isNotBlank() }
        prefs.edit().putString("token", t).putString("recovery", code).apply()
        recovery.value = code
        token.value = t
    }
    private fun clearLogin() {
        prefs.edit().remove("token").apply()
        token.value = null; me.value = null; books.value = null
        cacheFile().delete()
    }
    /** Stable id of this phone for this app (survives reinstall, because the app is always signed with the same key). */
    @android.annotation.SuppressLint("HardwareIds")
    private fun deviceId(): String =
        android.provider.Settings.Secure.getString(app.contentResolver, android.provider.Settings.Secure.ANDROID_ID) ?: ""

    /** If this phone already has an account, sign in to it automatically. Returns true on success. */
    suspend fun deviceLogin(): Boolean = try {
        saveLogin(call("POST", "/api/auth/device", JSONObject().put("device_id", deviceId()))); true
    } catch (e: Exception) { false }
    suspend fun start(name: String, avatar: String) =
        saveLogin(call("POST", "/api/auth/start", JSONObject().put("name", name).put("avatar", avatar).put("device_id", deviceId())))
    suspend fun restore(code: String) =
        saveLogin(call("POST", "/api/auth/restore", JSONObject().put("code", code).put("device_id", deviceId())))
    suspend fun register(name: String, username: String, password: String, avatar: String) =
        saveLogin(call("POST", "/api/auth/register", JSONObject().put("name", name).put("username", username).put("password", password).put("avatar", avatar)))
    suspend fun login(username: String, password: String) =
        saveLogin(call("POST", "/api/auth/login", JSONObject().put("username", username).put("password", password)))
    suspend fun logout() {
        runCatching { call("POST", "/api/auth/logout") }
        clearLogin()
    }

    // ---------- data ----------
    suspend fun loadBooks(): Books {
        flushQueue()
        val o = call("GET", "/api/books")
        val b = parseBooks(o)
        withContext(Dispatchers.IO) { cacheFile().writeText(o.toString()); cleanupOldFiles(b) }
        books.value = b
        return b
    }
    suspend fun loadMe(): Me {
        val o = call("GET", "/api/me")
        val s = o.getJSONObject("stats")
        val m = Me(
            parseUser(o.getJSONObject("user")),
            Stats(s.optInt("points"), if (s.isNull("rank")) null else s.optInt("rank"), s.optInt("users"), s.optInt("completed"),
                s.optInt("total_lessons"), s.optInt("percent"), s.optInt("active_days"), s.optInt("avg_score")),
            o.list("history").map { h -> HistoryItem(h.optString("lesson"), h.optString("book"), h.optInt("correct"), h.optInt("total"), h.optInt("percent"), h.optBoolean("passed"), h.optLong("created_at")) },
        )
        me.value = m
        return m
    }
    suspend fun lesson(id: Int): LessonDetail { flushQueue(); return parseLesson(call("GET", "/api/lessons/$id")) }
    suspend fun markMaterial(id: Int) = call("POST", "/api/lessons/$id/material")
    suspend fun submitQuiz(id: Int, answers: List<Int>): QuizResult {
        val o = call("POST", "/api/lessons/$id/quiz", JSONObject().put("answers", JSONArray(answers)))
        val r = o.getJSONArray("results")
        val next = o.optJSONObject("next")
        return QuizResult(o.optInt("correct"), o.optInt("total"), o.optInt("percent"), o.optInt("pass_percent"), o.optBoolean("passed"),
            (0 until r.length()).map { r.getBoolean(it) }, next?.optInt("id"), next?.optString("title"),
            o.optJSONArray("explanations")?.let { e -> (0 until e.length()).map { e.optString(it) } } ?: emptyList(),
            if (o.isNull("attempts_left") || !o.has("attempts_left")) null else o.optInt("attempts_left"))
    }
    suspend fun leaderboard(): Leaderboard {
        val o = call("GET", "/api/leaderboard")
        fun row(x: JSONObject) = LeaderRow(x.optInt("rank"), x.optInt("id"), x.optString("name"), x.optString("avatar"), x.optInt("points"), x.optInt("completed"), x.optInt("active_days"), x.optBoolean("me"))
        return Leaderboard(o.list("top").map(::row), o.optJSONObject("me")?.let(::row), o.optInt("users"))
    }
    suspend fun updateProfile(name: String, avatar: String) = call("PUT", "/api/me", JSONObject().put("name", name).put("avatar", avatar))
    suspend fun changePassword(old: String, new: String) = call("PUT", "/api/me", JSONObject().put("old_password", old).put("new_password", new))

    // ---------- listening reports (queued when offline) ----------
    fun reportListening(lessonId: Int, from: Double, to: Double, pos: Double) {
        if (token.value == null || to - from < 1) return
        scope.launch {
            queueLock.withLock {
                val q = JSONArray(prefs.getString("queue", "[]"))
                q.put(JSONObject().put("id", lessonId).put("from", from).put("to", to).put("pos", pos))
                prefs.edit().putString("queue", q.toString()).apply()
            }
            flushQueue()
        }
    }
    suspend fun flushQueue() {
        queueLock.withLock {
            val q = JSONArray(prefs.getString("queue", "[]"))
            if (q.length() == 0) return
            var sent = 0
            for (i in 0 until q.length()) {
                val x = q.getJSONObject(i)
                try {
                    val r = withContext(Dispatchers.IO) {
                        request("POST", "/api/lessons/${x.getInt("id")}/listen",
                            JSONObject().put("from", x.getDouble("from")).put("to", x.getDouble("to")).put("pos", x.getDouble("pos")))
                    }
                    listened.update { it + (x.getInt("id") to r.optInt("listened")) }
                    sent++
                } catch (e: ApiException) {
                    sent++ // the server refused it (e.g. lesson locked) – drop it
                } catch (e: Exception) {
                    break // offline – keep the rest for later
                }
            }
            val rest = JSONArray()
            for (i in sent until q.length()) rest.put(q.get(i))
            prefs.edit().putString("queue", rest.toString()).apply()
        }
    }

    /** link with the session token, for files opened in another app (video player, browser) */
    fun withToken(path: String): String = BuildConfig.SERVER_URL + path + (if ('?' in path) "&" else "?") + "t=" + java.net.URLEncoder.encode(token.value ?: "", "UTF-8")

    // ---------- verbs ----------
    private fun verbOf(o: JSONObject) = VerbItem(o.getInt("id"), o.optString("madi"), o.optString("mudari"), o.optString("masdar"),
        o.optString("meaning"), o.optString("masdar_tj"), o.optInt("bab"), o.optString("bab_name"), o.optString("group"), o.optBoolean("lazim"))
    private fun rowsOf(o: JSONObject, n: String) = o.list(n).map {
        val p = it.optJSONObject("pron")
        VerbRow(it.optString("label"), it.optString("ar"), it.optString("tj"),
            if (it.has("stem")) it.optString("stem") else null, if (it.has("end")) it.optString("end") else null,
            p?.optString("ar"), p?.optString("tj"), p?.optString("gram"))
    }
    var abwabCache: List<Bab>? = null
    suspend fun abwab(): List<Bab> = abwabCache ?: call("GET", "/api/abwab").list("abwab").map {
        Bab(it.getInt("n"), it.optString("name"), it.optString("group"), it.optString("pattern"), it.optInt("count"))
    }.also { abwabCache = it }
    suspend fun babVerbs(n: Int): List<VerbItem> = call("GET", "/api/abwab/$n").list("verbs").map(::verbOf)
    suspend fun searchVerbs(q: String): List<VerbItem> =
        call("GET", "/api/verbs?q=" + java.net.URLEncoder.encode(q, "UTF-8")).list("verbs").map(::verbOf)
    suspend fun verb(id: Int): VerbDetail {
        val o = call("GET", "/api/verbs/$id")
        return VerbDetail(verbOf(o.getJSONObject("verb")), o.optString("pattern"), rowsOf(o, "saghir"),
            o.list("tables").map { VerbTable(it.optString("title"), it.optString("voice"), rowsOf(it, "rows")) }, o.optString("note"),
            o.list("sections").map { x ->
                fun tab(k: String, voice: String) = x.optJSONObject(k)?.let { VerbTable(it.optString("title"), voice, rowsOf(it, "rows")) }
                VerbSection(x.optString("key"), x.optInt("n"), x.optString("name"), x.optString("ar"), x.optString("desc"), tab("m", "m"), tab("j", "j"), x.optString("note"))
            }, o.optString("kind"), o.optString("masdar"))
    }

    // ---------- drills ----------
    var drillsCache: List<DrillSet>? = null
    suspend fun drills(): List<DrillSet> = call("GET", "/api/drills").list("drills").map {
        DrillSet(it.optString("id"), it.optString("title"), it.optString("book"), it.optString("rule"), it.optBoolean("generated"), it.optInt("count"), it.optString("info"))
    }.also { drillsCache = it }
    suspend fun drill(id: String): DrillData {
        val o = call("GET", "/api/drills/" + java.net.URLEncoder.encode(id, "UTF-8"))
        return DrillData(o.optString("id"), o.optString("title"), o.optString("book"), o.optString("rule"), o.list("questions").map { q ->
            val op = q.getJSONArray("options")
            val un = q.optJSONArray("units")
            val clean = { x: String -> x.replace(Regex("[\u2066-\u2069]"), "") }
            val units = if (un == null) emptyList() else (0 until un.length()).map { k -> val u = un.getJSONObject(k)
                TUnit(clean(u.optString("b")), clean(u.optString("a")), clean(u.optString("t")), u.optBoolean("e")) }
            DrillQ(q.optString("text"), (0 until op.length()).map { op.getString(it) }, q.optInt("correct"), q.optString("explanation"),
                q.optString("kind"), q.optString("sep"), units,
                q.optJSONArray("tiles")?.let { t -> (0 until t.length()).map { clean(t.getString(it)) } } ?: emptyList(),
                q.optJSONArray("answer")?.let { t -> (0 until t.length()).map { clean(t.getString(it)) } } ?: emptyList(),
                clean(q.optString("full")))
        })
    }

    // ---------- PDF books ----------
    val pdfs = MutableStateFlow<List<PdfBook>?>(null)
    val pdfDownloads = MutableStateFlow<Map<Int, Float>>(emptyMap())
    private fun pdfDir() = File(app.filesDir, "pdf").apply { mkdirs() }
    /** PDFs that belong to a lesson (main file or extra material), opened in the same reader */
    val adhocPdfs = mutableMapOf<Int, PdfBook>()
    fun adhocPdf(p: PdfBook): PdfBook { adhocPdfs[p.id] = p; return p }
    fun pdfFile(p: PdfBook) = File(pdfDir(), p.fileName)
    fun isPdfDownloaded(p: PdfBook) = pdfFile(p).let { it.exists() && it.length() > 0 }
    suspend fun loadPdfs(): List<PdfBook> {
        val o = call("GET", "/api/pdfs")
        val list = o.list("pdfs").map { PdfBook(it.getInt("id"), it.optString("title"), it.optString("book"), it.optLong("size"), it.getString("url")) }
        withContext(Dispatchers.IO) {
            val keep = list.map { it.fileName }.toSet()
            pdfDir().listFiles()?.forEach { f -> if (!f.name.endsWith(".part") && f.name !in keep && !f.name.startsWith("media-") && !f.name.startsWith("files-")) f.delete() }
        }
        pdfs.value = list
        return list
    }
    fun downloadPdf(p: PdfBook, then: (() -> Unit)? = null) {
        if (isPdfDownloaded(p)) { then?.invoke(); return }
        if (pdfDownloads.value.containsKey(p.id)) return
        pdfDownloads.update { it + (p.id to 0f) }
        scope.launch {
            val dest = pdfFile(p)
            val part = File(dest.path + ".part")
            try {
                val conn = (URL(BuildConfig.SERVER_URL + p.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000; readTimeout = 30000
                    token.value?.let { setRequestProperty("authorization", "Bearer $it") }
                }
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong.takeIf { it > 0 } ?: p.size
                conn.inputStream.use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024); var done = 0L; var last = 0L
                        while (true) {
                            val n = input.read(buf); if (n < 0) break
                            out.write(buf, 0, n); done += n
                            if (total > 0 && done - last > 200_000) { last = done; pdfDownloads.update { it + (p.id to (done.toFloat() / total).coerceIn(0f, 1f)) } }
                        }
                    }
                }
                if (!part.renameTo(dest)) throw IllegalStateException("rename")
                filesVersion.update { it + 1 }
                if (then != null) withContext(Dispatchers.Main) { then() }
            } catch (e: Exception) {
                part.delete()
                messages.tryEmit("«${p.title}» зеркашӣ нашуд. Интернетро санҷед.")
            } finally {
                pdfDownloads.update { it - p.id }
            }
        }
    }

    // ---------- audio downloads ----------
    private fun cleanupOldFiles(b: Books) {
        val keep = b.all.map { it.fileName }.toSet()
        audioDir().listFiles()?.forEach { f -> if (!f.name.endsWith(".part") && f.name !in keep && !f.name.startsWith("media-") && !f.name.startsWith("files-")) f.delete() }
        filesVersion.update { it + 1 }
    }

    fun download(l: LessonItem, then: (() -> Unit)? = null) {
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
                        token.value?.let { setRequestProperty("authorization", "Bearer $it") }
                    }
                    if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                    val total = conn.contentLengthLong.takeIf { it > 0 } ?: l.audioSize
                    conn.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            var done = 0L; var last = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n); done += n
                                if (total > 0 && done - last > 200_000) {
                                    last = done
                                    downloads.update { it + (l.id to (done.toFloat() / total).coerceIn(0f, 1f)) }
                                }
                            }
                        }
                    }
                    // a cut-off download would play with gaps or end early: keep only complete files
                    if (total > 0 && part.length() != total) throw IllegalStateException("incomplete ${part.length()}/$total")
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

    fun deleteFile(l: LessonItem) {
        audioFile(l).delete()
        filesVersion.update { it + 1 }
        messages.tryEmit("Файли «${l.title}» нест шуд. Пешрафт боқӣ мемонад.")
    }
}
