package tj.arabic.lessons

import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class SaveTest {
    @get:Rule(order = 0) val perm: GrantPermissionRule =
        if (Build.VERSION.SDK_INT < 29) GrantPermissionRule.grant(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) else GrantPermissionRule.grant()
    @get:Rule(order = 1) val ui = createComposeRule()

    @Test fun names() {
        val n = PhoneSave.fileName("Мадина 1", "Дарси 1 · «هٰذَا», «مَا» ва «مَنْ»?", "m4a")
        assertEquals("Мадина 1 - Дарси 01 · «هذا», «ما» ва «من».m4a", n)
        assertTrue(PhoneSave.fileName("К", "Ҳ".repeat(400), "m4a").toByteArray().size <= 204)
    }

    @Test fun saveFromButton() {
        val i = InstrumentationRegistry.getInstrumentation(); val ctx = i.targetContext
        Repo.init(ctx)
        val l = LessonItem(7, "Дарси 7 · Санҷиш", "", 20, "/audio/test7.m4a", 0, false, 0, 70, "open", false, 0, 0.0, false, 0, 0)
        Repo.books.value = Books("", listOf(Book(1, "Мадина 1", listOf(l))))
        val src = i.context.assets.open("t.m4a").readBytes()
        Repo.audioFile(l).writeBytes(src)
        ui.setContent { Column(Modifier.background(CardC).padding(16.dp)) { SaveToPhone(l) } }
        ui.onNodeWithText("⬇ Зеркашӣ ба худи телефон").performClick()
        ui.waitUntil(15000) { ui.onAllNodes(hasText("Дар телефон захира шудааст ✓")).fetchSemanticsNodes().isNotEmpty() }
        // the music player sees it: the same table every player reads
        val cols = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.IS_MUSIC, MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE)
        var row = ""
        for (k in 1..20) {
            ctx.contentResolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, null, null, null)!!.use { c ->
                while (c.moveToNext()) if ("Санҷиш" in (c.getString(1) ?: "")) row = (1 until cols.size).joinToString("|") { c.getString(it) ?: "null" }
            }
            if (row.isNotEmpty() && "|null|" !in row) break else Thread.sleep(500)
        }
        android.util.Log.i("ZATEST", "API ${Build.VERSION.SDK_INT}: $row")
        val p = row.split("|")
        assertEquals("Мадина 1 - Дарси 07 · Санҷиш.m4a", p[0]); assertEquals("1", p[1]); assertTrue(p[2].toLong() in 19000..21000)
        assertEquals(src.size.toLong(), p[3].toLong()); assertTrue(p[4], p[4].endsWith("/Music/Забони Арабӣ/Мадина 1/" + p[0]))
        assertTrue(Repo.isSavedToPhone(l))
    }
}
