package com.andrerinas.openheadunit.lyrics

import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.utils.Settings
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class FullLyricsTest {
    private val context = RuntimeEnvironment.getApplication()
    private fun View.all(): List<View> = listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()
    private fun View.named(name: Int) = all().first { it.contentDescription == context.getString(name) }

    @Test fun `music buttons send their keys and keep the whole screen open`() {
        val keys = ArrayList<Int>()
        val view = LyricsView(context, Settings(context).apply { lyricsView = true })
        view.onKey = { keys += it }
        view.layoutParts()
        view.named(R.string.lyrics_full).performClick()
        for (name in listOf(R.string.lyrics_previous, R.string.lyrics_play_pause, R.string.lyrics_next)) view.named(name).performClick()
        assertEquals(listOf(KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT), keys)
        assertTrue(view.closeFullScreen())
        assertFalse(view.closeFullScreen())
    }
}
